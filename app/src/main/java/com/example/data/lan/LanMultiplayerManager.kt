package com.example.data.lan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.example.game.CarryRule
import com.example.game.ControlPolicy
import com.example.game.DiscoveredLanRoom
import com.example.game.GameEngine
import com.example.game.GameSettings
import com.example.game.GroupMode
import com.example.game.PlayerActionStatus
import com.example.game.RoundPhase
import com.example.game.SeatState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

data class LanSyncSnapshot(
    val code: String = "",
    val hostId: String = "",
    val groupMode: GroupMode = GroupMode.THREE,
    val handSize: Int = 8,
    val totalRounds: Int = 8,
    val carryRule: CarryRule = CarryRule.ACCUMULATE,
    val controlPolicy: ControlPolicy = ControlPolicy.HOST,
    val roundNumber: Int = 1,
    val potCount: Int = 0,
    val phase: RoundPhase = RoundPhase.WAITING,
    val seats: List<SeatState> = emptyList(),
    val lastResultTitle: String = "",
    val lastResultDetail: String = "",
    val revealVotes: List<String> = emptyList(),
    val nextVotes: List<String> = emptyList()
)

sealed interface LanConnectionEvent {
    data class StateUpdated(val snapshot: LanSyncSnapshot) : LanConnectionEvent
    data class Error(val message: String) : LanConnectionEvent
    data object Disconnected : LanConnectionEvent
}

/**
 * Genuine local Wi-Fi / LAN multiplayer engine using NSD (_awraq._tcp.) + TCP JSON-line sockets.
 * Host acts as authoritative server and masks opponent card values until showdown reveal.
 */
class LanMultiplayerManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val serviceType = "_awraq._tcp."

    val localPlayerId: String = "lan_${UUID.randomUUID().toString().take(8)}"

    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var clientWriter: BufferedWriter? = null
    private var acceptJob: Job? = null
    private var readJob: Job? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private data class ConnectedPeer(
        val id: String,
        val name: String,
        val slot: Int,
        val socket: Socket,
        val writer: BufferedWriter
    )

    private val peers = CopyOnWriteArrayList<ConnectedPeer>()
    private var hostState: LanSyncSnapshot? = null

    private val _discoveredRooms = MutableStateFlow<List<DiscoveredLanRoom>>(emptyList())
    val discoveredRooms: StateFlow<List<DiscoveredLanRoom>> = _discoveredRooms.asStateFlow()

    private val _events = MutableStateFlow<LanConnectionEvent?>(null)
    val events: StateFlow<LanConnectionEvent?> = _events.asStateFlow()

    private val _hostAddressInfo = MutableStateFlow("")
    val hostAddressInfo: StateFlow<String> = _hostAddressInfo.asStateFlow()

    private val _isHost = MutableStateFlow(false)
    val isHost: StateFlow<Boolean> = _isHost.asStateFlow()

    fun getLocalWifiIp(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            interfaces.asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList().asSequence() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress }
                ?.hostAddress ?: "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    fun startDiscovery() {
        stopDiscovery()
        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType.contains("awraq")) {
                    try {
                        @Suppress("DEPRECATION")
                        manager.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                val host = info.host?.hostAddress ?: return
                                val parts = info.serviceName.split("_")
                                val code = parts.getOrNull(1) ?: info.serviceName.take(6).uppercase()
                                val room = DiscoveredLanRoom(
                                    code = code,
                                    hostName = parts.getOrNull(2) ?: "مضيف محلي",
                                    hostAddress = host,
                                    port = info.port
                                )
                                val current = _discoveredRooms.value.filterNot {
                                    it.hostAddress == room.hostAddress && it.port == room.port
                                }
                                _discoveredRooms.value = current + room
                            }
                        })
                    } catch (_: Exception) {
                    }
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                val parts = service.serviceName.split("_")
                val code = parts.getOrNull(1) ?: return
                _discoveredRooms.value = _discoveredRooms.value.filterNot { it.code == code }
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        try {
            manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
            // Device/emulator may disallow mDNS; manual IP:PORT remains available
        }
    }

    fun stopDiscovery() {
        val listener = discoveryListener ?: return
        discoveryListener = null
        try {
            nsdManager?.stopServiceDiscovery(listener)
        } catch (_: Exception) {
        }
    }

    fun hostRoom(hostName: String, settings: GameSettings): Result<Pair<String, String>> {
        stopAll()
        return try {
            val server = ServerSocket(0)
            serverSocket = server
            val port = server.localPort
            val ip = getLocalWifiIp()
            val code = GameEngine.generateRoomCode()
            val initialSeats = GameEngine.createInitialSeats(settings.groupMode, settings.handSize)
                .mapIndexed { index, seat ->
                    if (index == 0) seat.copy(uid = localPlayerId, name = hostName.ifBlank { "المضيف" }, isLocalPlayer = true)
                    else seat.copy(isLocalPlayer = false, status = PlayerActionStatus.WAITING)
                }

            val snapshot = LanSyncSnapshot(
                code = code,
                hostId = localPlayerId,
                groupMode = settings.groupMode,
                handSize = settings.handSize,
                totalRounds = settings.totalRounds,
                carryRule = settings.carryRule,
                controlPolicy = settings.controlPolicy,
                roundNumber = 1,
                potCount = 0,
                phase = RoundPhase.PLAYING,
                seats = initialSeats
            )
            hostState = snapshot
            _isHost.value = true
            _hostAddressInfo.value = "$ip:$port"
            _events.value = LanConnectionEvent.StateUpdated(snapshot)

            registerNsdService(code, hostName, port)

            acceptJob = scope.launch {
                while (!server.isClosed) {
                    try {
                        val socket = server.accept()
                        handleIncomingClient(socket)
                    } catch (_: Exception) {
                        break
                    }
                }
            }

            Result.success(code to "$ip:$port")
        } catch (e: Exception) {
            _events.value = LanConnectionEvent.Error("تعذر فتح غرفة Wi-Fi محلية: ${e.localizedMessage ?: "خطأ"}")
            Result.failure(e)
        }
    }

    fun connectToHost(hostIp: String, port: Int, playerName: String) {
        stopAll()
        _isHost.value = false
        readJob = scope.launch {
            try {
                val socket = Socket(hostIp.trim(), port)
                clientSocket = socket
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                clientWriter = writer

                sendRaw(
                    writer,
                    JSONObject().apply {
                        put("type", "HELLO")
                        put("uid", localPlayerId)
                        put("name", playerName.ifBlank { "ضيف" })
                    }
                )

                while (!socket.isClosed) {
                    val line = reader.readLine() ?: break
                    val obj = JSONObject(line)
                    if (obj.optString("type") == "STATE") {
                        _events.value = LanConnectionEvent.StateUpdated(parseSnapshot(obj, localPlayerId))
                    }
                }
                _events.value = LanConnectionEvent.Disconnected
            } catch (e: Exception) {
                _events.value = LanConnectionEvent.Error("تعذر الاتصال بالمضيف ($hostIp:$port). تأكد من الاتصال بنفس شبكة Wi-Fi.")
            }
        }
    }

    fun sendFlip(flipped: Boolean) {
        if (_isHost.value) {
            val current = hostState ?: return
            val updated = current.seats.map { seat ->
                if (seat.uid == localPlayerId) {
                    seat.copy(
                        flipped = flipped,
                        status = if (flipped) PlayerActionStatus.FLIPPED else PlayerActionStatus.DRAWN
                    )
                } else seat
            }
            updateHostState(current.copy(seats = updated))
        } else {
            sendActionToHost(JSONObject().apply {
                put("type", "FLIP")
                put("uid", localPlayerId)
                put("flipped", flipped)
            })
        }
    }

    fun sendRedraw() {
        if (_isHost.value) {
            val current = hostState ?: return
            val updated = current.seats.map { seat ->
                if (seat.uid == localPlayerId && !seat.revealedToAll) {
                    GameEngine.redrawSeat(seat, current.handSize)
                } else seat
            }
            updateHostState(current.copy(seats = updated))
        } else {
            sendActionToHost(JSONObject().apply {
                put("type", "REDRAW")
                put("uid", localPlayerId)
            })
        }
    }

    fun sendRevealRequest() {
        if (_isHost.value) {
            handleRevealAction(localPlayerId)
        } else {
            sendActionToHost(JSONObject().apply {
                put("type", "REVEAL")
                put("uid", localPlayerId)
            })
        }
    }

    fun sendNextRoundRequest() {
        if (_isHost.value) {
            handleNextRoundAction(localPlayerId)
        } else {
            sendActionToHost(JSONObject().apply {
                put("type", "NEXT")
                put("uid", localPlayerId)
            })
        }
    }

    private fun handleIncomingClient(socket: Socket) {
        scope.launch {
            try {
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                var peerId = ""
                while (!socket.isClosed) {
                    val line = reader.readLine() ?: break
                    val obj = JSONObject(line)
                    when (obj.optString("type")) {
                        "HELLO" -> {
                            peerId = obj.optString("uid")
                            val name = obj.optString("name").ifBlank { "ضيف" }
                            val current = hostState ?: continue
                            val openSeat = current.seats.firstOrNull { it.uid.isBlank() }
                            if (openSeat != null) {
                                peers.add(ConnectedPeer(peerId, name, openSeat.slot, socket, writer))
                                val updatedSeats = current.seats.map {
                                    if (it.slot == openSeat.slot) {
                                        it.copy(
                                            uid = peerId,
                                            name = name,
                                            status = PlayerActionStatus.DRAWN
                                        )
                                    } else it
                                }
                                updateHostState(current.copy(seats = updatedSeats))
                            }
                        }

                        "FLIP" -> {
                            val uid = obj.optString("uid")
                            val flipped = obj.optBoolean("flipped")
                            val current = hostState ?: continue
                            val updatedSeats = current.seats.map {
                                if (it.uid == uid) {
                                    it.copy(
                                        flipped = flipped,
                                        status = if (flipped) PlayerActionStatus.FLIPPED else PlayerActionStatus.DRAWN
                                    )
                                } else it
                            }
                            updateHostState(current.copy(seats = updatedSeats))
                        }

                        "REDRAW" -> {
                            val uid = obj.optString("uid")
                            val current = hostState ?: continue
                            val updatedSeats = current.seats.map {
                                if (it.uid == uid && !it.revealedToAll) {
                                    GameEngine.redrawSeat(it, current.handSize)
                                } else it
                            }
                            updateHostState(current.copy(seats = updatedSeats))
                        }

                        "REVEAL" -> handleRevealAction(obj.optString("uid"))
                        "NEXT" -> handleNextRoundAction(obj.optString("uid"))
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    socket.close()
                } catch (_: Exception) {
                }
                peers.removeAll { it.socket == socket }
            }
        }
    }

    private fun handleRevealAction(uid: String) {
        val current = hostState ?: return
        if (current.phase != RoundPhase.PLAYING) return
        val seatedCount = current.seats.count { it.uid.isNotBlank() }.coerceAtLeast(1)
        val newVotes = (current.revealVotes + uid).distinct()
        val required = (seatedCount / 2) + 1
        val allowed = (uid == current.hostId && current.controlPolicy == ControlPolicy.HOST) ||
            (current.controlPolicy == ControlPolicy.VOTE && newVotes.size >= required)

        if (!allowed) {
            if (current.controlPolicy == ControlPolicy.VOTE) {
                updateHostState(current.copy(revealVotes = newVotes))
            }
            return
        }

        val (updatedSeats, result) = GameEngine.evaluateShowdown(
            roundNumber = current.roundNumber,
            currentPot = current.potCount,
            carryRule = current.carryRule,
            groupMode = current.groupMode,
            seats = current.seats
        )
        updateHostState(
            current.copy(
                seats = updatedSeats,
                potCount = result.newPot,
                phase = RoundPhase.REVEALED,
                lastResultTitle = result.title,
                lastResultDetail = result.detail,
                revealVotes = newVotes,
                nextVotes = emptyList()
            )
        )
    }

    private fun handleNextRoundAction(uid: String) {
        val current = hostState ?: return
        if (current.phase != RoundPhase.REVEALED) return
        val seatedCount = current.seats.count { it.uid.isNotBlank() }.coerceAtLeast(1)
        val newVotes = (current.nextVotes + uid).distinct()
        val required = (seatedCount / 2) + 1
        val allowed = (uid == current.hostId && current.controlPolicy == ControlPolicy.HOST) ||
            (current.controlPolicy == ControlPolicy.VOTE && newVotes.size >= required)

        if (!allowed) {
            if (current.controlPolicy == ControlPolicy.VOTE) {
                updateHostState(current.copy(nextVotes = newVotes))
            }
            return
        }

        val finished = current.totalRounds > 0 && current.roundNumber >= current.totalRounds && current.potCount == 0
        if (finished) {
            updateHostState(current.copy(phase = RoundPhase.FINISHED, nextVotes = emptyList()))
        } else {
            val nextSeats = GameEngine.drawNextRoundForSeats(current.seats, current.handSize)
            updateHostState(
                current.copy(
                    seats = nextSeats,
                    roundNumber = current.roundNumber + 1,
                    phase = RoundPhase.PLAYING,
                    lastResultTitle = "",
                    lastResultDetail = "",
                    revealVotes = emptyList(),
                    nextVotes = emptyList()
                )
            )
        }
    }

    private fun updateHostState(snapshot: LanSyncSnapshot) {
        hostState = snapshot
        _events.value = LanConnectionEvent.StateUpdated(
            snapshot.copy(
                seats = snapshot.seats.map { it.copy(isLocalPlayer = it.uid == localPlayerId) }
            )
        )
        peers.forEach { peer ->
            try {
                sendRaw(peer.writer, serializeSnapshotForRecipient(snapshot, peer.id))
            } catch (_: Exception) {
                peers.remove(peer)
            }
        }
    }

    private fun sendActionToHost(obj: JSONObject) {
        val writer = clientWriter ?: return
        scope.launch {
            try {
                sendRaw(writer, obj)
            } catch (_: Exception) {
                _events.value = LanConnectionEvent.Disconnected
            }
        }
    }

    private fun sendRaw(writer: BufferedWriter, obj: JSONObject) {
        synchronized(writer) {
            writer.write(obj.toString())
            writer.newLine()
            writer.flush()
        }
    }

    private fun serializeSnapshotForRecipient(snapshot: LanSyncSnapshot, recipientUid: String): JSONObject {
        val seatsArr = JSONArray()
        snapshot.seats.forEach { seat ->
            val canSeeCard = seat.revealedToAll || seat.uid == recipientUid
            seatsArr.put(
                JSONObject().apply {
                    put("slot", seat.slot)
                    put("uid", seat.uid)
                    put("name", seat.name)
                    put("team", seat.team)
                    // Strict privacy: mask opponent card values until revealed!
                    put("currentCard", if (canSeeCard) seat.currentCard else 0)
                    put("flipped", if (canSeeCard) seat.flipped else false)
                    put("revealedToAll", seat.revealedToAll)
                    put("wins", seat.wins)
                    put("handRemaining", seat.handRemaining)
                    put("status", seat.status.name)
                    put("isWinnerHighlight", seat.isWinnerHighlight)
                }
            )
        }
        return JSONObject().apply {
            put("type", "STATE")
            put("code", snapshot.code)
            put("hostId", snapshot.hostId)
            put("groupMode", snapshot.groupMode.name)
            put("handSize", snapshot.handSize)
            put("totalRounds", snapshot.totalRounds)
            put("carryRule", snapshot.carryRule.name)
            put("controlPolicy", snapshot.controlPolicy.name)
            put("roundNumber", snapshot.roundNumber)
            put("potCount", snapshot.potCount)
            put("phase", snapshot.phase.name)
            put("lastResultTitle", snapshot.lastResultTitle)
            put("lastResultDetail", snapshot.lastResultDetail)
            put("seats", seatsArr)
            put("revealVotes", JSONArray(snapshot.revealVotes))
            put("nextVotes", JSONArray(snapshot.nextVotes))
        }
    }

    private fun parseSnapshot(obj: JSONObject, myUid: String): LanSyncSnapshot {
        val seatsArr = obj.optJSONArray("seats") ?: JSONArray()
        val seats = (0 until seatsArr.length()).map { i ->
            val s = seatsArr.getJSONObject(i)
            val statusName = s.optString("status")
            SeatState(
                slot = s.optInt("slot"),
                uid = s.optString("uid"),
                name = s.optString("name"),
                team = s.optInt("team"),
                currentCard = s.optInt("currentCard"),
                flipped = s.optBoolean("flipped"),
                revealedToAll = s.optBoolean("revealedToAll"),
                wins = s.optInt("wins"),
                handRemaining = s.optInt("handRemaining"),
                status = enumValues<PlayerActionStatus>().firstOrNull { it.name == statusName }
                    ?: PlayerActionStatus.WAITING,
                isWinnerHighlight = s.optBoolean("isWinnerHighlight"),
                isLocalPlayer = s.optString("uid") == myUid
            )
        }
        val revealVotes = parseStringArray(obj.optJSONArray("revealVotes"))
        val nextVotes = parseStringArray(obj.optJSONArray("nextVotes"))
        return LanSyncSnapshot(
            code = obj.optString("code"),
            hostId = obj.optString("hostId"),
            groupMode = enumValues<GroupMode>().firstOrNull { it.name == obj.optString("groupMode") } ?: GroupMode.THREE,
            handSize = obj.optInt("handSize", 8),
            totalRounds = obj.optInt("totalRounds", 8),
            carryRule = enumValues<CarryRule>().firstOrNull { it.name == obj.optString("carryRule") } ?: CarryRule.ACCUMULATE,
            controlPolicy = enumValues<ControlPolicy>().firstOrNull { it.name == obj.optString("controlPolicy") } ?: ControlPolicy.HOST,
            roundNumber = obj.optInt("roundNumber", 1),
            potCount = obj.optInt("potCount", 0),
            phase = enumValues<RoundPhase>().firstOrNull { it.name == obj.optString("phase") } ?: RoundPhase.PLAYING,
            seats = seats,
            lastResultTitle = obj.optString("lastResultTitle"),
            lastResultDetail = obj.optString("lastResultDetail"),
            revealVotes = revealVotes,
            nextVotes = nextVotes
        )
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }

    private fun registerNsdService(code: String, hostName: String, port: Int) {
        val manager = nsdManager ?: return
        val safeName = hostName.replace("_", "").take(12).ifBlank { "Host" }
        val info = NsdServiceInfo().apply {
            serviceName = "Awraq_${code}_$safeName"
            serviceType = this@LanMultiplayerManager.serviceType
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        try {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    fun stopAll() {
        acceptJob?.cancel()
        readJob?.cancel()
        acceptJob = null
        readJob = null
        peers.forEach {
            try {
                it.socket.close()
            } catch (_: Exception) {
            }
        }
        peers.clear()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        try {
            clientSocket?.close()
        } catch (_: Exception) {
        }
        clientSocket = null
        clientWriter = null
        registrationListener?.let {
            try {
                nsdManager?.unregisterService(it)
            } catch (_: Exception) {
            }
        }
        registrationListener = null
        _isHost.value = false
        _hostAddressInfo.value = ""
        hostState = null
    }
}
