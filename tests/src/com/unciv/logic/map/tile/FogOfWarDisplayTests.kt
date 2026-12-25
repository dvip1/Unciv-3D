package com.unciv.logic.map.tile

import com.unciv.Constants
import com.unciv.models.ruleset.unique.GameContext
import com.unciv.models.ruleset.unique.Unique
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.objectdescriptions.TileDescription
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What a player gets to see of a tile must not depend on anything out of sight */
@RunWith(GdxTestRunner::class)
class FogOfWarDisplayTests {

    @Test
    fun `viewer-safe tile presentation hides unseen pillaging, roads, defense, and research hints`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(4)
        val human = testGame.addCiv(isPlayer = true)
        val enemy = testGame.addCiv(isPlayer = false)

        val tile = testGame.getTile(0, 0)
        tile.baseTerrain = Constants.plains
        tile.setTerrainFeatures(emptyList())
        // Wine is visible from Turn 0 and requires Calendar (Plantation), so addNeedsResearchLine is active
        tile.setTileResource("Wine")
        tile.setTerrainTransients()
        tile.setExplored(human, true)

        val neighbor = tile.neighbors.first()
        neighbor.baseTerrain = Constants.plains
        neighbor.setTerrainFeatures(emptyList())
        neighbor.setTerrainTransients()
        neighbor.setExplored(human, true)

        // Ensure neither tile is in live sight
        human.viewableTiles = emptySet()
        tile.improvement = "Fort"
        tile.improvementIsPillaged = false
        human.setLastSeenImprovement(tile.position, "Fort")
        tile.roadStatus = RoadStatus.None
        neighbor.roadStatus = RoadStatus.None

        val gameView = GameView(testGame.gameInfo, human)
        val tileView = gameView.tileMapView.getTile(tile)
        val baseStats = tileView.getShownTileStats(gameView.civView)
        val baseBreakdown = tileView.getTileStatsBreakdown(gameView.civView)
        val baseDefense = tileView.getShownDefensiveBonus()
        val baseMarkup = TileDescription.toMarkup(tileView, false).map { it.text }
        assertTrue("Expected Wine research hint to be present", baseMarkup.any { "Requires [Calendar]" in it })

        // Mutate unseen state: replace Fort with pillaged Plantation (improves Wine!), add pillaged road, build road on neighbor
        tile.improvement = "Plantation"
        tile.improvementIsPillaged = true
        tile.roadStatus = RoadStatus.Road
        tile.roadIsPillaged = true
        neighbor.roadStatus = RoadStatus.Road

        assertEquals("Fort", tileView.getShownImprovement())
        assertFalse(tileView.isShownImprovementPillaged())
        assertEquals(RoadStatus.None, tileView.getShownRoadStatus())
        assertFalse(tileView.isShownRoadPillaged())
        assertEquals(baseDefense, tileView.getShownDefensiveBonus(), 0.0001f)
        assertEquals(baseStats.toString(), tileView.getShownTileStats(gameView.civView).toString())
        assertEquals(
            baseBreakdown.map { it.first to it.second.toString() },
            tileView.getTileStatsBreakdown(gameView.civView).map { it.first to it.second.toString() }
        )
        // Research hint and description must not change due to unseen Plantation construction in fog
        assertEquals(baseMarkup, TileDescription.toMarkup(tileView, false).map { it.text })

