package com.example.data.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FirestoreRoom(
    @DocumentId val id: String = "",
    val code: String = "",
    val hostUid: String = "",
    val memberUids: List<String> = emptyList(),
    val maxPlayers: Long = 3L,
    val groupMode: String = "THREE",
    val handSize: Long = 8L,
    val totalRounds: Long = 8L,
    val carryRule: String = "ACCUMULATE",
    val controlPolicy: String = "HOST",
    val roundNumber: Long = 1L,
    val potCount: Long = 0L,
    val phase: String = "WAITING",
    val revealVotes: List<String> = emptyList(),
    val nextVotes: List<String> = emptyList(),
    val winnerSlot: Long = -1L,
    val lastResultTitle: String = "",
    val lastResultDetail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreRoomPlayer(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val slot: Long = 0L,
    val team: Long = 0L,
    val status: String = "DRAWN",
    val handRemaining: Long = 8L,
    val wins: Long = 0L,
    val flipped: Boolean = false,
    val revealedCard: Long = 0L,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestorePrivateHand(
    @DocumentId val id: String = "",
    val uid: String = "",
    val currentCard: Long = 0L,
    val flipped: Boolean = false,
    val deckValues: List<Long> = emptyList(),
    val roundNumber: Long = 1L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreMatchRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val roomCode: String = "",
    val groupMode: String = "THREE",
    val winnerLabel: String = "",
    val roundsPlayed: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)
