package com.example.game

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.FirestoreMatchRecord
import com.example.data.firebase.FirestorePrivateHand
import com.example.data.firebase.FirestoreRoom
import com.example.data.firebase.FirestoreRoomPlayer
import com.example.data.firebase.OnlineRoomRepository
import com.example.data.lan.LanConnectionEvent
import com.example.data.lan.LanMultiplayerManager
import com.example.data.lan.LanSyncSnapshot
import com.example.data.local.LocalPreferencesStore
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class CafeUiState(
    val connectionMode: ConnectionMode = ConnectionMode.OFFLINE,
    val settings: GameSettings = GameSettings(),
    val playerName: String = "لاعب",
    val roundNumber: Int = 1,
    val potCount: Int = 0,
    val phase: RoundPhase = RoundPhase.PLAYING,
    val seats: List<SeatState> = emptyList(),
    val lastResult: RoundResult? = null,
    val roundHistory: List<RoundResult> = emptyList(),
    val localMatchHistory: List<LocalMatchHistoryEntry> = emptyList(),
    val onlineMatchHistory: List<FirestoreMatchRecord> = emptyList(),
    val bannerMessage: String = "الجولة 1 — اقلب البطاقات 3D (يبقى الرقم مخفياً) ثم اضغط «كشف المواجهة».",
    val errorBanner: String? = null,
    val isSignedIn: Boolean = false,
    val signedInName: String? = null,
    val signedInEmail: String? = null,
    val currentUserId: String? = null,
    val onlineRoom: OnlineRoomInfo = OnlineRoomInfo(),
    val lanRoom: LanRoomInfo = LanRoomInfo(),
    val isBusy: Boolean = false
) {
    val isHost: Boolean
        get() = when (connectionMode) {
            ConnectionMode.OFFLINE -> true
            ConnectionMode.LAN -> lanRoom.code.isBlank() || lanRoom.isHost
            ConnectionMode.ONLINE -> onlineRoom.hostUid.isBlank() || onlineRoom.hostUid == currentUserId
        }

    val statusPillText: String
        get() = when (connectionMode) {
            ConnectionMode.OFFLINE -> "أوفلاين • جهاز واحد"
            ConnectionMode.LAN -> when {
                lanRoom.isConnected && lanRoom.code.isNotBlank() -> "Wi-Fi متصل • ${lanRoom.code}"
                lanRoom.code.isNotBlank() -> "Wi-Fi • بانتظار الأصدقاء"
                else -> "Wi-Fi محلي • جاهز"
            }

            ConnectionMode.ONLINE -> when {
                !isSignedIn -> "أونلاين • سجّل الدخول"
                onlineRoom.code.isBlank() -> "أونلاين • اختر غرفة"
                onlineRoom.phase == RoundPhase.WAITING -> "أونلاين • بانتظار الأصدقاء"
                onlineRoom.isConnected -> "أونلاين • ${onlineRoom.code}"
                else -> "أونلاين • جارٍ إعادة الاتصال"
            }
        }
}

class CafeGameViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = LocalPreferencesStore(application)
    private val sound = CafeSoundEffects(application)
    val lanManager = LanMultiplayerManager(application)
    private val onlineRepo = OnlineRoomRepository(application)

    private val _uiState = MutableStateFlow(CafeUiState())
    val uiState: StateFlow<CafeUiState> = _uiState.asStateFlow()

    private var onlineRoomJob: Job? = null
    private var onlineHistoryJob: Job? = null
    private var latestFirestoreRoom: FirestoreRoom? = null
    private var latestFirestorePlayers: List<FirestoreRoomPlayer> = emptyList()
    private var latestMyHand: FirestorePrivateHand? = null
    private var lastCommittedRevealRound: Int = -1
    private var lastDrawnOnlineRound: Int = 1
    private var lastOnlinePhase: RoundPhase? = null
    private var lastSavedOnlineMatchKey: String? = null
    private var pendingInviteCode: String? = null
    private var reconnectAttempts: Int = 0

    private val authListener = FirebaseAuth.AuthStateListener { auth ->
        val user = auth.currentUser
        _uiState.update {
            it.copy(
                isSignedIn = user != null,
                signedInName = user?.displayName,
                signedInEmail = user?.email,
                currentUserId = user?.uid
            )
        }
        if (user != null) {
            observeOnlineHistory()
            val pending = pendingInviteCode
            if (!pending.isNullOrBlank()) {
                pendingInviteCode = null
                joinOnlineRoom(pending)
            }
        } else {
            onlineHistoryJob?.cancel()
            onlineRoomJob?.cancel()
            _uiState.update {
                it.copy(onlineMatchHistory = emptyList())
            }
        }
    }

    init {
        Firebase.auth.addAuthStateListener(authListener)

        viewModelScope.launch {
            val savedSettings = prefs.settingsFlow.first()
            val savedName = prefs.playerNameFlow.first()
            val initialSeats = GameEngine.createInitialSeats(savedSettings.groupMode, savedSettings.handSize)
            _uiState.update {
                it.copy(
                    settings = savedSettings,
                    playerName = savedName,
                    seats = initialSeats,
                    phase = RoundPhase.PLAYING,
                    bannerMessage = "الجولة 1 — اقلب البطاقات 3D (يبقى الرقم مخفياً) ثم اضغط «كشف المواجهة»."
                )
            }
        }

        viewModelScope.launch {
            prefs.matchHistoryFlow.collect { history ->
                _uiState.update { it.copy(localMatchHistory = history) }
            }
        }

        viewModelScope.launch {
            lanManager.discoveredRooms.collect { rooms ->
                _uiState.update { state ->
                    state.copy(lanRoom = state.lanRoom.copy(discoveredRooms = rooms))
                }
            }
        }

        viewModelScope.launch {
            lanManager.hostAddressInfo.collect { hostAddr ->
                _uiState.update { state ->
                    state.copy(lanRoom = state.lanRoom.copy(hostIp = hostAddr))
                }
            }
        }

        viewModelScope.launch {
            lanManager.isHost.collect { host ->
                _uiState.update { state ->
                    state.copy(lanRoom = state.lanRoom.copy(isHost = host))
                }
            }
        }

        viewModelScope.launch {
            lanManager.events.collect { event ->
                when (event) {
                    is LanConnectionEvent.StateUpdated -> applyLanSnapshot(event.snapshot)
                    is LanConnectionEvent.Error -> _uiState.update {
                        it.copy(
                            errorBanner = event.message,
                            lanRoom = it.lanRoom.copy(isConnected = false, statusMessage = event.message)
                        )
                    }

                    is LanConnectionEvent.Disconnected -> _uiState.update {
                        if (it.connectionMode == ConnectionMode.LAN) {
                            it.copy(
                                errorBanner = "انقطع الاتصال بغرفة Wi-Fi المحلية. يمكنك إعادة المحاولة أو العودة للوضع المحلي.",
                                lanRoom = it.lanRoom.copy(isConnected = false)
                            )
                        } else it
                    }

                    null -> Unit
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        Firebase.auth.removeAuthStateListener(authListener)
        lanManager.stopAll()
        lanManager.stopDiscovery()
        onlineRoomJob?.cancel()
        onlineHistoryJob?.cancel()
        sound.release()
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(errorBanner = message) }
    }

    fun updatePlayerName(name: String) {
        val cleaned = name.trim().take(24)
        _uiState.update { it.copy(playerName = cleaned.ifBlank { "لاعب" }) }
        viewModelScope.launch {
            prefs.savePlayerName(cleaned)
        }
    }

    fun toggleTheme() {
        val next = !_uiState.value.settings.darkTheme
        _uiState.update { it.copy(settings = it.settings.copy(darkTheme = next)) }
        viewModelScope.launch { prefs.saveDarkTheme(next) }
    }

    fun toggleMute() {
        val current = _uiState.value.settings.soundVolume
        val next = if (current > 0.01f) 0f else 1f
        _uiState.update { it.copy(settings = it.settings.copy(soundVolume = next)) }
        viewModelScope.launch { prefs.saveSoundVolume(next) }
    }

    fun applySettingsAndRestart(newSettings: GameSettings) {
        val normalizedRounds = if (newSettings.totalRounds in newSettings.validRoundOptions()) {
            newSettings.totalRounds
        } else {
            newSettings.validRoundOptions().firstOrNull { it > 0 } ?: 8
        }
        val finalSettings = newSettings.copy(totalRounds = normalizedRounds)
        viewModelScope.launch { prefs.saveSettings(finalSettings) }

        when (_uiState.value.connectionMode) {
            ConnectionMode.OFFLINE -> startNewOfflineGame(finalSettings)
            ConnectionMode.LAN -> {
                _uiState.update { it.copy(settings = finalSettings) }
                if (lanManager.isHost.value) {
                    hostLanRoom(finalSettings)
                }
            }

            ConnectionMode.ONLINE -> {
                _uiState.update { it.copy(settings = finalSettings) }
                val room = latestFirestoreRoom
                if (room != null && room.hostUid == onlineRepo.currentUserId()) {
                    viewModelScope.launch {
                        onlineRepo.updateHostSettings(room.code, finalSettings).onFailure { err ->
                            _uiState.update { it.copy(errorBanner = err.localizedMessage) }
                        }
                    }
                }
            }
        }
    }

    fun switchConnectionMode(target: ConnectionMode) {
        val current = _uiState.value.connectionMode
        if (current == target) return

        // Clean up previous network resources
        if (current == ConnectionMode.LAN) {
            lanManager.stopAll()
            lanManager.stopDiscovery()
        }
        if (current == ConnectionMode.ONLINE) {
            onlineRoomJob?.cancel()
            latestFirestoreRoom = null
            latestFirestorePlayers = emptyList()
            latestMyHand = null
        }

        _uiState.update { it.copy(connectionMode = target, errorBanner = null) }

        when (target) {
            ConnectionMode.OFFLINE -> startNewOfflineGame(_uiState.value.settings)
            ConnectionMode.LAN -> {
                lanManager.startDiscovery()
                _uiState.update {
                    it.copy(
                        bannerMessage = "وضع Wi-Fi محلي — أنشئ غرفة أو انضم إلى صديق على نفس الشبكة.",
                        lanRoom = it.lanRoom.copy(statusMessage = "جارٍ البحث عن غرف على نفس شبكة Wi-Fi...")
                    )
                }
            }

            ConnectionMode.ONLINE -> {
                _uiState.update {
                    it.copy(
                        bannerMessage = if (it.isSignedIn) {
                            "وضع أونلاين — أنشئ غرفة برمز دعوة أو انضم إلى أصدقائك."
                        } else {
                            "سجّل الدخول عبر Google لإنشاء غرف الأونلاين أو الانضمام إليها."
                        }
                    )
                }
                if (_uiState.value.isSignedIn) {
                    observeOnlineHistory()
                }
            }
        }
    }

    fun fallbackToOffline() {
        switchConnectionMode(ConnectionMode.OFFLINE)
    }

    fun restartCurrentGame() {
        when (_uiState.value.connectionMode) {
            ConnectionMode.OFFLINE -> startNewOfflineGame(_uiState.value.settings)
            ConnectionMode.LAN -> {
                if (lanManager.isHost.value) {
                    hostLanRoom(_uiState.value.settings)
                } else {
                    _uiState.update { it.copy(errorBanner = "إعادة المباراة متاحة للمضيف فقط.") }
                }
            }

            ConnectionMode.ONLINE -> {
                val room = latestFirestoreRoom
                if (room != null && room.hostUid == onlineRepo.currentUserId()) {
                    viewModelScope.launch {
                        _uiState.update { it.copy(isBusy = true) }
                        onlineRepo.startGame(room.code, room.memberUids)
                            .onFailure { err ->
                                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage) }
                            }
                            .onSuccess {
                                lastCommittedRevealRound = -1
                                lastDrawnOnlineRound = 1
                                lastSavedOnlineMatchKey = null
                                onlineRepo.resetOwnHandForNewMatch(room.code, room.handSize.toInt())
                                _uiState.update { it.copy(isBusy = false) }
                            }
                    }
                } else {
                    _uiState.update { it.copy(errorBanner = "إعادة المباراة متاحة للمضيف فقط.") }
                }
            }
        }
    }

    private fun startNewOfflineGame(settings: GameSettings) {
        val seats = GameEngine.createInitialSeats(settings.groupMode, settings.handSize)
        sound.playDraw(settings.soundVolume)
        _uiState.update {
            it.copy(
                connectionMode = ConnectionMode.OFFLINE,
                settings = settings,
                roundNumber = 1,
                potCount = 0,
                phase = RoundPhase.PLAYING,
                seats = seats,
                lastResult = null,
                roundHistory = emptyList(),
                errorBanner = null,
                bannerMessage = "الجولة 1 — اقلب البطاقات 3D (يبقى الرقم مخفياً) ثم اضغط «كشف المواجهة»."
            )
        }
    }

    fun flipSeatCard(slot: Int) {
        val state = _uiState.value
        val seat = state.seats.firstOrNull { it.slot == slot } ?: return
        if (state.phase != RoundPhase.PLAYING) return

        val nextFlipped = !seat.flipped
        sound.playFlip(state.settings.soundVolume)

        when (state.connectionMode) {
            ConnectionMode.OFFLINE -> {
                val updated = state.seats.map {
                    if (it.slot == slot) {
                        it.copy(
                            flipped = nextFlipped,
                            status = if (nextFlipped) PlayerActionStatus.FLIPPED else PlayerActionStatus.DRAWN
                        )
                    } else it
                }
                _uiState.update { it.copy(seats = updated) }
            }

            ConnectionMode.LAN -> {
                if (seat.isLocalPlayer) {
                    lanManager.sendFlip(nextFlipped)
                }
            }

            ConnectionMode.ONLINE -> {
                if (seat.isLocalPlayer && state.onlineRoom.code.isNotBlank()) {
                    // Optimistic instant local flip before Firestore round-trip confirms
                    val updated = state.seats.map {
                        if (it.slot == slot) {
                            it.copy(
                                flipped = nextFlipped,
                                status = if (nextFlipped) PlayerActionStatus.FLIPPED else PlayerActionStatus.DRAWN
                            )
                        } else it
                    }
                    _uiState.update { it.copy(seats = updated) }
                    viewModelScope.launch {
                        onlineRepo.updateOwnFlip(state.onlineRoom.code, nextFlipped).onFailure { err ->
                            _uiState.update { it.copy(errorBanner = err.localizedMessage) }
                        }
                    }
                }
            }
        }
    }

    fun redrawSeatCard(slot: Int) {
        val state = _uiState.value
        val seat = state.seats.firstOrNull { it.slot == slot } ?: return
        if (state.phase != RoundPhase.PLAYING) return

        sound.playDraw(state.settings.soundVolume)

        when (state.connectionMode) {
            ConnectionMode.OFFLINE -> {
                val updated = state.seats.map {
                    if (it.slot == slot) GameEngine.redrawSeat(it, state.settings.handSize) else it
                }
                _uiState.update {
                    it.copy(
                        seats = updated,
                        bannerMessage = "تمت إعادة السحب لـ ${seat.name} — اضغط في وسط البطاقة لقلبها."
                    )
                }
            }

            ConnectionMode.LAN -> {
                if (seat.isLocalPlayer) {
                    lanManager.sendRedraw()
                }
            }

            ConnectionMode.ONLINE -> {
                val hand = latestMyHand
                if (seat.isLocalPlayer && hand != null && state.onlineRoom.code.isNotBlank()) {
                    viewModelScope.launch {
                        onlineRepo.redrawOwnCard(
                            state.onlineRoom.code,
                            state.settings.handSize,
                            hand
                        ).onFailure { err ->
                            _uiState.update { it.copy(errorBanner = err.localizedMessage) }
                        }
                    }
                }
            }
        }
    }

    fun revealShowdown() {
        val state = _uiState.value
        if (state.phase != RoundPhase.PLAYING) return

        when (state.connectionMode) {
            ConnectionMode.OFFLINE -> {
                val (updatedSeats, result) = GameEngine.evaluateShowdown(
                    roundNumber = state.roundNumber,
                    currentPot = state.potCount,
                    carryRule = state.settings.carryRule,
                    groupMode = state.settings.groupMode,
                    seats = state.seats
                )
                if (result.isTie) sound.playRevealTie(state.settings.soundVolume)
                else sound.playRevealWin(state.settings.soundVolume)

                val hasHeldPot = result.newPot > 0
                val finished = state.settings.totalRounds > 0 && state.roundNumber >= state.settings.totalRounds && !hasHeldPot
                val nextPhase = if (finished) RoundPhase.FINISHED else RoundPhase.REVEALED
                val tiebreakerNote = if (!finished && hasHeldPot && state.settings.totalRounds > 0 && state.roundNumber >= state.settings.totalRounds) {
                    " — تُلعب جولة حسم لكسر المحجوز!"
                } else ""
                _uiState.update {
                    it.copy(
                        seats = updatedSeats,
                        potCount = result.newPot,
                        phase = nextPhase,
                        lastResult = result,
                        roundHistory = listOf(result) + it.roundHistory,
                        bannerMessage = "${result.title} — ${result.detail}$tiebreakerNote"
                    )
                }
                if (finished) {
                    recordCompletedOfflineMatch(state.settings.groupMode, updatedSeats, state.roundNumber)
                }
            }

            ConnectionMode.LAN -> {
                lanManager.sendRevealRequest()
            }

            ConnectionMode.ONLINE -> {
                val room = latestFirestoreRoom ?: return
                if (state.isBusy) return
                viewModelScope.launch {
                    _uiState.update { it.copy(isBusy = true) }
                    onlineRepo.requestOrTriggerReveal(room)
                        .onSuccess { revealedNow ->
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    bannerMessage = if (revealedNow) {
                                        "جارٍ كشف أوراق اللاعبين..."
                                    } else {
                                        "تم تسجيل تصويتك لكشف المواجهة — بانتظار بقية اللاعبين."
                                    }
                                )
                            }
                        }
                        .onFailure { err ->
                            _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage) }
                        }
                }
            }
        }
    }

    fun startNextRound() {
        val state = _uiState.value
        if (state.phase != RoundPhase.REVEALED && state.phase != RoundPhase.FINISHED) return

        when (state.connectionMode) {
            ConnectionMode.OFFLINE -> {
                if (state.phase == RoundPhase.FINISHED) {
                    startNewOfflineGame(state.settings)
                    return
                }
                val nextRound = state.roundNumber + 1
                val nextSeats = GameEngine.drawNextRoundForSeats(state.seats, state.settings.handSize)
                sound.playDraw(state.settings.soundVolume)
                val isTiebreaker = state.settings.totalRounds > 0 && nextRound > state.settings.totalRounds
                val roundLabel = if (isTiebreaker) "جولة حسم المحجوز" else "الجولة $nextRound"
                val stakeText = if (state.potCount > 0) " (على ${state.potCount + state.seats.size} أوراق)" else ""
                _uiState.update {
                    it.copy(
                        roundNumber = nextRound,
                        phase = RoundPhase.PLAYING,
                        seats = nextSeats,
                        lastResult = null,
                        bannerMessage = "$roundLabel$stakeText — اقلب البطاقات ثم اضغط «كشف المواجهة»."
                    )
                }
            }

            ConnectionMode.LAN -> {
                lanManager.sendNextRoundRequest()
            }

            ConnectionMode.ONLINE -> {
                val room = latestFirestoreRoom ?: return
                if (state.isBusy) return
                viewModelScope.launch {
                    _uiState.update { it.copy(isBusy = true) }
                    if (state.phase == RoundPhase.FINISHED && room.hostUid == onlineRepo.currentUserId()) {
                        onlineRepo.startGame(room.code, room.memberUids)
                            .onSuccess {
                                lastCommittedRevealRound = -1
                                lastDrawnOnlineRound = 1
                                lastSavedOnlineMatchKey = null
                                onlineRepo.resetOwnHandForNewMatch(room.code, room.handSize.toInt())
                                _uiState.update { it.copy(isBusy = false) }
                            }
                            .onFailure { err ->
                                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage) }
                            }
                    } else {
                        onlineRepo.requestOrTriggerNextRound(room)
                            .onSuccess { advanced ->
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        bannerMessage = if (advanced) it.bannerMessage
                                        else "تم تسجيل تصويتك للجولة التالية."
                                    )
                                }
                            }
                            .onFailure { err ->
                                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage) }
                            }
                    }
                }
            }
        }
    }

    private fun recordCompletedOfflineMatch(groupMode: GroupMode, seats: List<SeatState>, roundsPlayed: Int) {
        val leader = GameEngine.computeMatchLeader(groupMode, seats)
        viewModelScope.launch {
            prefs.appendMatchHistory(
                LocalMatchHistoryEntry(
                    id = UUID.randomUUID().toString(),
                    modeName = ConnectionMode.OFFLINE.badgeAr,
                    groupModeName = groupMode.labelAr,
                    winnerLabel = leader,
                    roundsPlayed = roundsPlayed,
                    timestampMillis = System.currentTimeMillis()
                )
            )
        }
    }

    // --- LAN ACTIONS ---

    fun hostLanRoom(settings: GameSettings = _uiState.value.settings) {
        _uiState.update { it.copy(connectionMode = ConnectionMode.LAN, errorBanner = null) }
        lanManager.hostRoom(_uiState.value.playerName, settings)
            .onSuccess { (code, ipPort) ->
                _uiState.update {
                    it.copy(
                        lanRoom = it.lanRoom.copy(
                            code = code,
                            hostIp = ipPort,
                            isHost = true,
                            isConnected = true,
                            statusMessage = "الغرفة $code جاهزة على $ipPort"
                        ),
                        bannerMessage = "تم إنشاء غرفة Wi-Fi برمز $code — شارك العنوان $ipPort مع أصدقائك."
                    )
                }
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(errorBanner = err.localizedMessage ?: "تعذر إنشاء غرفة Wi-Fi محلية.")
                }
            }
    }

    fun joinLanRoom(hostIpPort: String) {
        val parts = hostIpPort.trim().split(":")
        val host = parts.getOrNull(0)?.trim().orEmpty()
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull()
        if (host.isBlank() || port == null || port !in 1..65535) {
            _uiState.update { it.copy(errorBanner = "أدخل العنوان بصيغة صحيحة مثل 192.168.1.5:43210") }
            return
        }
        _uiState.update { it.copy(connectionMode = ConnectionMode.LAN, errorBanner = null) }
        lanManager.connectToHost(host, port, _uiState.value.playerName)
    }

    fun joinDiscoveredLanRoom(room: DiscoveredLanRoom) {
        _uiState.update { it.copy(connectionMode = ConnectionMode.LAN, errorBanner = null) }
        lanManager.connectToHost(room.hostAddress, room.port, _uiState.value.playerName)
    }

    private fun applyLanSnapshot(snapshot: LanSyncSnapshot) {
        val prevPhase = _uiState.value.phase
        if (prevPhase == RoundPhase.PLAYING && snapshot.phase == RoundPhase.REVEALED) {
            val isTie = snapshot.lastResultTitle.contains("تعادل")
            if (isTie) sound.playRevealTie(_uiState.value.settings.soundVolume)
            else sound.playRevealWin(_uiState.value.settings.soundVolume)
        }
        _uiState.update { state ->
            state.copy(
                connectionMode = ConnectionMode.LAN,
                settings = state.settings.copy(
                    groupMode = snapshot.groupMode,
                    handSize = snapshot.handSize,
                    totalRounds = snapshot.totalRounds,
                    carryRule = snapshot.carryRule,
                    controlPolicy = snapshot.controlPolicy
                ),
                roundNumber = snapshot.roundNumber,
                potCount = snapshot.potCount,
                phase = snapshot.phase,
                seats = snapshot.seats,
                errorBanner = null,
                bannerMessage = snapshot.lastResultTitle.ifBlank {
                    "غرفة Wi-Fi (${snapshot.code}) • الجولة ${snapshot.roundNumber}"
                },
                lanRoom = state.lanRoom.copy(
                    code = snapshot.code,
                    isConnected = true,
                    statusMessage = "متصل بغرفة Wi-Fi: ${snapshot.code}"
                )
            )
        }
    }

    // --- ONLINE FIRESTORE ACTIONS ---

    fun createOnlineRoom() {
        val state = _uiState.value
        if (!state.isSignedIn) {
            _uiState.update { it.copy(errorBanner = "سجّل الدخول عبر Google أولاً.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            onlineRepo.createRoom(state.settings)
                .onSuccess { code ->
                    lastCommittedRevealRound = -1
                    lastDrawnOnlineRound = 1
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            connectionMode = ConnectionMode.ONLINE,
                            onlineRoom = OnlineRoomInfo(
                                code = code,
                                hostUid = onlineRepo.currentUserId().orEmpty(),
                                shareLink = "awraq://room/$code",
                                phase = RoundPhase.WAITING,
                                isConnected = true,
                                statusMessage = "بانتظار انضمام الأصدقاء بالرمز $code"
                            ),
                            bannerMessage = "تم إنشاء غرفة أونلاين برمز $code — شاركه مع أصدقائك!"
                        )
                    }
                    subscribeToOnlineRoom(code)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorBanner = err.localizedMessage ?: "تعذر إنشاء الغرفة الأونلاين."
                        )
                    }
                }
        }
    }

    fun joinOnlineRoom(rawCode: String) {
        val clean = rawCode.trim()
            .substringBefore("?")
            .substringBefore("#")
            .uppercase()
            .removePrefix("AWRAQ://ROOM/")
            .filter { it.isLetterOrDigit() }
        if (!_uiState.value.isSignedIn) {
            if (clean.length in 4..10) {
                pendingInviteCode = clean
            }
            _uiState.update {
                it.copy(
                    connectionMode = ConnectionMode.ONLINE,
                    errorBanner = "سجّل الدخول عبر Google أولاً للانضمام تلقائياً إلى الغرفة $clean."
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            onlineRepo.joinRoom(clean)
                .onSuccess { code ->
                    lastCommittedRevealRound = -1
                    lastDrawnOnlineRound = 1
                    lastOnlinePhase = null
                    lastSavedOnlineMatchKey = null
                    reconnectAttempts = 0
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            connectionMode = ConnectionMode.ONLINE,
                            onlineRoom = it.onlineRoom.copy(
                                code = code,
                                shareLink = "awraq://room/$code",
                                isConnected = true
                            ),
                            bannerMessage = "تم الانضمام إلى الغرفة $code!"
                        )
                    }
                    subscribeToOnlineRoom(code)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorBanner = err.localizedMessage ?: "تعذر الانضمام إلى الغرفة."
                        )
                    }
                }
        }
    }

    fun retryOnlineConnection() {
        val code = _uiState.value.onlineRoom.code
        if (code.isBlank() || !_uiState.value.isSignedIn) return
        reconnectAttempts = 0
        _uiState.update {
            it.copy(
                errorBanner = null,
                onlineRoom = it.onlineRoom.copy(isConnected = false),
                bannerMessage = "جارٍ إعادة الاتصال بالغرفة $code..."
            )
        }
        subscribeToOnlineRoom(code)
    }

    fun startOnlineMatch() {
        val code = _uiState.value.onlineRoom.code
        if (code.isBlank()) return
        val members = latestFirestoreRoom?.memberUids.orEmpty()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            onlineRepo.startGame(code, members)
                .onSuccess {
                    lastCommittedRevealRound = -1
                    lastDrawnOnlineRound = 1
                    lastSavedOnlineMatchKey = null
                    _uiState.update { it.copy(isBusy = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage) }
                }
        }
    }

    fun leaveOnlineRoom() {
        val room = latestFirestoreRoom
        onlineRoomJob?.cancel()
        latestFirestoreRoom = null
        latestFirestorePlayers = emptyList()
        latestMyHand = null
        if (room != null) {
            viewModelScope.launch {
                onlineRepo.leaveOrCloseRoom(room)
            }
        }
        _uiState.update {
            it.copy(
                onlineRoom = OnlineRoomInfo(),
                errorBanner = null
            )
        }
        fallbackToOffline()
    }

    private fun observeOnlineHistory() {
        onlineHistoryJob?.cancel()
        onlineHistoryJob = viewModelScope.launch {
            onlineRepo.observeMatchHistory()
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                }
                .collect { records ->
                    _uiState.update { it.copy(onlineMatchHistory = records) }
                }
        }
    }

    private fun subscribeToOnlineRoom(code: String) {
        onlineRoomJob?.cancel()
        onlineRoomJob = viewModelScope.launch {
            combine(
                onlineRepo.observeRoom(code),
                onlineRepo.observePlayers(code),
                onlineRepo.observeMyPrivateHand(code)
            ) { room, players, myHand ->
                Triple(room, players, myHand)
            }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error

                    val isTransient = fsError?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                        fsError?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                        fsError?.code == FirebaseFirestoreException.Code.ABORTED

                    if (isTransient && reconnectAttempts < 5 && _uiState.value.connectionMode == ConnectionMode.ONLINE) {
                        reconnectAttempts++
                        val backoffMs = (1500L * reconnectAttempts).coerceAtMost(8000L)
                        _uiState.update {
                            it.copy(
                                onlineRoom = it.onlineRoom.copy(isConnected = false),
                                bannerMessage = "انقطع الاتصال مؤقتاً — جارٍ إعادة الاتصال تلقائياً ($reconnectAttempts/5)..."
                            )
                        }
                        delay(backoffMs)
                        subscribeToOnlineRoom(code)
                    } else {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                onlineRoom = it.onlineRoom.copy(isConnected = false),
                                errorBanner = "تعذرت مزامنة الغرفة الأونلاين. يمكنك إعادة المحاولة أو العودة للوضع المحلي."
                            )
                        }
                    }
                }
                .collect { (room, players, myHand) ->
                    reconnectAttempts = 0
                    if (room == null) {
                        latestFirestoreRoom = null
                        latestFirestorePlayers = emptyList()
                        latestMyHand = null
                        lastCommittedRevealRound = -1
                        lastOnlinePhase = null
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                onlineRoom = OnlineRoomInfo(isConnected = false),
                                errorBanner = "تم إغلاق الغرفة الأونلاين من قِبل المضيف."
                            )
                        }
                        onlineRoomJob?.cancel()
                        return@collect
                    }
                    processOnlineStateUpdate(room, players, myHand)
                }
        }
    }

    private fun processOnlineStateUpdate(
        room: FirestoreRoom,
        players: List<FirestoreRoomPlayer>,
        myHand: FirestorePrivateHand?
    ) {
        latestFirestoreRoom = room
        latestFirestorePlayers = players
        latestMyHand = myHand
        val myUid = onlineRepo.currentUserId().orEmpty()

        val groupMode = enumValues<GroupMode>().firstOrNull { it.name == room.groupMode } ?: GroupMode.THREE
        val carryRule = enumValues<CarryRule>().firstOrNull { it.name == room.carryRule } ?: CarryRule.ACCUMULATE
        val controlPolicy = enumValues<ControlPolicy>().firstOrNull { it.name == room.controlPolicy } ?: ControlPolicy.HOST
        val phase = enumValues<RoundPhase>().firstOrNull { it.name == room.phase } ?: RoundPhase.WAITING
        val roundNumber = room.roundNumber.toInt().coerceAtLeast(1)
        val prevPhase = lastOnlinePhase
        lastOnlinePhase = phase

        // Host syncs memberUids onto existing player docs when a newcomer joins
        if (room.hostUid == myUid && players.any { it.memberUids.size != room.memberUids.size }) {
            viewModelScope.launch {
                onlineRepo.syncPlayerMemberLists(room.code, room.memberUids)
            }
        }

        // Detect rematch reset back to round 1 so every player draws a fresh shuffled hand
        val isRematchReset = phase == RoundPhase.PLAYING &&
            roundNumber == 1 &&
            myHand != null &&
            (prevPhase == RoundPhase.FINISHED || prevPhase == RoundPhase.REVEALED || myHand.roundNumber.toInt() > 1)
        if (isRematchReset) {
            lastDrawnOnlineRound = 1
            lastCommittedRevealRound = -1
            lastSavedOnlineMatchKey = null
            viewModelScope.launch {
                onlineRepo.resetOwnHandForNewMatch(room.code, room.handSize.toInt())
            }
        } else if (phase == RoundPhase.PLAYING && myHand != null && roundNumber > lastDrawnOnlineRound) {
            // Auto-draw own card when round advances
            lastDrawnOnlineRound = roundNumber
            viewModelScope.launch {
                onlineRepo.drawOwnCardForRound(room.code, roundNumber, room.handSize.toInt(), myHand)
            }
        }

        // Auto-publish own secret card when showdown phase begins
        if (phase == RoundPhase.REVEALED && myHand != null) {
            val myPlayer = players.firstOrNull { it.uid == myUid }
            if (myPlayer != null && myPlayer.revealedCard.toInt() == 0 && myHand.currentCard.toInt() > 0) {
                viewModelScope.launch {
                    onlineRepo.publishRevealedCard(room.code, myHand.currentCard.toInt())
                }
            }
        }

        val seats = players.map { p ->
            val isMine = p.uid == myUid
            val status = enumValues<PlayerActionStatus>().firstOrNull { it.name == p.status }
                ?: PlayerActionStatus.WAITING
            val visibleCard = when {
                phase == RoundPhase.REVEALED || phase == RoundPhase.FINISHED -> p.revealedCard.toInt()
                isMine -> myHand?.currentCard?.toInt() ?: 0
                else -> 0
            }
            val visibleFlipped = when {
                phase == RoundPhase.REVEALED || phase == RoundPhase.FINISHED -> true
                isMine -> myHand?.flipped ?: p.flipped
                else -> false
            }
            SeatState(
                slot = p.slot.toInt(),
                uid = p.uid,
                name = p.displayName,
                team = p.team.toInt(),
                currentCard = visibleCard,
                flipped = visibleFlipped,
                revealedToAll = phase == RoundPhase.REVEALED || phase == RoundPhase.FINISHED,
                wins = p.wins.toInt(),
                handRemaining = p.handRemaining.toInt(),
                status = status,
                isWinnerHighlight = room.winnerSlot.toInt() >= 0 && p.slot.toInt() == room.winnerSlot.toInt(),
                isLocalPlayer = isMine
            )
        }

        val allCardsPublished = players.isNotEmpty() && players.all { it.revealedCard.toInt() > 0 }
        val localPreviewResult = if (phase == RoundPhase.REVEALED && allCardsPublished) {
            GameEngine.evaluateShowdown(
                roundNumber = roundNumber,
                currentPot = room.potCount.toInt(),
                carryRule = carryRule,
                groupMode = groupMode,
                seats = seats
            )
        } else null

        // Play reveal sound on every connected device on PLAYING -> REVEALED transition
        if (prevPhase == RoundPhase.PLAYING && phase == RoundPhase.REVEALED) {
            val isTie = localPreviewResult?.second?.isTie ?: false
            if (isTie) sound.playRevealTie(_uiState.value.settings.soundVolume)
            else sound.playRevealWin(_uiState.value.settings.soundVolume)
        }

        // Host deterministically commits showdown outcome once all players publish revealedCard
        if (phase == RoundPhase.REVEALED &&
            room.hostUid == myUid &&
            room.lastResultTitle.isBlank() &&
            lastCommittedRevealRound != roundNumber &&
            localPreviewResult != null
        ) {
            lastCommittedRevealRound = roundNumber
            val (evaluatedSeats, result) = localPreviewResult
            val winsMap = evaluatedSeats.associate { it.uid to it.wins }.filterKeys { it.isNotBlank() }
            val winnerSlot = result.winnerSlots.firstOrNull() ?: -1
            viewModelScope.launch {
                onlineRepo.commitShowdownOutcome(
                    roomCode = room.code,
                    newPot = result.newPot,
                    winnerSlot = winnerSlot,
                    title = result.title,
                    detail = result.detail,
                    playerWins = winsMap
                )
            }
        }

        // Auto-save completed online match once per finished game
        if (phase == RoundPhase.FINISHED) {
            val matchKey = "${room.code}_$roundNumber"
            if (lastSavedOnlineMatchKey != matchKey) {
                lastSavedOnlineMatchKey = matchKey
                val leader = GameEngine.computeMatchLeader(groupMode, seats)
                viewModelScope.launch {
                    onlineRepo.saveMatchRecord(room.code, groupMode, leader, roundNumber)
                    prefs.appendMatchHistory(
                        LocalMatchHistoryEntry(
                            id = UUID.randomUUID().toString(),
                            modeName = "أونلاين • ${room.code}",
                            groupModeName = groupMode.labelAr,
                            winnerLabel = leader,
                            roundsPlayed = roundNumber,
                            timestampMillis = System.currentTimeMillis()
                        )
                    )
                }
            }
        }

        val banner = when {
            phase == RoundPhase.WAITING -> "غرفة أونلاين ${room.code} — بانتظار الأصدقاء (${room.memberUids.size}/${room.maxPlayers})."
            phase == RoundPhase.REVEALED && room.lastResultTitle.isNotBlank() -> "${room.lastResultTitle} — ${room.lastResultDetail}"
            phase == RoundPhase.REVEALED && localPreviewResult != null -> "${localPreviewResult.second.title} — ${localPreviewResult.second.detail}"
            phase == RoundPhase.REVEALED -> "جارٍ تجميع بطاقات اللاعبين لكشف النتيجة..."
            phase == RoundPhase.FINISHED -> "انتهت المباراة! المتصدر: ${GameEngine.computeMatchLeader(groupMode, seats)}"
            else -> "الجولة $roundNumber — اقلب بطاقتك 3D ثم اضغط «كشف المواجهة»."
        }

        _uiState.update { state ->
            state.copy(
                connectionMode = ConnectionMode.ONLINE,
                isBusy = false,
                settings = state.settings.copy(
                    groupMode = groupMode,
                    handSize = room.handSize.toInt(),
                    totalRounds = room.totalRounds.toInt(),
                    carryRule = carryRule,
                    controlPolicy = controlPolicy
                ),
                roundNumber = roundNumber,
                potCount = room.potCount.toInt(),
                phase = phase,
                seats = seats,
                bannerMessage = banner,
                errorBanner = null,
                onlineRoom = OnlineRoomInfo(
                    code = room.code,
                    hostUid = room.hostUid,
                    memberUids = room.memberUids,
                    phase = phase,
                    shareLink = "awraq://room/${room.code}",
                    revealVotes = room.revealVotes.filter { it in room.memberUids },
                    nextVotes = room.nextVotes.filter { it in room.memberUids },
                    isConnected = true
                )
            )
        }
    }
}
