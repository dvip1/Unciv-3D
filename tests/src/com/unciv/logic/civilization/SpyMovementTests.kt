package com.unciv.logic.civilization

import com.unciv.logic.civilization.diplomacy.DiplomacyFlags
import com.unciv.models.Spy
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.view.GameView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Where a spy can be sent */
@RunWith(GdxTestRunner::class)
class SpyMovementTests {

    @Test
    fun `Spy human movement matches EspionageScreen eligibility, blocks current city and flags promise`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val human = testGame.addCiv(isPlayer = true)
        val other = testGame.addCiv(isPlayer = false)
        val homeCity = testGame.addCity(human, testGame.getTile(-1, 0))
        val targetCity = testGame.addCity(other, testGame.getTile(1, 0))
        targetCity.getCenterTile().setExplored(human, true)
        human.diplomacyFunctions.makeCivilizationsMeet(other)
        other.getDiplomacyManager(human)!!.setFlag(DiplomacyFlags.AgreedToNotSendSpies, 30)

        val spy = human.espionageManager.addSpy()
        spy.moveTo(homeCity)
        // Core Spy.canMoveTo allows remaining in current city (used by AI EspionageAutomation),
        // while UI SpyView blocks reassigning a spy to its current city so players cannot accidentally reset to Moving
        val gameView = GameView(testGame.gameInfo, human)
        assertTrue(spy.canMoveTo(homeCity))
        assertFalse(gameView.getSpyView(spy).canMoveTo(gameView.getForeignCityView(homeCity)))
        // Human can still choose to move to a promised civ's city (confirmed by shared dialog)
        assertTrue(spy.canMoveTo(targetCity))
        assertTrue(gameView.getSpyView(spy).canMoveTo(gameView.getForeignCityView(targetCity)))
        assertTrue(spy.wouldRiskBreakingSpyPromise(targetCity))
    }

    @Test
    fun `Spy canMoveTo allows AI counter-spy to remain in current city while SpyView blocks UI no-op reassignment`() {
        val game = TestGame()
        game.makeHexagonalMap(3)
        val civ = game.addCiv()
        val city = game.addCity(civ, game.tileMap[0, 0])
        val spy = Spy("Agent 007", 1)
        spy.setTransients(civ)
        civ.espionageManager.spyList.add(spy)
        spy.moveTo(city)

        assertTrue("Core Spy.canMoveTo(currentCity) must return true for AI EspionageAutomation", spy.canMoveTo(city))

        val gameView = GameView(game.gameInfo, civ)
        val spyView = gameView.getSpyView(spy)
        val cityView = gameView.getForeignCityView(city)
        assertFalse("UI SpyView.canMoveTo(currentCity) must block no-op reassignment", spyView.canMoveTo(cityView))
    }
}
