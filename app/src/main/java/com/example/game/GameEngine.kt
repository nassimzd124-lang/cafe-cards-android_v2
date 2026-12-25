package com.example.game

import kotlin.random.Random

/**
 * Pure deterministic rules engine for «أوراق المقهى».
 *
 * Showdown rule:
 * - If exactly one card is (1), it dominates and wins immediately.
 * - If two or more cards are (1), the showdown is decided by the highest card
 *   among the remaining non-(1) cards. If no other cards exist or they tie,
 *   the round is a tie and the reserved pot rule (تراكم / تقسيم / تصفير) applies.
 * - If no card is (1), the highest card value wins (tie triggers pot rule).
 */
object GameEngine {

    private val deckPool = (1..13).toList()

    fun generateHand(handSize: Int, random: Random = Random.Default): List<Int> {
        val result = mutableListOf<Int>()
        while (result.size < handSize) {
            result.addAll(deckPool.shuffled(random))
        }
        return result.take(handSize)
    }

    fun createInitialSeats(
        groupMode: GroupMode,
        handSize: Int,
        random: Random = Random.Default
    ): List<SeatState> {
        return (0 until groupMode.seatCount).map { slot ->
            val hand = generateHand(handSize, random)
            val drawnCard = hand.first()
            val remaining = hand.drop(1)
            val team = if (groupMode == GroupMode.TEAMS) slot % 2 else slot
            val name = if (groupMode == GroupMode.TEAMS) {
                val teamLabel = if (team == 0) "أ" else "ب"
                val memberNum = if (slot < 2) 1 else 2
                "فريق $teamLabel • $memberNum"
            } else {
                "المجموعة ${slot + 1}"
            }
            SeatState(
                slot = slot,
                name = name,
                team = team,
                currentCard = drawnCard,
                flipped = false,
                revealedToAll = false,
                wins = 0,
                handRemaining = remaining.size,
                deckValues = remaining,
                status = PlayerActionStatus.DRAWN,
                redrawUsedInRound = false,
                isWinnerHighlight = false,
                isLocalPlayer = true
            )
        }
    }

    fun redrawSeat(seat: SeatState, handSize: Int, random: Random = Random.Default): SeatState {
        val pool = if (seat.deckValues.isNotEmpty()) {
            seat.deckValues.shuffled(random)
        } else {
            generateHand(handSize, random)
        }
        val nextCard = pool.first()
        val remaining = pool.drop(1)
        return seat.copy(
            currentCard = nextCard,
            flipped = false,
            revealedToAll = false,
            deckValues = remaining,
            handRemaining = remaining.size,
            status = PlayerActionStatus.DRAWN,
            redrawUsedInRound = true,
            isWinnerHighlight = false
        )
    }

    fun drawNextRoundForSeats(
        seats: List<SeatState>,
        handSize: Int,
        random: Random = Random.Default
    ): List<SeatState> {
        return seats.map { seat ->
            val pool = if (seat.deckValues.isNotEmpty()) {
                seat.deckValues
            } else {
                generateHand(handSize, random)
            }
            val nextCard = pool.first()
            val remaining = pool.drop(1)
            seat.copy(
                currentCard = nextCard,
                flipped = false,
                revealedToAll = false,
                deckValues = remaining,
                handRemaining = remaining.size,
                status = PlayerActionStatus.DRAWN,
                redrawUsedInRound = false,
                isWinnerHighlight = false
            )
        }
    }

