package com.unciv.logic

import com.unciv.logic.civilization.Civilization
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Changing a copy of a game must not change the original */
@RunWith(GdxTestRunner::class)
class GameInfoCloneIsolationTests {

    @Test
    fun `GameInfo clone isolates gameParameters, Players and Civilization neutralRoads`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(2)
        val civ = testGame.addCiv()
        civ.neutralRoads.add(testGame.getTile(0, 0).position)

        val clone = testGame.gameInfo.clone()
        clone.gameParameters.maxTurns = 7
        clone.gameParameters.players.first().chosenCiv = "MutatedCiv"
        clone.getCivilization(civ.civName).neutralRoads.clear()

        assertNotEquals(7, testGame.gameInfo.gameParameters.maxTurns)
        assertNotSame(testGame.gameInfo.gameParameters, clone.gameParameters)
        assertNotSame(testGame.gameInfo.gameParameters.players.first(), clone.gameParameters.players.first())
        assertTrue(testGame.gameInfo.gameParameters.players.first().chosenCiv != "MutatedCiv")
        assertEquals(1, civ.neutralRoads.size)
    }
}
