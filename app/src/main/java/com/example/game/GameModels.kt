package com.example.game

import androidx.compose.runtime.Immutable

enum class ConnectionMode(val labelAr: String, val badgeAr: String) {
    OFFLINE("محلي بدون إنترنت", "أوفلاين • جهاز واحد"),
    LAN("واي فاي محلي / LAN", "Wi-Fi متصل"),
    ONLINE("أونلاين عبر الإنترنت", "أونلاين • غرفة مشتركة")
}

enum class GroupMode(val seatCount: Int, val labelAr: String, val shortLabelAr: String) {
    TWO(2, "مجموعتان", "2 مجموعتان"),
    THREE(3, "3 مجموعات", "3 مجموعات"),
    FOUR(4, "4 مجموعات", "4 مجموعات"),
    TEAMS(4, "2 ضد 2 فرق", "2×2 فرق")
}

enum class CarryRule(val labelAr: String, val descriptionAr: String) {
    ACCUMULATE(
        "تراكم",
        "الفائز يأخذ كل أوراق الطاولة. وعند التعادل تبقى محجوزة حتى يأخذها الفائز التالي."
    ),
    SPLIT(
        "تقسيم",
        "تُقسم الأوراق بالتساوي بين المتعادلين فقط، وما يتبقى يبقى محجوزاً."
    ),
    RESET(
        "تصفير",
        "عند التعادل تُلغى الأوراق المحجوزة وتبدأ الجولة التالية من جديد."
    )
}

enum class ControlPolicy(val labelAr: String) {
    HOST("المضيف فقط"),
    VOTE("بالتصويت")
}

enum class RoundPhase {
    WAITING,
    PLAYING,
    REVEALED,
    FINISHED
}

enum class PlayerActionStatus(val labelAr: String) {
    WAITING("بانتظار"),
    DRAWN("سحب"),
    FLIPPED("قلب"),
    READY("جاهز")
}

@Immutable
data class GameSettings(
    val groupMode: GroupMode = GroupMode.THREE,
    val darkTheme: Boolean = true,
    val handSize: Int = 8,
    val totalRounds: Int = 8, // 0 means open / unlimited
    val carryRule: CarryRule = CarryRule.ACCUMULATE,
    val flipDurationMs: Int = 0,
    val soundVolume: Float = 1.0f,
    val controlPolicy: ControlPolicy = ControlPolicy.HOST
) {
    fun validRoundOptions(): List<Int> = when (handSize) {
        6 -> listOf(3, 4, 6, 0)
        8 -> listOf(4, 6, 8, 0)
        else -> listOf(6, 8, 12, 0)
    }
}

@Immutable
data class SeatState(
    val slot: Int,
    val uid: String = "",
    val name: String,
    val team: Int, // 0 or 1 (used in TEAMS mode)
    val currentCard: Int = 0, // 0 means not drawn; 1..13 actual card value
    val flipped: Boolean = false,
    val revealedToAll: Boolean = false,
    val wins: Int = 0,
    val handRemaining: Int = 8,
    val deckValues: List<Int> = emptyList(),
    val status: PlayerActionStatus = PlayerActionStatus.DRAWN,
    val redrawUsedInRound: Boolean = false,
    val isWinnerHighlight: Boolean = false,
    val isLocalPlayer: Boolean = true
)

@Immutable
data class RoundResult(
    val roundNumber: Int,
    val title: String,
    val detail: String,
    val winnerSlots: List<Int>,
    val isTie: Boolean,
    val pointsAwarded: Int,
    val newPot: Int,
    val cardSnapshot: Map<Int, Int>
)

@Immutable
data class LocalMatchHistoryEntry(
    val id: String,
    val modeName: String,
    val groupModeName: String,
    val winnerLabel: String,
    val roundsPlayed: Int,
    val timestampMillis: Long
)

@Immutable
data class OnlineRoomInfo(
    val code: String = "",
    val hostUid: String = "",
    val memberUids: List<String> = emptyList(),
    val phase: RoundPhase = RoundPhase.WAITING,
    val shareLink: String = "",
    val revealVotes: List<String> = emptyList(),
    val nextVotes: List<String> = emptyList(),
    val isConnected: Boolean = true,
    val statusMessage: String = ""
)

@Immutable
data class LanRoomInfo(
    val code: String = "",
    val hostIp: String = "",
    val port: Int = 0,
    val isHost: Boolean = false,
    val isConnected: Boolean = false,
    val discoveredRooms: List<DiscoveredLanRoom> = emptyList(),
    val statusMessage: String = ""
)

@Immutable
data class DiscoveredLanRoom(
    val code: String,
    val hostName: String,
    val hostAddress: String,
    val port: Int
)

fun cardDisplayRank(value: Int): String = when (value) {
    1 -> "1"
    11 -> "11"
    12 -> "12"
    13 -> "13"
    in 2..10 -> value.toString()
    else -> "?"
}

fun cardSuitSymbol(slot: Int, cardValue: Int): String {
    if (cardValue == 1) return "★"
    return when (slot % 4) {
        0 -> "♠"
        1 -> "♥"
        2 -> "♦"
        else -> "♣"
    }
}

fun isRedSuit(slot: Int, cardValue: Int): Boolean {
    return cardValue != 1 && (slot % 4 == 1 || slot % 4 == 2)
}
