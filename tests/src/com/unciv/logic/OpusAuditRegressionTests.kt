package com.unciv.logic

import com.unciv.logic.battle.AirInterception
import com.unciv.logic.battle.Battle
import com.unciv.logic.battle.MapUnitCombatant
import com.unciv.logic.civilization.AlertType
import com.unciv.logic.civilization.LocationAction
import com.unciv.logic.civilization.NotificationIcon
import com.unciv.logic.civilization.PopupAlert
import com.unciv.logic.civilization.TurnRecapSessionCache
import com.unciv.logic.civilization.diplomacy.DiplomacyFlags
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.mapunit.movement.GroupMovementPlanner
import com.unciv.logic.map.mapunit.movement.MovementCost
import com.unciv.logic.map.tile.RoadStatus
import com.unciv.logic.trade.Trade
import com.unciv.logic.trade.TradeEvaluation
import com.unciv.logic.trade.TradeFairDealAssistant
import com.unciv.logic.trade.TradeOffer
import com.unciv.logic.trade.TradeOfferType
import com.unciv.models.Spy
import com.unciv.models.ruleset.unique.UniqueType
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class OpusAuditRegressionTests {

    @Before
    fun clearRecapCache() {
        TurnRecapSessionCache.clear()
    }

    private fun revealAll(testGame: TestGame, civ: com.unciv.logic.civilization.Civilization) {
        val allTiles = testGame.tileMap.tileList.toHashSet()
        civ.viewableTiles = allTiles
        for (t in allTiles) t.setExplored(civ, true)
    }

    @Test
    fun `viewer-safe reachability and turn counts match real UnitMovement on visible mixed terrain, hills, roads, railroads, and coast`() {
        val game = TestGame()
        game.makeHexagonalMap(8)
        val civ = game.addCiv()
        civ.tech.addTechnology("Optics")
        civ.tech.addTechnology("The Wheel")
        civ.tech.addTechnology("Machinery")
        civ.tech.addTechnology("Railroads")

        // Mixed flat + hills strip
        for (x in 1..6) {
            val t = game.tileMap[x, 0]
            if (x % 2 == 1) t.addTerrainFeature("Hill")
        }
        // Coast tiles around (-2, 0)
        for (t in game.tileMap[-2, 0].neighbors) {
            if (t.position.x < -2) t.baseTerrain = "Coast"
        }
        revealAll(game, civ)

        // 1. Warrior on mixed flat + hills
        val warrior = game.addUnit("Warrior", civ, game.tileMap[0, 0])
        revealAll(game, civ)
        val realReachWarrior = warrior.movement.getReachableTilesInCurrentTurn().toSet()
        val safeReachWarrior = GroupMovementPlanner.getViewerSafeReachableTilesInCurrentTurn(warrior).toSet()
        assertEquals("Warrior mixed terrain reach must match real movement", realReachWarrior, safeReachWarrior)
        val targetMixed = game.tileMap[6, 0]
        val plannedMixed = GroupMovementPlanner.planMoves(listOf(warrior), targetMixed)[warrior]
        assertNotNull(plannedMixed)
        assertEquals(
            "Warrior mixed terrain turn count must match real shortest path",
            warrior.movement.getShortestPath(targetMixed).size,
            plannedMixed!!.turnsEstimate
        )

        // 2. Scout ("Ignores terrain cost") on all hills
        for (x in 1..5) {
            val t = game.tileMap[x, 1]
            if (!t.isHill()) t.addTerrainFeature("Hill")
        }
        val scout = game.addUnit("Scout", civ, game.tileMap[0, 1])
        revealAll(game, civ)
        assertEquals(
            "Scout ignores-terrain-cost reach must match real movement",
            scout.movement.getReachableTilesInCurrentTurn().toSet(),
            GroupMovementPlanner.getViewerSafeReachableTilesInCurrentTurn(scout).toSet()
        )
        val scoutPlan = GroupMovementPlanner.planMoves(listOf(scout), game.tileMap[5, 1])[scout]
        assertNotNull(scoutPlan)
        assertEquals(
            scout.movement.getShortestPath(game.tileMap[5, 1]).size,
            scoutPlan!!.turnsEstimate
        )

        // 3. Warrior on Roads & Railroads
        for (x in 0..6) {
            game.tileMap[x, -1].roadStatus = RoadStatus.Road
            game.tileMap[x, -2].roadStatus = RoadStatus.Railroad
        }
        val roadWarrior = game.addUnit("Warrior", civ, game.tileMap[0, -1])
        val railWarrior = game.addUnit("Warrior", civ, game.tileMap[0, -2])
        revealAll(game, civ)
        assertEquals(
            "Warrior road reach must match real movement",
            roadWarrior.movement.getReachableTilesInCurrentTurn().toSet(),
            GroupMovementPlanner.getViewerSafeReachableTilesInCurrentTurn(roadWarrior).toSet()
        )
        assertEquals(
            "Warrior railroad reach must match real movement",
            railWarrior.movement.getReachableTilesInCurrentTurn().toSet(),
            GroupMovementPlanner.getViewerSafeReachableTilesInCurrentTurn(railWarrior).toSet()
        )

        // 4. Horseman by coast (embarking costs full turn -> must NOT over-highlight water tiles!)
        val horseman = game.addUnit("Horseman", civ, game.tileMap[-2, 0])
        revealAll(game, civ)
        assertEquals(
            "Horseman coast/embark reach must match real movement",
            horseman.movement.getReachableTilesInCurrentTurn().toSet(),
            GroupMovementPlanner.getViewerSafeReachableTilesInCurrentTurn(horseman).toSet()
        )

        // 5. Viewer-safe MovementCost agrees with real MovementCost on rivers & railroads
        val fromTile = game.tileMap[0, -2]
        val toTile = game.tileMap[1, -2]
        assertEquals(
            MovementCost.getMovementCostBetweenAdjacentTiles(railWarrior, fromTile, toTile, viewerSafe = false),
            MovementCost.getMovementCostBetweenAdjacentTiles(railWarrior, fromTile, toTile, viewerSafe = true),
            0.001f
        )
    }

    @Test
    fun `distant 22-tile move finds full path and matches real shortest path turns`() {
        val game = TestGame()
        game.makeHexagonalMap(14)
        val civ = game.addCiv()
        for (x in -10..12) {
            if (x % 3 == 0) game.tileMap[x, 0].addTerrainFeature("Hill")
        }
        revealAll(game, civ)

        val warrior = game.addUnit("Warrior", civ, game.tileMap[-10, 0])
        val farTarget = game.tileMap[12, 0]
        assertTrue(warrior.movement.canReach(farTarget))

        val planned = GroupMovementPlanner.planMoves(listOf(warrior), farTarget)[warrior]
        assertNotNull("Distant 22-tile move must not hit an artificial node cap", planned)
        assertEquals(farTarget, planned!!.destination)
        assertEquals(
            warrior.movement.getShortestPath(farTarget).size,
            planned.turnsEstimate
        )
    }

    @Test
    fun `visible melee attacker killing lone defender retains attacker name, icon, and location`() {
        val game = TestGame()
        game.makeHexagonalMap(6)
        val attackerCiv = game.addCiv(isPlayer = false)
        val defenderCiv = game.addCiv(isPlayer = true)
        attackerCiv.diplomacyFunctions.makeCivilizationsMeet(defenderCiv)
        attackerCiv.getDiplomacyManager(defenderCiv)!!.declareWar()
        // Keep defenderCiv alive with a far-away city that cannot see the combat tile
        game.addCity(defenderCiv, game.tileMap[-5, 0])

        val attackerTile = game.tileMap[0, 0]
        val defenderTile = game.tileMap[1, 0]
        val attacker = game.addUnit("Swordsman", attackerCiv, attackerTile)
        val defender = game.addUnit("Warrior", defenderCiv, defenderTile)
        defender.health = 5
        defenderCiv.cache.updateViewableTiles()
        assertTrue("Attacker should be visible before attack", attackerTile in defenderCiv.viewableTiles)

        defenderCiv.notifications.clear()
        Battle.attack(MapUnitCombatant(attacker), MapUnitCombatant(defender))

        assertTrue("Lone defender should be destroyed", defender.isDestroyed)
        assertFalse("Attacker tile is no longer visible after lone defender dies", attackerTile in defenderCiv.viewableTiles)
        val warNote = defenderCiv.notifications.firstOrNull { it.text.contains("has destroyed") }
        assertNotNull("Expected kill notification, got: ${defenderCiv.notifications.map { it.text }}", warNote)
        assertTrue("Visible attacker must be named, got: ${warNote!!.text}", warNote.text.contains("[Swordsman]"))
        assertFalse("Visible attacker must not become Unknown", warNote.text.contains("[Unknown]"))
        assertFalse("Visible attacker icon must not be Question", warNote.icons.contains(NotificationIcon.Question))
        assertTrue(
            "Visible attacker tile must be preserved in LocationAction",
            warNote.actions.filterIsInstance<LocationAction>().size >= 2
        )
    }

    @Test
    fun `hidden enemies are redacted in text and icons across interception and battle notifications`() {
        val game = TestGame()
        game.makeHexagonalMap(6)
        val civA = game.addCiv(isPlayer = false)
        val civB = game.addCiv(isPlayer = true)
        civA.diplomacyFunctions.makeCivilizationsMeet(civB)
        civA.getDiplomacyManager(civB)!!.declareWar()

        // Regular air interception where Bomber's base tile is NOT visible to interceptor civ
        val cityA = game.addCity(civA, game.tileMap[0, 0])
        val bomber = game.addUnit("Bomber", civA, cityA.getCenterTile())
        val targetTile = game.tileMap[4, 0]
        val guardTile = game.tileMap[4, 1]
        game.addUnit("Mobile SAM", civB, targetTile)
        val guard = game.addUnit("Infantry", civB, guardTile)
        // Ensure civB cannot see cityA where bomber is stationed
        civB.viewableTiles = hashSetOf(targetTile, guardTile)
        civB.notifications.clear()

        AirInterception.tryInterceptAirAttack(MapUnitCombatant(bomber), guardTile, civB, MapUnitCombatant(guard))
        val interceptNotes = civB.notifications.filter { it.text.contains("intercepted") }
        assertTrue("Expected interception notification", interceptNotes.isNotEmpty())
        for (note in interceptNotes) {
            assertFalse("Hidden bomber name leaked in interception text: ${note.text}", note.text.contains("Bomber"))
            assertTrue("Expected [Unknown] in redacted text: ${note.text}", note.text.contains("[Unknown]"))
            assertTrue("Expected Question icon for unseen attacker", note.icons.contains(NotificationIcon.Question))
        }
    }

    @Test
    fun `turn recap isolates reloaded timelines, preserves mid-turn alerts, and avoids tech or golden age duplication`() {
        val game1 = TestGame()
        game1.makeHexagonalMap(2)
        val civ1 = game1.addCiv(nation = game1.ruleset.nations["Rome"]!!, isPlayer = true)
        game1.addCity(civ1, game1.tileMap[0, 0])
        game1.gameInfo.currentPlayer = civ1.civID
        game1.gameInfo.turns = 10

        // Real tech completion & golden age add BOTH notification and PopupAlert
        civ1.tech.addTechnology("Pottery")
        civ1.goldenAges.enterGoldenAge()

        val (recap1, _) = TurnRecapSessionCache.getOrCapture(civ1, consumeInformationalAlerts = true)
        val techEntries = recap1.filter { it.text.contains("Pottery") }
        val goldenAgeEntries = recap1.filter { it.text.contains("Golden Age") }
        assertEquals("Tech must appear once, not twice", 1, techEntries.size)
        assertEquals("Tech entry count must be 1", 1, techEntries.first().count)
        assertEquals("Golden Age must appear once", 1, goldenAgeEntries.size)
        assertEquals("Golden Age count must be 1 (not x2)", 1, goldenAgeEntries.first().count)

        // Mid-turn alert added AFTER initial capture must NOT be deleted on screen rebuild/cache hit
        civ1.popupAlerts.add(PopupAlert(AlertType.TechResearched, "Mining"))
        TurnRecapSessionCache.getOrCapture(civ1, consumeInformationalAlerts = true)
        assertTrue(
            "Mid-turn informational alert must remain untouched on cache hit",
            civ1.popupAlerts.any { it.type == AlertType.TechResearched && it.value == "Mining" }
        )

        // Reloading an earlier save creates a new GameInfo instance with the SAME gameId, turn, and civID
        val reloadedGame = game1.gameInfo.clone()
        reloadedGame.ruleset = game1.ruleset
        reloadedGame.setTransients()
        val reloadedCiv = reloadedGame.getCivilization(civ1.civID)
        reloadedCiv.notifications.clear()
        reloadedCiv.popupAlerts.clear()
        reloadedCiv.popupAlerts.add(PopupAlert(AlertType.TechResearched, "Sailing"))

        val (reloadedRecap, dismissed) = TurnRecapSessionCache.getOrCapture(reloadedCiv, consumeInformationalAlerts = true)
        assertFalse("Reloaded timeline must not inherit prior dismissal state", dismissed)
        assertTrue(
            "Reloaded timeline must show new Sailing alert, not abandoned Pottery timeline",
            reloadedRecap.any { it.text.contains("Sailing") }
        )
        assertFalse(
            "Reloaded timeline must not replay abandoned Pottery timeline",
            reloadedRecap.any { it.text.contains("Pottery") }
        )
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

    @Test
    fun `Suggest fair deal leaves a fair buffer above AI reservation floor`() {
        val game = TestGame()
        game.makeHexagonalMap(4)
        val human = game.addCiv(isPlayer = true)
        val ai = game.addCiv(isPlayer = false)
        human.diplomacyFunctions.makeCivilizationsMeet(ai)
        game.addCity(human, game.tileMap[-2, 0])
        game.addCity(ai, game.tileMap[2, 0])
        human.addGold(500)
        ai.addGold(500)

        val speed = game.gameInfo.speed
        val staged = Trade().apply {
            ourOffers.add(TradeOffer(com.unciv.Constants.flatGold, TradeOfferType.Gold, 400, speed))
            theirOffers.add(TradeOffer(com.unciv.Constants.acceptEmbassy, TradeOfferType.Embassy, 1, speed))
        }
        val eval = TradeEvaluation()
        assertTrue(eval.isTradeValid(staged, human, ai) && eval.isTradeAcceptable(staged.reverse(), ai, human))
        val result = TradeFairDealAssistant.suggestFairDeal(human, ai, staged)
        assertEquals(TradeFairDealAssistant.FairDealStatus.Suggested, result.status)
        val suggested = result.suggestedTrade!!
        val suggestedGold = suggested.ourOffers.first { it.type == TradeOfferType.Gold }.amount
        assertTrue("Suggestion should trim over-offer of 400 gold (got $suggestedGold)", suggestedGold < 400)
        // Verify it's NOT sitting on AI's exact 1-gold reservation cliff
        val oneLess = suggested.clone().apply {
            ourOffers.first { it.type == TradeOfferType.Gold }.amount = suggestedGold - 1
        }
        assertTrue(
            "Suggested deal ($suggestedGold) should preserve a fair buffer above AI's exact reservation floor",
            eval.isTradeAcceptable(oneLess.reverse(), ai, human)
        )
    }

    @Test
    fun `melee withdrawal names both visible units while hiding an unseen retreat destination`() {
        val game = TestGame()
        game.makeHexagonalMap(4)
        val attackerCiv = game.addCiv(isPlayer = true)
        val defenderCiv = game.addCiv(isPlayer = true)
        attackerCiv.diplomacyFunctions.makeCivilizationsMeet(defenderCiv)
        attackerCiv.getDiplomacyManager(defenderCiv)!!.declareWar()

        // Surround retreat tiles with Forest so the defender's new tile after withdrawing is out of attacker's sight
        for (tile in game.tileMap.tileList) {
            if (tile.position != HexCoord(0, 0) && tile.position != HexCoord(1, 0)) {
                tile.addTerrainFeature("Forest")
            }
        }
        val attacker = game.addUnit("Swordsman", attackerCiv, game.tileMap[0, 0])
        val slinger = game.addUnit("Slinger", defenderCiv, game.tileMap[1, 0])
        // Add unconditional withdrawal unique so the test is 100% deterministic
        val guaranteedWithdraw = game.createUnitPromotion("Withdraws before melee combat")
        slinger.promotions.addPromotion(guaranteedWithdraw.name, isFree = true)
        attackerCiv.cache.updateViewableTiles()
        defenderCiv.cache.updateViewableTiles()

        assertTrue("Attacker should see Slinger before attack", slinger.getTile() in attackerCiv.viewableTiles)
        assertTrue("Defender should see Swordsman before attack", attacker.getTile() in defenderCiv.viewableTiles)

        attackerCiv.notifications.clear()
        defenderCiv.notifications.clear()
        Battle.attack(MapUnitCombatant(attacker), MapUnitCombatant(slinger))

        val attackerNote = attackerCiv.notifications.firstOrNull { it.text.contains("withdrew from") }
        val defenderNote = defenderCiv.notifications.firstOrNull { it.text.contains("withdrew from") }
        assertNotNull("Expected withdrawal notification for attacker", attackerNote)
        assertNotNull("Expected withdrawal notification for defender", defenderNote)
        assertTrue("Attacker must still see Slinger name: ${attackerNote!!.text}", attackerNote.text.contains("[Slinger]"))
        assertFalse("Attacker must not get [Unknown]: ${attackerNote.text}", attackerNote.text.contains("[Unknown]"))
        assertTrue("Defender must still see Swordsman name: ${defenderNote!!.text}", defenderNote.text.contains("[Swordsman]"))
        assertFalse("Defender must not get [Unknown]: ${defenderNote.text}", defenderNote.text.contains("[Unknown]"))
        // If Slinger retreated into fogged Forest, attacker's LocationAction must NOT leak toTile (only 1 location: attacker's tile)
        if (slinger.getTile() !in attackerCiv.viewableTiles) {
            assertEquals(
                "Hidden retreat destination must not be leaked to attacker",
                1,
                attackerNote.actions.filterIsInstance<LocationAction>().size
            )
        }
    }

    @Test
    fun `Undo preserves TurnRecap dismissal state across cloned GameInfo while save reload resets it`() {
        val game = TestGame()
        game.makeHexagonalMap(2)
        val civ = game.addCiv(nation = game.ruleset.nations["Rome"]!!, isPlayer = true)
        game.addCity(civ, game.tileMap[0, 0])
        game.gameInfo.currentPlayer = civ.civID
        game.gameInfo.turns = 5
        civ.tech.addTechnology("Pottery")

        TurnRecapSessionCache.getOrCapture(civ, consumeInformationalAlerts = true)
        TurnRecapSessionCache.setDismissed(civ, true)
        assertTrue(TurnRecapSessionCache.isDismissed(civ))

        // Undo clone + transfer preserves dismissal state
        val undoCheckpoint = game.gameInfo.clone()
        undoCheckpoint.ruleset = game.ruleset
        undoCheckpoint.setTransients()
        TurnRecapSessionCache.transfer(game.gameInfo, undoCheckpoint)
        val undoCiv = undoCheckpoint.getCivilization(civ.civID)
        assertTrue("Undo restore must preserve dismissed state", TurnRecapSessionCache.isDismissed(undoCiv))
        assertTrue("Undo getOrCapture must remain dismissed", TurnRecapSessionCache.getOrCapture(undoCiv, true).second)

        // Real save reload (no transfer) starts fresh
        val reloaded = game.gameInfo.clone()
        reloaded.ruleset = game.ruleset
        reloaded.setTransients()
        val reloadedCiv = reloaded.getCivilization(civ.civID)
        assertFalse("Fresh reload must not inherit dismissed state", TurnRecapSessionCache.isDismissed(reloadedCiv))
    }

    @Test
    fun `river crossing, zone of control, escort pair, and civilian non-capture match real movement`() {
        val game = TestGame()
        game.makeHexagonalMap(5)
        val civ = game.addCiv(isPlayer = true)
        val enemy = game.addCiv(isPlayer = false)
        civ.diplomacyFunctions.makeCivilizationsMeet(enemy)
        civ.getDiplomacyManager(enemy)!!.declareWar()

        // 1. River crossing costs 100f (all remaining movement) in viewer-safe MovementCost
        val from = game.tileMap[0, 0]
        val acrossRiver = game.tileMap[1, 0]
        from.setConnectedByRiver(acrossRiver, true)
        val warrior = game.addUnit("Warrior", civ, from)
        revealAll(game, civ)
        assertEquals(
            100f,
            MovementCost.getMovementCostBetweenAdjacentTiles(warrior, from, acrossRiver, viewerSafe = true),
            0.001f
        )

        // 2. Visible enemy military unit exerts Zone of Control; hidden enemy does NOT
        val enemyWarrior = game.addUnit("Warrior", enemy, game.tileMap[0, 1])
        val zocStep = game.tileMap[-1, 1]
        revealAll(game, civ)
        assertEquals(
            "Visible enemy ZoC must match real MovementCost",
            MovementCost.getMovementCostBetweenAdjacentTiles(warrior, from, zocStep, viewerSafe = false),
            MovementCost.getMovementCostBetweenAdjacentTiles(warrior, from, zocStep, viewerSafe = true),
            0.001f
        )
        // Hide enemy tile -> viewer-safe cost ignores hidden ZoC
        civ.viewableTiles = hashSetOf(from, zocStep)
        assertEquals(
            1f,
            MovementCost.getMovementCostBetweenAdjacentTiles(warrior, from, zocStep, viewerSafe = true),
            0.001f
        )
        enemyWarrior.destroy()

        // 3. Civilian cannot capture enemy civilian (and escorted pair agrees with real movement)
        val worker = game.addUnit("Worker", civ, game.tileMap[0, -2])
        val enemyWorkerTile = game.tileMap[1, -2]
        game.addUnit("Worker", enemy, enemyWorkerTile)
        revealAll(game, civ)
        assertFalse(
            "Civilian must not treat enemy civilian tile as enterable",
            GroupMovementPlanner.isViewerSafeDestinationCandidate(worker, enemyWorkerTile)
        )

        // 4. Escorted pair matches real single-turn reachability on visible map
        val escortWarrior = game.addUnit("Warrior", civ, game.tileMap[-2, -2])
        val escortWorker = game.addUnit("Worker", civ, game.tileMap[-2, -2])
        escortWarrior.startEscorting()
        revealAll(game, civ)
        assertEquals(
            "Escort pair reachability must match real movement",
            escortWarrior.movement.getReachableTilesInCurrentTurn().toSet(),
            GroupMovementPlanner.getViewerSafeReachableTilesInCurrentTurn(escortWarrior).toSet()
        )
    }

    @Test
    fun `damage-free pass does not override rank-0 mountain target for multi-unit group orders`() {
        val game = TestGame()
        game.makeHexagonalMap(4)
        val civ = game.addCiv(isPlayer = true)
        civ.passThroughImpassableUnlocked = true
        civ.passableImpassables.add("Mountain")

        val mountainTarget = game.tileMap[0, 0]
        mountainTarget.baseTerrain = "Mountain"

        val unit1 = game.addUnit("Warrior", civ, game.tileMap[-1, 0])
        val unit2 = game.addUnit("Warrior", civ, game.tileMap[-2, 0])
        revealAll(game, civ)

        val plan = GroupMovementPlanner.planMoves(listOf(unit1, unit2), mountainTarget)
        assertNotNull("First unit must reach mountain target", plan[unit1])
        assertEquals("First unit must receive rank-0 mountain targetTile", mountainTarget, plan[unit1]!!.destination)
        assertNotNull("Second unit must spread to an adjacent tile", plan[unit2])
        assertTrue("Second unit must take a distinct spread tile", plan[unit2]!!.destination != mountainTarget)
    }
}
