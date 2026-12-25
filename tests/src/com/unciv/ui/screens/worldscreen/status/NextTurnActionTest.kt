package com.unciv.ui.screens.worldscreen.status

import com.unciv.logic.map.HexCoord
import com.unciv.logic.trade.Trade
import com.unciv.logic.trade.TradeRequest
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.unit.AutoPlay
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Answers
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

/** What the "Next turn" button and its checklist offer */
@RunWith(GdxTestRunner::class)
class NextTurnActionTest {
    private val game = TestGame().apply { makeHexagonalMap(3) }
    private val civ = game.addCiv(isPlayer = true)
    private val otherCiv = game.addCiv()

    private val screen = mock(WorldScreen::class.java, Answers.CALLS_REAL_METHODS).also {
        WorldScreen::class.java.getDeclaredField("viewingCiv").apply {
            isAccessible = true
            set(it, civ)
        }
        doReturn(game.gameInfo).`when`(it).gameInfo
        doReturn(com.unciv.UncivGame.Current).`when`(it).game
        doReturn(GameView(game.gameInfo, civ)).`when`(it).selectedGameView
        doReturn(mock(AutoPlay::class.java)).`when`(it).autoPlay
        doReturn(true).`when`(it).isPlayersTurn
    }

    private fun decisions() = NextTurnAction.getPendingDecisions(screen)

    @Test
    fun checklistHasAllThatCanBeDecided() {
        val city = game.addCity(civ, game.getTile(HexCoord.Zero))
        while (city.cityConstructions.constructionQueue.isNotEmpty())
            city.cityConstructions.removeFromQueue(0, false)
        game.addUnit("Warrior", civ, game.getTile(HexCoord(1, 0))).due = true
        // Founding the first city asks for this, long before there is a policy to pay for
        civ.policies.shouldOpenPolicyPicker = true
        assertFalse(civ.policies.canAdoptPolicy())

        assertEquals(listOf(NextTurnAction.PickConstruction, NextTurnAction.PickTech, NextTurnAction.NextUnit), decisions())
        assertEquals(NextTurnAction.PickConstruction, NextTurnAction.getPrimaryAction(screen))
        assertNull("None of these keeps the turn from ending", NextTurnAction.getMandatoryBlocker(screen))
    }

    @Test
    fun tradeAndGreatPersonComeFirstAndKeepTheTurnFromEnding() {
        game.addCity(civ, game.getTile(HexCoord.Zero))
        civ.greatPeople.freeGreatPeople = 1
        assertEquals(NextTurnAction.PickGreatPerson, NextTurnAction.getMandatoryBlocker(screen))
        civ.tradeRequests.add(TradeRequest(otherCiv.civID, Trade()))
        assertEquals(NextTurnAction.ReviewTrade, NextTurnAction.getMandatoryBlocker(screen))
        assertEquals(listOf(NextTurnAction.ReviewTrade, NextTurnAction.PickGreatPerson), decisions().take(2))
    }

    @Test
    fun nothingToDecideInSomebodyElsesTurn() {
        civ.greatPeople.freeGreatPeople = 1
        doReturn(false).`when`(screen).isPlayersTurn
        assertEquals(NextTurnAction.Waiting, NextTurnAction.getPrimaryAction(screen))
        assertTrue(decisions().isEmpty())
        assertNull(NextTurnAction.getMandatoryBlocker(screen))
    }
}
