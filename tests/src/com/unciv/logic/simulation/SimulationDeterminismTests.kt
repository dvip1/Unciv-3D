package com.unciv.logic.simulation

import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import kotlin.time.ExperimentalTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The same game played twice by the AI ends the same */
@RunWith(GdxTestRunner::class)
class SimulationDeterminismTests {

    @OptIn(ExperimentalTime::class)
    @Test
    fun `isolated snapshot benchmark is strictly deterministic across full normalized game state`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(5)
        val civA = testGame.addCiv(nation = testGame.ruleset.nations["Rome"]!!, isPlayer = false)
        val civB = testGame.addCiv(nation = testGame.ruleset.nations["Greece"]!!, isPlayer = false)
        testGame.addCity(civA, testGame.getTile(-2, 0))
        testGame.addCity(civB, testGame.getTile(2, 0))
        testGame.addUnit("Warrior", civA, testGame.getTile(-1, 0))
        testGame.addUnit("Warrior", civB, testGame.getTile(1, 0))
        testGame.gameInfo.currentPlayer = civA.civName
        testGame.gameInfo.setTransients()

        val startTurn = testGame.gameInfo.turns
        val runA = Simulation.runIsolatedBenchmark(testGame.gameInfo, turnsToRun = 5)
        val runB = Simulation.runIsolatedBenchmark(testGame.gameInfo, turnsToRun = 5)

        assertEquals(startTurn + 5, runA.turnsPlayed)
        assertEquals(runA.civSummaries, runB.civSummaries)
        assertEquals(runA.normalizedStateJson, runB.normalizedStateJson)
    }
}
