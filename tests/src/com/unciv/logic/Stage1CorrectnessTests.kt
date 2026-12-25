package com.unciv.logic

import com.unciv.Constants
import com.unciv.logic.automation.civilization.TradeAutomation
import com.unciv.logic.civilization.diplomacy.DiplomacyFlags
import com.unciv.logic.map.tile.RoadStatus
import com.unciv.logic.simulation.Simulation
import com.unciv.logic.trade.Trade
import com.unciv.logic.trade.TradeOffer
import com.unciv.logic.trade.TradeOfferType
import com.unciv.logic.trade.TradeRequest
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.objectdescriptions.TileDescription
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.ExperimentalTime

@RunWith(GdxTestRunner::class)
class Stage1CorrectnessTests {

    @Test
    fun `viewer-safe tile presentation hides unseen pillaging, roads, defense, research hints and AI fog mutations`() {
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
        val baseStats = tileView.getTileStats(gameView.civView)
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
        assertEquals(baseStats.toString(), tileView.getTileStats(gameView.civView).toString())
        assertEquals(
            baseBreakdown.map { it.first to it.second.toString() },
            tileView.getTileStatsBreakdown(gameView.civView).map { it.first to it.second.toString() }
        )
        // Research hint and description must not change due to unseen Plantation construction in fog
        assertEquals(baseMarkup, TileDescription.toMarkup(tileView, false).map { it.text })

        // Spectator-selected AI viewer remembers Farm even if replaced by pillaged Fort in fog
        enemy.viewableTiles = emptySet()
        tile.setExplored(enemy, true)
        tile.improvement = "Farm"
        tile.improvementIsPillaged = false
        enemy.setLastSeenImprovement(tile.position, "Farm")
        val aiView = GameView(testGame.gameInfo, enemy)
        val aiTileView = aiView.tileMapView.getTile(tile)
        assertEquals("Farm", aiTileView.getShownImprovement())

        tile.improvement = "Fort"
        tile.improvementIsPillaged = true
        assertEquals("Farm", aiTileView.getShownImprovement())
        assertFalse(aiTileView.isShownImprovementPillaged())
        assertEquals(RoadStatus.None, aiTileView.getShownRoadStatus())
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
        val statsBefore = visibleView.getTileStats(gameView.civView)

        // Build an unseen Moai on the fogged neighbor (which normally adds +1 Culture to adjacent Moai)
        foggedNeighbor.improvement = "Moai"
        val statsAfter = visibleView.getTileStats(gameView.civView)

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
    fun `city defense modifiers are reported by BattleDamage and shown in preview`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val defenderCiv = testGame.addCiv(
            "[+25]% Strength for cities <when defending>",
            isPlayer = false
        )
        val attackerCiv = testGame.addCiv(isPlayer = true)
        attackerCiv.diplomacyFunctions.makeCivilizationsMeet(defenderCiv)
        attackerCiv.getDiplomacyManager(defenderCiv)!!.declareWar()
        val city = testGame.addCity(defenderCiv, testGame.getTile(0, 0))
        val attacker = testGame.addUnit("Warrior", attackerCiv, testGame.getTile(1, 0))
        val modifiers = com.unciv.logic.battle.BattleDamage.getDefenceModifiers(
            com.unciv.logic.battle.MapUnitCombatant(attacker),
            com.unciv.logic.battle.CityCombatant(city),
            attacker.currentTile
        )
        assertTrue("Expected city StrengthForCities modifier to be present", modifiers.values.any { it == 25 })
    }

    @Test
    fun `GameInfo clone isolates gameParameters, Players and Civilization neutralRoads`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(2)
        val civ = testGame.addCiv()
        civ.neutralRoads.add(testGame.getTile(0, 0).position)

        val clone = testGame.gameInfo.clone()
        clone.gameParameters.enhancedAi = true
        clone.gameParameters.players.first().chosenCiv = "MutatedCiv"
        clone.getCivilization(civ.civName).neutralRoads.clear()

        assertFalse(testGame.gameInfo.gameParameters.enhancedAi)
        assertNotSame(testGame.gameInfo.gameParameters, clone.gameParameters)
        assertNotSame(testGame.gameInfo.gameParameters.players.first(), clone.gameParameters.players.first())
        assertTrue(testGame.gameInfo.gameParameters.players.first().chosenCiv != "MutatedCiv")
        assertEquals(1, civ.neutralRoads.size)
    }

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
    fun `TradeAutomation counteroffer returns a valid trimmed deal without leftover removed gold offers`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val ai = testGame.addCiv(isPlayer = false)
        val human = testGame.addCiv(isPlayer = true)
        testGame.addCity(ai, testGame.getTile(0, 0))
        testGame.addCity(human, testGame.getTile(2, 0))
        ai.diplomacyFunctions.makeCivilizationsMeet(human)
        ai.addGold(500)
        human.addGold(300)
        human.tech.addTechnology("Civil Service")
        ai.tech.addTechnology("Civil Service")

        // Human asks for AI's Open Borders while offering nothing -> AI counteroffers trimmed gold
        val trade = Trade().apply {
            ourOffers.add(TradeOffer(Constants.openBorders, TradeOfferType.Agreement, 1, testGame.gameInfo.speed))
        }
        val counter = TradeAutomation.getCounteroffer(ai, TradeRequest(human.civID, trade))
        assertNotNull("Expected AI to produce a counteroffer", counter)
        val reversed = counter!!.trade.reverse()
        assertTrue(reversed.ourOffers.all { it.amount > 0 })
        assertTrue(reversed.theirOffers.all { it.amount > 0 })
        // Gold ask must be trimmed well below human's full 300 gold stockpile
        val goldAsked = reversed.theirOffers.firstOrNull { it.type == TradeOfferType.Gold }?.amount ?: 0
        assertTrue("Expected trimmed gold ask < 300, got $goldAsked", goldAsked in 1 until 300)
    }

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
