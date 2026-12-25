package com.unciv.logic.city

import com.unciv.Constants
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Queueing and turn counts as the city screen uses them */
@RunWith(GdxTestRunner::class)
class CityQueueViewTests {

    @Test
    fun `turnsToConstruction without overflow avoids double-counting overflow on later queue entries`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val civ = testGame.addCiv(isPlayer = true)
        testGame.gameInfo.currentPlayer = civ.civName
        testGame.gameInfo.currentPlayerCiv = civ
        civ.tech.addTechnology("Agriculture")
        val city = testGame.addCity(civ, testGame.getTile(0, 0))
        city.cityStats.update()
        val constructions = city.cityConstructions
        constructions.productionOverflow = 30

        val turnsWithOverflow = constructions.turnsToConstruction("Monument", useStoredProduction = false, includeOverflow = true)
        val turnsWithoutOverflow = constructions.turnsToConstruction("Monument", useStoredProduction = false, includeOverflow = false)

        assertTrue(
            "Expected turnsWithoutOverflow ($turnsWithoutOverflow) > turnsWithOverflow ($turnsWithOverflow) when overflow=30",
            turnsWithoutOverflow > turnsWithOverflow
        )
    }

    @Test
    fun `CityView tryAddToQueueWithTile atomically queues prerequisites and rolls back on invalid tile`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val civ = testGame.addCiv(isPlayer = true)
        testGame.gameInfo.currentPlayer = civ.civName
        testGame.gameInfo.currentPlayerCiv = civ
        civ.tech.addTechnology("Agriculture")
        val city = testGame.addCity(civ, testGame.getTile(0, 0))
        val targetTile = testGame.getTile(1, 0)
        targetTile.baseTerrain = Constants.plains
        targetTile.setTerrainFeatures(emptyList())
        targetTile.setTerrainTransients()

        // Create a synthetic tile-creating building that requires Monument
        val testBuilding = testGame.createBuilding("Creates a [Farm] improvement on a specific tile").apply {
            requiredBuilding = "Monument"
            cost = 60
        }
        val gameView = GameView(testGame.gameInfo, civ)
        val cityView = gameView.civView.cities().first()
        val tileView = gameView.tileMapView.getTile(targetTile)

        // Invalid tile (mountain) must reject and leave queue unchanged
        val mountainTile = testGame.getTile(-1, 0)
        mountainTile.baseTerrain = Constants.mountain
        mountainTile.setTerrainFeatures(emptyList())
        mountainTile.setTerrainTransients()
        assertFalse(cityView.tryAddToQueueWithTile(testBuilding, gameView.tileMapView.getTile(mountainTile)))
        assertFalse("Monument" in city.cityConstructions.constructionQueue)

        // Valid plains tile queues Monument + testBuilding atomically and marks the tile
        assertTrue(cityView.tryAddToQueueWithTile(testBuilding, tileView))
        assertEquals(listOf("Monument", testBuilding.name), city.cityConstructions.constructionQueue.takeLast(2))
        assertTrue(targetTile.isMarkedForCreatesOneImprovement("Farm"))
    }
}