    fun evaluateShowdown(
        roundNumber: Int,
        currentPot: Int,
        carryRule: CarryRule,
        groupMode: GroupMode,
        seats: List<SeatState>
    ): Pair<List<SeatState>, RoundResult> {
        val cardsMap = seats.associate { it.slot to it.currentCard }
        val activeSeats = seats.filter { it.currentCard > 0 }
        val ones = activeSeats.filter { it.currentCard == 1 }
        val others = activeSeats.filter { it.currentCard != 1 }

        val winningSlots: List<Int>
        val tiedSeats: List<SeatState>
        val reasonText: String

        when {
            activeSeats.isEmpty() -> {
                winningSlots = emptyList()
                tiedSeats = emptyList()
                reasonText = "لم تُسحب أي بطاقات في هذه الجولة."
            }

            // Exactly one (1) card -> dominant instant win!
            ones.size == 1 -> {
                val winner = ones.first()
                winningSlots = if (groupMode == GroupMode.TEAMS) {
                    activeSeats.filter { it.team == winner.team }.map { it.slot }
                } else {
                    listOf(winner.slot)
                }
                tiedSeats = emptyList()
                reasonText = if (groupMode == GroupMode.TEAMS) {
                    "ظهرت ورقة (1) واحدة مهيمنة لصالح ${teamNameAr(winner.team)}!"
                } else {
                    "ظهرت ورقة (1) واحدة مهيمنة — فوز مباشر لـ ${winner.name}!"
                }
            }

            // Two or more (1) cards -> decided by highest among remaining non-(1) cards
            ones.size >= 2 -> {
                if (others.isEmpty()) {
                    winningSlots = emptyList()
                    tiedSeats = ones
                    val names = formatContenderNames(groupMode, tiedSeats)
                    reasonText = "التقت ورقة (1) مع (1) بين $names بدون أوراق أخرى — تعادل!"
                } else {
                    val maxOther = others.maxOf { it.currentCard }
                    val topOthers = others.filter { it.currentCard == maxOther }
                    if (groupMode == GroupMode.TEAMS) {
                        val winningTeams = topOthers.map { it.team }.distinct()
                        if (winningTeams.size == 1) {
                            winningSlots = activeSeats.filter { it.team == winningTeams.first() }.map { it.slot }
                            tiedSeats = emptyList()
                            reasonText = "التقى (1) مع (1) فحسمتها أكبر ورقة متبقية ($maxOther) لـ ${teamNameAr(winningTeams.first())}!"
                        } else {
                            winningSlots = emptyList()
                            tiedSeats = activeSeats.filter { it.team in winningTeams }
                            reasonText = "التقى (1) مع (1) وتساوى الفريقان على أكبر ورقة ($maxOther) — تعادل!"
                        }
                    } else {
                        if (topOthers.size == 1) {
                            val winner = topOthers.first()
                            winningSlots = listOf(winner.slot)
                            tiedSeats = emptyList()
                            reasonText = "التقى (1) مع (1) فحسمتها أكبر ورقة متبقية ($maxOther) لـ ${winner.name}!"
                        } else {
                            winningSlots = emptyList()
                            tiedSeats = topOthers
                            val names = formatContenderNames(groupMode, tiedSeats)
                            reasonText = "التقى (1) مع (1) وتساوى $names على ($maxOther) — تعادل!"
                        }
                    }
                }
            }

            // No (1) cards -> highest card wins
            else -> {
                val maxCard = others.maxOf { it.currentCard }
                val topSeats = others.filter { it.currentCard == maxCard }
                if (groupMode == GroupMode.TEAMS) {
                    val winningTeams = topSeats.map { it.team }.distinct()
                    if (winningTeams.size == 1) {
                        winningSlots = activeSeats.filter { it.team == winningTeams.first() }.map { it.slot }
                        tiedSeats = emptyList()
                        reasonText = "أعلى ورقة ($maxCard) من نصيب ${teamNameAr(winningTeams.first())}."
                    } else {
                        winningSlots = emptyList()
                        tiedSeats = activeSeats.filter { it.team in winningTeams }
                        reasonText = "تساوى الفريقان على أعلى ورقة ($maxCard) — تعادل!"
                    }
                } else {
                    if (topSeats.size == 1) {
                        val winner = topSeats.first()
                        winningSlots = listOf(winner.slot)
                        tiedSeats = emptyList()
                        reasonText = "أعلى ورقة ($maxCard) لصالح ${winner.name}."
                    } else {
                        winningSlots = emptyList()
                        tiedSeats = topSeats
                        val names = formatContenderNames(groupMode, tiedSeats)
                        reasonText = "تساوى $names على أعلى ورقة ($maxCard) — تعادل!"
                    }
                }
            }
        }

        val isTie = winningSlots.isEmpty()
        // Simple café scoring: every active player places 1 card on the table,
        // and the winner sweeps ALL cards on the table + any held tie pile.
        val tableCards = activeSeats.size
        val poolTotal = tableCards + currentPot

        val updatedSeats: List<SeatState>
        val newPot: Int
        val title: String
        val detail: String
        val pointsAwarded: Int

        if (!isTie) {
            pointsAwarded = poolTotal
            newPot = 0
            val winnerLabel = if (groupMode == GroupMode.TEAMS) {
                teamNameAr(seats.first { it.slot == winningSlots.first() }.team)
            } else {
                seats.first { it.slot == winningSlots.first() }.name
            }
            title = "فوز $winnerLabel (+$pointsAwarded)"
            detail = if (currentPot > 0) {
                "$reasonText أخذ كل أوراق الطاولة ($tableCards) + المحجوز ($currentPot) = $pointsAwarded أوراق!"
            } else {
                "$reasonText أخذ كل أوراق الطاولة ($tableCards)."
            }
            updatedSeats = seats.map { seat ->
                val isWin = seat.slot in winningSlots
                seat.copy(
                    flipped = true,
                    revealedToAll = true,
                    wins = if (isWin) seat.wins + pointsAwarded else seat.wins,
                    isWinnerHighlight = isWin,
                    status = PlayerActionStatus.READY
                )
            }
        } else if (activeSeats.isEmpty()) {
            newPot = currentPot
            pointsAwarded = 0
            title = "لا توجد أوراق"
            detail = reasonText
            updatedSeats = seats.map {
                it.copy(flipped = true, revealedToAll = true, isWinnerHighlight = false, status = PlayerActionStatus.READY)
            }
        } else {
            when (carryRule) {
                CarryRule.ACCUMULATE -> {
                    // Classic café hold: all played cards stay on the table until someone wins the pile
                    newPot = poolTotal
                    val nextRoundTotal = newPot + tableCards
                    pointsAwarded = 0
                    title = if (currentPot > 0) {
                        "تعادل — المحجوز: $newPot أوراق"
                    } else {
                        "تعادل — حُجزت $newPot أوراق"
                    }
                    detail = "$reasonText تبقى أوراق الطاولة محجوزة — الجولة القادمة على $nextRoundTotal أوراق!"
                    updatedSeats = seats.map {
                        it.copy(
                            flipped = true,
                            revealedToAll = true,
                            isWinnerHighlight = false,
                            status = PlayerActionStatus.READY
                        )
                    }
                }

                CarryRule.SPLIT -> {
                    // Fair café split: divide table + held cards among tied contenders ONLY;
                    // any indivisible remainder stays on the table.
                    val recipients = tiedSeats.ifEmpty { activeSeats }
                    val tiedCount = if (groupMode == GroupMode.TEAMS) {
                        recipients.map { it.team }.distinct().size.coerceAtLeast(1)
                    } else {
                        recipients.size.coerceAtLeast(1)
                    }
                    val perRecipient = poolTotal / tiedCount
                    val remainder = poolTotal % tiedCount
                    val recipientSlots = recipients.map { it.slot }.toSet()
                    val recipientNames = formatContenderNames(groupMode, recipients)
                    newPot = remainder
                    pointsAwarded = perRecipient

                    when {
                        perRecipient == 0 -> {
                            title = "تعادل — حُجزت ($newPot)"
                            detail = "$reasonText تبقى ($poolTotal) أوراق محجوزة لعدم قابلية قسمتها بالتساوي."
                        }

                        remainder > 0 -> {
                            title = "تعادل — (+$perRecipient) لكل متعادل وباقٍ ($remainder)"
                            detail = "$reasonText أخذ $recipientNames (+$perRecipient) وبقيت ($remainder) ورقة محجوزة."
                        }

                        else -> {
                            title = "تعادل — تقسيم (+$perRecipient)"
                            detail = "$reasonText تقاسم $recipientNames ($poolTotal) أوراق بالتساوي."
                        }
                    }

                    updatedSeats = seats.map { seat ->
                        seat.copy(
                            flipped = true,
                            revealedToAll = true,
                            wins = if (perRecipient > 0 && seat.slot in recipientSlots) seat.wins + perRecipient else seat.wins,
                            isWinnerHighlight = false,
                            status = PlayerActionStatus.READY
                        )
                    }
                }

                CarryRule.RESET -> {
                    newPot = 0
                    pointsAwarded = 0
                    title = "تعادل — سحب جديد"
                    detail = "$reasonText أُبعدت الأوراق وتبدأ الجولة التالية من جديد على $tableCards أوراق."
                    updatedSeats = seats.map {
                        it.copy(
                            flipped = true,
                            revealedToAll = true,
                            isWinnerHighlight = false,
                            status = PlayerActionStatus.READY
                        )
                    }
                }
            }
        }

        return updatedSeats to RoundResult(
            roundNumber = roundNumber,
            title = title,
            detail = detail,
            winnerSlots = winningSlots,
            isTie = isTie,
            pointsAwarded = pointsAwarded,
            newPot = newPot,
            cardSnapshot = cardsMap
        )
    }

