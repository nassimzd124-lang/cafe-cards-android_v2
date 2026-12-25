package com.example

import com.example.game.CarryRule
import com.example.game.GameEngine
import com.example.game.GroupMode
import com.example.game.SeatState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineUnitTest {

    @Test
    fun singleOneDominatesAndTakesAllThreeTableCards() {
        val seats = listOf(
            SeatState(slot = 0, name = "المجموعة 1", team = 0, currentCard = 1),
            SeatState(slot = 1, name = "المجموعة 2", team = 1, currentCard = 13),
            SeatState(slot = 2, name = "المجموعة 3", team = 2, currentCard = 10)
        )
        val (updated, result) = GameEngine.evaluateShowdown(
            roundNumber = 1,
            currentPot = 0,
            carryRule = CarryRule.ACCUMULATE,
            groupMode = GroupMode.THREE,
            seats = seats
        )
        assertFalse(result.isTie)
        assertEquals(listOf(0), result.winnerSlots)
        assertEquals(3, result.pointsAwarded)
        assertEquals(3, updated.first { it.slot == 0 }.wins)
        assertEquals(0, result.newPot)
    }

    @Test
    fun doubleOneInThreePlayersResolvesAndSweepsTablePlusPot() {
        val seats = listOf(
            SeatState(slot = 0, name = "المجموعة 1", team = 0, currentCard = 1),
            SeatState(slot = 1, name = "المجموعة 2", team = 1, currentCard = 1),
            SeatState(slot = 2, name = "المجموعة 3", team = 2, currentCard = 9)
        )
        // 3 table cards + 3 held cards from previous tie = 6 cards won!
        val (updated, result) = GameEngine.evaluateShowdown(
            roundNumber = 2,
            currentPot = 3,
            carryRule = CarryRule.ACCUMULATE,
            groupMode = GroupMode.THREE,
            seats = seats
        )
        assertFalse(result.isTie)
        assertEquals(listOf(2), result.winnerSlots)
        assertEquals(6, result.pointsAwarded)
        assertEquals(6, updated.first { it.slot == 2 }.wins)
        assertEquals(0, result.newPot)
    }

    @Test
    fun doubleOneWithNoOtherCardsTiesAndHoldsBothTableCards() {
        val seats = listOf(
            SeatState(slot = 0, name = "المجموعة 1", team = 0, currentCard = 1),
            SeatState(slot = 1, name = "المجموعة 2", team = 1, currentCard = 1)
        )
        // 2 table cards + 2 already held = 4 cards held
        val (_, result) = GameEngine.evaluateShowdown(
            roundNumber = 2,
            currentPot = 2,
            carryRule = CarryRule.ACCUMULATE,
            groupMode = GroupMode.TWO,
            seats = seats
        )
        assertTrue(result.isTie)
        assertEquals(4, result.newPot)
    }

    @Test
    fun resetPotClearsHeldCardsOnTie() {
        val seats = listOf(
            SeatState(slot = 0, name = "المجموعة 1", team = 0, currentCard = 7),
            SeatState(slot = 1, name = "المجموعة 2", team = 1, currentCard = 7)
        )
        val (_, result) = GameEngine.evaluateShowdown(
            roundNumber = 3,
            currentPot = 4,
            carryRule = CarryRule.RESET,
            groupMode = GroupMode.TWO,
            seats = seats
        )
        assertTrue(result.isTie)
        assertEquals(0, result.newPot)
    }

    @Test
    fun teamsModeAwardsAllFourCardsToWinningTeam() {
        val seats = listOf(
            SeatState(slot = 0, name = "فريق أ • 1", team = 0, currentCard = 1),
            SeatState(slot = 1, name = "فريق ب • 1", team = 1, currentCard = 12),
            SeatState(slot = 2, name = "فريق أ • 2", team = 0, currentCard = 5),
            SeatState(slot = 3, name = "فريق ب • 2", team = 1, currentCard = 8)
        )
        val (updated, result) = GameEngine.evaluateShowdown(
            roundNumber = 1,
            currentPot = 0,
            carryRule = CarryRule.ACCUMULATE,
            groupMode = GroupMode.TEAMS,
            seats = seats
        )
        assertEquals(listOf(0, 2), result.winnerSlots)
        assertEquals(4, result.pointsAwarded)
        assertEquals(4, updated.first { it.slot == 0 }.wins)
        assertEquals(4, updated.first { it.slot == 2 }.wins)
        assertEquals(0, updated.first { it.slot == 1 }.wins)
    }

    @Test
    fun splitRuleExcludesLosersAndHoldsRemainderCard() {
        val seats = listOf(
            SeatState(slot = 0, name = "المجموعة 1", team = 0, currentCard = 10),
            SeatState(slot = 1, name = "المجموعة 2", team = 1, currentCard = 10),
            SeatState(slot = 2, name = "المجموعة 3", team = 2, currentCard = 2)
        )
        // 3 table cards split among 2 tied contenders -> +1 each, remainder 1 card stays held
        val (updated, result) = GameEngine.evaluateShowdown(
            roundNumber = 1,
            currentPot = 0,
            carryRule = CarryRule.SPLIT,
            groupMode = GroupMode.THREE,
            seats = seats
        )
        assertTrue(result.isTie)
        assertEquals(1, updated.first { it.slot == 0 }.wins)
        assertEquals(1, updated.first { it.slot == 1 }.wins)
        assertEquals(0, updated.first { it.slot == 2 }.wins)
        assertEquals(1, result.newPot)
    }

    @Test
    fun splitRuleTwoPlayersSplitsTwoCardsEvenly() {
        val seats = listOf(
            SeatState(slot = 0, name = "المجموعة 1", team = 0, currentCard = 9),
            SeatState(slot = 1, name = "المجموعة 2", team = 1, currentCard = 9)
        )
        // 2 table cards split evenly between 2 tied players -> +1 each, 0 held
        val (updated, result) = GameEngine.evaluateShowdown(
            roundNumber = 1,
            currentPot = 0,
            carryRule = CarryRule.SPLIT,
            groupMode = GroupMode.TWO,
            seats = seats
        )
        assertTrue(result.isTie)
        assertEquals(1, updated.first { it.slot == 0 }.wins)
        assertEquals(1, updated.first { it.slot == 1 }.wins)
        assertEquals(0, result.newPot)
    }

    @Test
    fun splitRuleInTeamsModeSplitsFourCardsEvenlyPerTeam() {
        val seats = listOf(
            SeatState(slot = 0, name = "فريق أ • 1", team = 0, currentCard = 11),
            SeatState(slot = 1, name = "فريق ب • 1", team = 1, currentCard = 11),
            SeatState(slot = 2, name = "فريق أ • 2", team = 0, currentCard = 3),
            SeatState(slot = 3, name = "فريق ب • 2", team = 1, currentCard = 4)
        )
        // 4 table cards split across 2 tied teams -> +2 per team, 0 held
        val (updated, result) = GameEngine.evaluateShowdown(
            roundNumber = 1,
            currentPot = 0,
            carryRule = CarryRule.SPLIT,
            groupMode = GroupMode.TEAMS,
            seats = seats
        )
        assertTrue(result.isTie)
        assertEquals(2, updated.first { it.slot == 0 }.wins)
        assertEquals(2, updated.first { it.slot == 2 }.wins)
        assertEquals(2, updated.first { it.slot == 1 }.wins)
        assertEquals(2, updated.first { it.slot == 3 }.wins)
        assertEquals(0, result.newPot)
    }
}
