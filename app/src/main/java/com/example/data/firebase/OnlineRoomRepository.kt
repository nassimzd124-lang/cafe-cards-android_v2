package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.game.ControlPolicy
import com.example.game.GameEngine
import com.example.game.GameSettings
import com.example.game.GroupMode
import com.example.game.PlayerActionStatus
import com.example.game.RoundPhase
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class OnlineRoomRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول عبر Google للانضمام إلى غرف الأونلاين.")
    }

    private fun currentDisplayName(): String {
        val raw = auth.currentUser?.displayName?.trim()
        return if (!raw.isNullOrBlank()) raw.take(40) else "لاعب"
    }

    fun currentUserId(): String? = auth.currentUser?.uid

    fun observeRoom(roomCode: String): Flow<FirestoreRoom?> = flow {
        val uid = requireUserId()
        val normalized = normalizeCode(roomCode)
        val path = "rooms/$normalized"
        emitAll(
            db.collection("rooms").document(normalized)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        FirestoreRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observePlayers(roomCode: String): Flow<List<FirestoreRoomPlayer>> = flow {
        val uid = requireUserId()
        val normalized = normalizeCode(roomCode)
        val path = "rooms/$normalized/players"
        emitAll(
            db.collection("rooms").document(normalized).collection("players")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        FirestoreRoomPlayer::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.slot }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMyPrivateHand(roomCode: String): Flow<FirestorePrivateHand?> = flow {
        val uid = requireUserId()
        val normalized = normalizeCode(roomCode)
        val path = "rooms/$normalized/privateHands/$uid"
        emitAll(
            db.collection("rooms").document(normalized)
                .collection("privateHands").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        FirestorePrivateHand::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeMatchHistory(): Flow<List<FirestoreMatchRecord>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/matchHistory"
        emitAll(
            db.collection("users").document(uid).collection("matchHistory")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        FirestoreMatchRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createRoom(settings: GameSettings): Result<String> {
        var path = "rooms"
        return try {
            val uid = requireUserId()
            // Retry up to 4 times to avoid rare room code collisions
            var chosenCode: String? = null
            repeat(4) {
                if (chosenCode == null) {
                    val candidate = GameEngine.generateRoomCode()
                    val existing = db.collection("rooms").document(candidate).get().await()
                    if (!existing.exists()) {
                        chosenCode = candidate
                    }
                }
            }
            val code = chosenCode ?: return Result.failure(
                IllegalStateException("تعذر توليد رمز غرفة فريد، حاول مرة أخرى.")
            )
            val roomRef = db.collection("rooms").document(code)
            path = roomRef.path

            val roomPayload = mapOf(
                "code" to code,
                "hostUid" to uid,
                "memberUids" to listOf(uid),
                "maxPlayers" to settings.groupMode.seatCount,
                "groupMode" to settings.groupMode.name,
                "handSize" to settings.handSize,
                "totalRounds" to settings.totalRounds,
                "carryRule" to settings.carryRule.name,
                "controlPolicy" to settings.controlPolicy.name,
                "roundNumber" to 1,
                "potCount" to 0,
                "phase" to RoundPhase.WAITING.name,
                "revealVotes" to emptyList<String>(),
                "nextVotes" to emptyList<String>(),
                "winnerSlot" to -1,
                "lastResultTitle" to "",
                "lastResultDetail" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            roomRef.set(roomPayload).await()

            val deck = GameEngine.generateHand(settings.handSize)
            val drawn = deck.first()
            val remaining = deck.drop(1)

            roomRef.collection("players").document(uid).set(
                mapOf(
                    "uid" to uid,
                    "displayName" to currentDisplayName(),
                    "slot" to 0,
                    "team" to 0,
                    "status" to PlayerActionStatus.DRAWN.name,
                    "handRemaining" to remaining.size,
                    "wins" to 0,
                    "flipped" to false,
                    "revealedCard" to 0,
                    "memberUids" to listOf(uid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            roomRef.collection("privateHands").document(uid).set(
                mapOf(
                    "uid" to uid,
                    "currentCard" to drawn,
                    "flipped" to false,
                    "deckValues" to remaining,
                    "roundNumber" to 1,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(friendlyError(e, "تعذر إنشاء الغرفة الأونلاين."))
        }
    }

    suspend fun joinRoom(rawCode: String): Result<String> {
        val code = normalizeCode(rawCode)
        if (code.length !in 4..10) {
            return Result.failure(IllegalArgumentException("رمز الغرفة غير صالح (4 إلى 10 أحرف أو أرقام)."))
        }
        val path = "rooms/$code"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("rooms").document(code)

            // Atomic transaction prevents race conditions when two friends join simultaneously
            val joinResult = db.runTransaction { tx ->
                val snap = tx.get(roomRef)
                if (!snap.exists()) {
                    throw IllegalStateException("لم يتم العثور على غرفة بالرمز $code.")
                }
                val room = snap.toObject(FirestoreRoom::class.java)
                    ?: throw IllegalStateException("بيانات الغرفة غير صالحة.")

                val existingMembers = room.memberUids
                val newMembers = if (uid in existingMembers) {
                    existingMembers
                } else {
                    if (room.phase != RoundPhase.WAITING.name) {
                        throw IllegalStateException("بدأت اللعبة بالفعل في هذه الغرفة.")
                    }
                    if (existingMembers.size >= room.maxPlayers.toInt()) {
                        throw IllegalStateException("الغرفة ممتلئة حالياً (${existingMembers.size}/${room.maxPlayers}).")
                    }
                    val updated = existingMembers + uid
                    tx.update(
                        roomRef,
                        mapOf(
                            "memberUids" to updated,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    updated
                }
                room to newMembers
            }.await()

            val (room, newMembers) = joinResult
            val slotIndex = newMembers.indexOf(uid).coerceAtLeast(0).coerceAtMost(3)
            val groupMode = enumValues<GroupMode>().firstOrNull { it.name == room.groupMode } ?: GroupMode.THREE
            val team = if (groupMode == GroupMode.TEAMS) slotIndex % 2 else slotIndex
            val handSize = room.handSize.toInt().let { if (it in listOf(6, 8, 12)) it else 8 }

            val myPlayerRef = roomRef.collection("players").document(uid)
            val existingPlayer = myPlayerRef.get().await()
            if (!existingPlayer.exists()) {
                val deck = GameEngine.generateHand(handSize)
                val drawn = deck.first()
                val remaining = deck.drop(1)

                myPlayerRef.set(
                    mapOf(
                        "uid" to uid,
                        "displayName" to currentDisplayName(),
                        "slot" to slotIndex,
                        "team" to team,
                        "status" to PlayerActionStatus.DRAWN.name,
                        "handRemaining" to remaining.size,
                        "wins" to 0,
                        "flipped" to false,
                        "revealedCard" to 0,
                        "memberUids" to newMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                roomRef.collection("privateHands").document(uid).set(
                    mapOf(
                        "uid" to uid,
                        "currentCard" to drawn,
                        "flipped" to false,
                        "deckValues" to remaining,
                        "roundNumber" to room.roundNumber.toInt().coerceAtLeast(1),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                myPlayerRef.update(
                    mapOf(
                        "memberUids" to newMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(friendlyError(e, "تعذر الانضمام إلى الغرفة."))
        }
    }

    suspend fun syncPlayerMemberLists(roomCode: String, memberUids: List<String>): Result<Unit> {
        val code = normalizeCode(roomCode)
        val path = "rooms/$code/players"
        return try {
            requireUserId()
            memberUids.forEach { memberId ->
                try {
                    val docRef = db.collection("rooms").document(code)
                        .collection("players").document(memberId)
                    docRef.update(
                        mapOf(
                            "memberUids" to memberUids,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } catch (docErr: FirebaseFirestoreException) {
                    // Newcomer may still be creating their seat doc; skip instead of aborting the loop
                    if (docErr.code != FirebaseFirestoreException.Code.NOT_FOUND) {
                        throw docErr
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun startGame(roomCode: String, memberUids: List<String> = emptyList()): Result<Unit> {
        val code = normalizeCode(roomCode)
        val path = "rooms/$code"
        return try {
            requireUserId()
            val roomRef = db.collection("rooms").document(code)
            // Reset all seated player states cleanly before starting/restarting match
            memberUids.forEach { memberId ->
                try {
                    roomRef.collection("players").document(memberId).update(
                        mapOf(
                            "wins" to 0,
                            "revealedCard" to 0,
                            "flipped" to false,
                            "status" to PlayerActionStatus.DRAWN.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } catch (docErr: FirebaseFirestoreException) {
                    if (docErr.code != FirebaseFirestoreException.Code.NOT_FOUND) {
                        throw docErr
                    }
                }
            }
            roomRef.update(
                mapOf(
                    "phase" to RoundPhase.PLAYING.name,
                    "roundNumber" to 1,
                    "potCount" to 0,
                    "revealVotes" to emptyList<String>(),
                    "nextVotes" to emptyList<String>(),
                    "winnerSlot" to -1,
                    "lastResultTitle" to "",
                    "lastResultDetail" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(friendlyError(e, "تعذر بدء المباراة."))
        }
    }

    suspend fun resetOwnHandForNewMatch(roomCode: String, handSize: Int): Result<Unit> {
        val code = normalizeCode(roomCode)
        val path = "rooms/$code/privateHands"
        return try {
            val uid = requireUserId()
            val deck = GameEngine.generateHand(handSize)
            val drawn = deck.first()
            val remaining = deck.drop(1)
            val roomRef = db.collection("rooms").document(code)

            roomRef.collection("privateHands").document(uid).update(
                mapOf(
                    "currentCard" to drawn,
                    "flipped" to false,
                    "deckValues" to remaining,
                    "roundNumber" to 1,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            roomRef.collection("players").document(uid).update(
                mapOf(
                    "flipped" to false,
                    "revealedCard" to 0,
                    "handRemaining" to remaining.size,
                    "status" to PlayerActionStatus.DRAWN.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateOwnFlip(roomCode: String, flipped: Boolean): Result<Unit> {
        val code = normalizeCode(roomCode)
        val path = "rooms/$code/privateHands"
        return try {
            val uid = requireUserId()
            val status = if (flipped) PlayerActionStatus.FLIPPED.name else PlayerActionStatus.DRAWN.name
            val roomRef = db.collection("rooms").document(code)
            roomRef.collection("privateHands").document(uid).update(
                mapOf(
                    "flipped" to flipped,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            roomRef.collection("players").document(uid).update(
                mapOf(
                    "flipped" to flipped,
                    "status" to status,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(friendlyError(e, "تعذر تحديث حالة البطاقة."))
        }
    }

    suspend fun redrawOwnCard(roomCode: String, handSize: Int, currentHand: FirestorePrivateHand): Result<Unit> {
        val code = normalizeCode(roomCode)
        val path = "rooms/$code/privateHands"
        return try {
            val uid = requireUserId()
            val pool = if (currentHand.deckValues.isNotEmpty()) {
                currentHand.deckValues.map { it.toInt() }.shuffled()
            } else {
                GameEngine.generateHand(handSize)
            }
            val nextCard = pool.first()
            val remaining = pool.drop(1)
            val roomRef = db.collection("rooms").document(code)

            roomRef.collection("privateHands").document(uid).update(
                mapOf(
                    "currentCard" to nextCard,
                    "flipped" to false,
                    "deckValues" to remaining,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            roomRef.collection("players").document(uid).update(
                mapOf(
                    "flipped" to false,
                    "handRemaining" to remaining.size,
                    "revealedCard" to 0,
                    "status" to PlayerActionStatus.DRAWN.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(friendlyError(e, "تعذرت إعادة السحب."))
        }
    }

    suspend fun publishRevealedCard(roomCode: String, cardValue: Int): Result<Unit> {
        val code = normalizeCode(roomCode)
        val path = "rooms/$code/players"
        return try {
            val uid = requireUserId()
            db.collection("rooms").document(code)
                .collection("players").document(uid)
                .update(
                    mapOf(
                        "flipped" to true,
                        "revealedCard" to cardValue.coerceIn(1, 13),
                        "status" to PlayerActionStatus.READY.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun requestOrTriggerReveal(room: FirestoreRoom): Result<Boolean> {
        val code = normalizeCode(room.code)
        val path = "rooms/$code"
        return try {
            val uid = requireUserId()
            val isHost = room.hostUid == uid
            val policy = enumValues<ControlPolicy>().firstOrNull { it.name == room.controlPolicy }
                ?: ControlPolicy.HOST

            if (isHost || policy == ControlPolicy.VOTE) {
                val activeVotes = room.revealVotes.filter { it in room.memberUids }
                val updatedVotes = if (uid in activeVotes) activeVotes else activeVotes + uid
                val requiredVotes = (room.memberUids.size / 2) + 1
                val shouldRevealNow = (isHost && policy == ControlPolicy.HOST) || updatedVotes.size >= requiredVotes

                if (shouldRevealNow) {
                    db.collection("rooms").document(code).update(
                        mapOf(
                            "phase" to RoundPhase.REVEALED.name,
                            "revealVotes" to updatedVotes,
                            "nextVotes" to emptyList<String>(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    Result.success(true)
                } else {
                    db.collection("rooms").document(code).update(
                        mapOf(
                            "revealVotes" to updatedVotes,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    Result.success(false)
                }
            } else {
                Result.failure(IllegalStateException("كشف المواجهة متاح للمضيف فقط في إعدادات الغرفة."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(friendlyError(e, "تعذر تنفيذ كشف المواجهة."))
        }
    }

    suspend fun commitShowdownOutcome(
        roomCode: String,
        newPot: Int,
        winnerSlot: Int,
        title: String,
        detail: String,
        playerWins: Map<String, Int>
    ): Result<Unit> {
        val code = normalizeCode(roomCode)
        val path = "rooms/$code"
        return try {
            requireUserId()
            val roomRef = db.collection("rooms").document(code)
            roomRef.update(
                mapOf(
                    "potCount" to newPot,
                    "winnerSlot" to winnerSlot,
                    "lastResultTitle" to title.take(160),
                    "lastResultDetail" to detail.take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            playerWins.forEach { (playerUid, wins) ->
                try {
                    roomRef.collection("players").document(playerUid).update(
                        mapOf(
                            "wins" to wins,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } catch (docErr: FirebaseFirestoreException) {
                    if (docErr.code != FirebaseFirestoreException.Code.NOT_FOUND) throw docErr
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun requestOrTriggerNextRound(room: FirestoreRoom): Result<Boolean> {
        val code = normalizeCode(room.code)
        val path = "rooms/$code"
        return try {
            val uid = requireUserId()
            val isHost = room.hostUid == uid
            val policy = enumValues<ControlPolicy>().firstOrNull { it.name == room.controlPolicy }
                ?: ControlPolicy.HOST

            if (isHost || policy == ControlPolicy.VOTE) {
                val activeVotes = room.nextVotes.filter { it in room.memberUids }
                val updatedVotes = if (uid in activeVotes) activeVotes else activeVotes + uid
                val requiredVotes = (room.memberUids.size / 2) + 1
                val shouldAdvance = (isHost && policy == ControlPolicy.HOST) || updatedVotes.size >= requiredVotes

                if (shouldAdvance) {
                    val totalRounds = room.totalRounds.toInt()
                    val hasHeldPot = room.potCount.toInt() > 0
                    val finished = totalRounds > 0 && room.roundNumber.toInt() >= totalRounds && !hasHeldPot
                    val updates = if (finished) {
                        mapOf(
                            "phase" to RoundPhase.FINISHED.name,
                            "nextVotes" to emptyList<String>(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    } else {
                        mapOf(
                            "phase" to RoundPhase.PLAYING.name,
                            "roundNumber" to room.roundNumber.toInt() + 1,
                            "revealVotes" to emptyList<String>(),
                            "nextVotes" to emptyList<String>(),
                            "winnerSlot" to -1,
                            "lastResultTitle" to "",
                            "lastResultDetail" to "",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    }
                    db.collection("rooms").document(code).update(updates).await()
                    Result.success(true)
                } else {
                    db.collection("rooms").document(code).update(
                        mapOf(
                            "nextVotes" to updatedVotes,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    Result.success(false)
                }
            } else {
                Result.failure(IllegalStateException("الجولة التالية متاحة للمضيف فقط."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(friendlyError(e, "تعذر الانتقال للجولة التالية."))
        }
    }

    suspend fun drawOwnCardForRound(
        roomCode: String,
        roundNumber: Int,
        handSize: Int,
        currentHand: FirestorePrivateHand
    ): Result<Unit> {
        val code = normalizeCode(roomCode)
        val path = "rooms/$code/privateHands"
        return try {
            val uid = requireUserId()
            val pool = if (currentHand.deckValues.isNotEmpty()) {
                currentHand.deckValues.map { it.toInt() }
            } else {
                GameEngine.generateHand(handSize)
            }
            val nextCard = pool.first()
            val remaining = pool.drop(1)
            val roomRef = db.collection("rooms").document(code)

            roomRef.collection("privateHands").document(uid).update(
                mapOf(
                    "currentCard" to nextCard,
                    "flipped" to false,
                    "deckValues" to remaining,
                    "roundNumber" to roundNumber,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            roomRef.collection("players").document(uid).update(
                mapOf(
                    "flipped" to false,
                    "revealedCard" to 0,
                    "handRemaining" to remaining.size,
                    "status" to PlayerActionStatus.DRAWN.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateHostSettings(roomCode: String, settings: GameSettings): Result<Unit> {
        val code = normalizeCode(roomCode)
        val path = "rooms/$code"
        return try {
            requireUserId()
            db.collection("rooms").document(code).update(
                mapOf(
                    "maxPlayers" to settings.groupMode.seatCount,
                    "groupMode" to settings.groupMode.name,
                    "handSize" to settings.handSize,
                    "totalRounds" to settings.totalRounds,
                    "carryRule" to settings.carryRule.name,
                    "controlPolicy" to settings.controlPolicy.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(friendlyError(e, "تعذر تحديث إعدادات الغرفة."))
        }
    }

    suspend fun leaveOrCloseRoom(room: FirestoreRoom): Result<Unit> {
        val code = normalizeCode(room.code)
        val path = "rooms/$code"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("rooms").document(code)
            try {
                roomRef.collection("privateHands").document(uid).delete().await()
            } catch (_: Exception) {
            }
            try {
                roomRef.collection("players").document(uid).delete().await()
            } catch (_: Exception) {
            }
            if (room.hostUid == uid) {
                roomRef.delete().await()
            } else {
                val remainingMembers = room.memberUids.filter { it != uid }
                if (remainingMembers.isNotEmpty()) {
                    roomRef.update(
                        mapOf(
                            "memberUids" to remainingMembers,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveMatchRecord(
        roomCode: String,
        groupMode: GroupMode,
        winnerLabel: String,
        roundsPlayed: Int
    ): Result<Unit> {
        var path = "users/unauthenticated/matchHistory"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("matchHistory").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "roomCode" to roomCode.take(20),
                    "groupMode" to groupMode.name,
                    "winnerLabel" to winnerLabel.take(100),
                    "roundsPlayed" to roundsPlayed,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private fun normalizeCode(raw: String): String {
        return raw.trim()
            .substringBefore("?")
            .substringBefore("#")
            .uppercase()
            .removePrefix("AWRAQ://ROOM/")
            .filter { it.isLetterOrDigit() }
    }

    private fun friendlyError(e: Exception, fallback: String): Exception {
        val fsCode = (e as? FirebaseFirestoreException)?.code
            ?: generateSequence(e.cause) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()?.code
        val msg = when (fsCode) {
            FirebaseFirestoreException.Code.UNAVAILABLE -> "تعذر الاتصال بالإنترنت. تحقق من الشبكة وحاول مجدداً."
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> "انتهت مهلة الاتصال، حاول مرة أخرى."
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> "ليست لديك صلاحية تنفيذ هذا الإجراء في الغرفة."
            FirebaseFirestoreException.Code.NOT_FOUND -> "الغرفة غير موجودة أو تم إغلاقها."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
        }
        return IllegalStateException(msg, e)
    }
}