    private fun formatContenderNames(groupMode: GroupMode, contenders: List<SeatState>): String {
        return if (groupMode == GroupMode.TEAMS) {
            contenders.map { it.team }.distinct().joinToString(" و ") { teamNameAr(it) }
        } else {
            contenders.joinToString(" و ") { it.name }
        }
    }

    fun computeMatchLeader(groupMode: GroupMode, seats: List<SeatState>): String {
        if (seats.isEmpty()) return "—"
        return if (groupMode == GroupMode.TEAMS) {
            val teamAScore = seats.filter { it.team == 0 }.maxOfOrNull { it.wins } ?: 0
            val teamBScore = seats.filter { it.team == 1 }.maxOfOrNull { it.wins } ?: 0
            when {
                teamAScore > teamBScore -> "فريق أ ($teamAScore)"
                teamBScore > teamAScore -> "فريق ب ($teamBScore)"
                else -> "تعادل ($teamAScore - $teamBScore)"
            }
        } else {
            val maxWins = seats.maxOf { it.wins }
            val leaders = seats.filter { it.wins == maxWins }
            if (leaders.size == 1) "${leaders.first().name} ($maxWins)"
            else "تعادل بين ${leaders.size} مجموعات ($maxWins)"
        }
    }

    fun teamNameAr(team: Int): String = if (team == 0) "فريق أ" else "فريق ب"

    fun generateRoomCode(random: Random = Random.Default): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }
}
