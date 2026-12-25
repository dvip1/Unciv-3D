package com.unciv.logic.map.tile

import com.unciv.Constants
import com.unciv.logic.city.City
import com.unciv.logic.civilization.Civilization
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Asking what an improvement would yield must not change the game */
@RunWith(GdxTestRunner::class)
class ImprovementPreviewTests {
    private val testGame = TestGame()
    private lateinit var civ: Civilization
    private lateinit var city: City
    private lateinit var tile: Tile
    private val tileView get() = GameView(testGame.gameInfo, civ).tileMapView.getTile(tile)

    private fun preview(name: String) {
        val improvement = testGame.ruleset.tileImprovements[name]!!
        tileView.getStatDiffForAlternative(setImprovement = improvement)
        tile.stats.getStatDiffForImprovement(improvement, civ, city)
    }

    @Before
    fun setUp() {
        testGame.makeHexagonalMap(4)
        civ = testGame.addCiv(isPlayer = true)
        testGame.gameInfo.currentPlayer = civ.civID
        testGame.gameInfo.currentPlayerCiv = civ
        city = testGame.addCity(civ, testGame.getTile(0, 0))
        tile = testGame.getTile(1, 0)
        tile.baseTerrain = Constants.plains
        tile.setTerrainTransients()
        civ.cache.updateViewableTiles()
    }

    @Test
    fun `a building that waits for its improvement stays in the queue`() {
        val building = testGame.createBuilding("Creates a [Farm] improvement on a specific tile").apply { cost = 60 }
        tile.improvementFunctions.markForCreatesOneImprovement("Farm")
        city.cityConstructions.addToQueue(building)
        val queue = city.cityConstructions.constructionQueue.toList()
        assertTrue(building.name in queue)

        preview("Farm")

        assertEquals(queue, city.cityConstructions.constructionQueue)
        assertTrue(tile.isMarkedForCreatesOneImprovement("Farm"))
    }

    @Test
    fun `citizens are not assigned anew when looking at a repair`() {
        tile.setImprovement("Farm")
        tile.improvementIsPillaged = true
        testGame.gameInfo.currentPlayerCiv = testGame.addCiv(isPlayer = true) // Otherwise it would happen right away
        city.shouldReassignPopulation = false
        preview(Constants.repair)
        assertFalse(city.shouldReassignPopulation)
        assertTrue(tile.improvementIsPillaged)
    }

    @Test
    fun `the preview still tells the difference`() {
        val farm = testGame.ruleset.tileImprovements["Farm"]!!
        assertEquals(1f, tileView.getStatDiffForAlternative(setImprovement = farm).food, 0.001f)
        assertEquals(1f, tile.stats.getStatDiffForImprovement(farm, civ, city).food, 0.001f)
    }
}