        // As in Unciv, nothing is remembered for AI players, so whoever looks at the game through their eyes sees it as it is
        enemy.viewableTiles = emptySet()
        tile.setExplored(enemy, true)
        val aiTileView = GameView(testGame.gameInfo, enemy).tileMapView.getTile(tile)
        assertEquals("Plantation", aiTileView.getShownImprovement())
        assertTrue(aiTileView.isShownImprovementPillaged())
        assertEquals(RoadStatus.Road, aiTileView.getShownRoadStatus())
    }

    @Test
    fun `visible tile adjacency yields do not leak unseen neighbor improvements in fog`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val human = testGame.addCiv(isPlayer = true)

        val visibleTile = testGame.getTile(0, 0)
        visibleTile.baseTerrain = Constants.plains
        visibleTile.setTerrainFeatures(emptyList())
        visibleTile.improvement = "Moai"
        visibleTile.setTerrainTransients()
        visibleTile.setExplored(human, true)

        val foggedNeighbor = visibleTile.neighbors.first()
        foggedNeighbor.baseTerrain = Constants.plains
        foggedNeighbor.setTerrainFeatures(emptyList())
        foggedNeighbor.setTerrainTransients()
        foggedNeighbor.setExplored(human, true)
        human.setLastSeenImprovement(foggedNeighbor.position, null)

        // Only visibleTile is in live sight; foggedNeighbor is explored but out of sight
        human.viewableTiles = setOf(visibleTile)
        human.setLastSeenImprovement(visibleTile.position, "Moai")

        val gameView = GameView(testGame.gameInfo, human)
        val visibleView = gameView.tileMapView.getTile(visibleTile)
        val statsBefore = visibleView.getShownTileStats(gameView.civView)

        // Build an unseen Moai on the fogged neighbor (which normally adds +1 Culture to adjacent Moai)
        foggedNeighbor.improvement = "Moai"
        val statsAfter = visibleView.getShownTileStats(gameView.civView)

        assertEquals(statsBefore.toString(), statsAfter.toString())

        // Conditional unique checking <in tiles adjacent to [Farm] tiles> must ignore an unseen Farm in fog when viewerSafeFor is set
        val conditionalUnique = com.unciv.models.ruleset.unique.Unique("+1 Food <in tiles adjacent to [Farm] tiles>")
        foggedNeighbor.improvement = "Farm"
        val viewerSafeContext = com.unciv.models.ruleset.unique.GameContext(
            civInfo = human,
            tile = visibleTile,
            viewerSafeFor = human
        )
        assertFalse(conditionalUnique.conditionalsApply(viewerSafeContext))
        // Authoritative context (without viewerSafeFor) still sees the live Farm
        assertTrue(conditionalUnique.conditionalsApply(com.unciv.models.ruleset.unique.GameContext(civInfo = human, tile = visibleTile)))
    }

    @Test
    fun `AI players judge and remember tiles as in Unciv`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val ai = testGame.addCiv(isPlayer = false)
        val tile = testGame.getTile(0, 0)
        tile.baseTerrain = Constants.plains
        tile.setTerrainTransients()
        tile.setExplored(ai, true)
        val gameView = GameView(testGame.gameInfo, ai)
        val tileView = gameView.tileMapView.getTile(tile)
        val before = tileView.getTileStats(gameView.civView).food

        ai.viewableTiles = emptySet()
        tile.setImprovement("Farm")
        assertEquals(before + 1f, tileView.getTileStats(gameView.civView).food, 0.001f)

        ai.setLastSeenImprovement(tile.position, "Farm")
        assertNull("This would make saves larger", ai.getLastSeenImprovement(tile.position))
    }

    @Test
    fun `automation of a player's units sees the actual yield, while the shown one stays the same`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val human = testGame.addCiv(isPlayer = true)
        val tile = testGame.getTile(0, 0)
        tile.baseTerrain = Constants.plains
        tile.setTerrainTransients()
        tile.setExplored(human, true)
        human.viewableTiles = emptySet()
        val gameView = GameView(testGame.gameInfo, human)
        val tileView = gameView.tileMapView.getTile(tile)
        val before = tileView.getShownTileStats(gameView.civView)
        assertEquals(before.toString(), tileView.getTileStats(gameView.civView).toString())

        tile.setImprovement("Farm")
        assertEquals(before.toString(), tileView.getShownTileStats(gameView.civView).toString())
        assertEquals(before.food + 1f, tileView.getTileStats(gameView.civView).food, 0.001f)
    }

    @Test
    fun `rivers and fresh water count as adjacent for what is shown, too`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val human = testGame.addCiv(isPlayer = true)
        for (tile in testGame.tileMap.values) {
            tile.baseTerrain = Constants.plains
            tile.setTerrainTransients()
            tile.setExplored(human, true)
        }
        val byRiver = testGame.getTile(0, 0)
        byRiver.setConnectedByRiver(testGame.getTile(1, 0), true)
        val dry = testGame.getTile(-2, 0)

        for (filter in listOf(Constants.river, Constants.freshWater)) for (tile in listOf(byRiver, dry)) {
            assertEquals("$filter at ${tile.position}", tile == byRiver, tile.isShownAdjacentTo(filter, human))
            assertEquals("$filter at ${tile.position}", tile.isAdjacentTo(filter, human), tile.isShownAdjacentTo(filter, human))
            val near = GameContext(human, tile = tile, viewerSafeFor = human)
            assertEquals(tile == byRiver, Unique("+1 Food <in tiles adjacent to [$filter] tiles>").conditionalsApply(near))
            assertEquals(tile != byRiver, Unique("+1 Food <in tiles not adjacent to [$filter] tiles>").conditionalsApply(near))
        }
    }
}
