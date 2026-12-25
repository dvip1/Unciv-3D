package com.unciv.logic

import com.unciv.logic.battle.AirInterception
import com.unciv.logic.battle.Battle
import com.unciv.logic.battle.MapUnitCombatant
import com.unciv.logic.civilization.AlertType
import com.unciv.logic.civilization.LocationAction
import com.unciv.logic.civilization.NotificationCategory
import com.unciv.logic.civilization.NotificationIcon
import com.unciv.logic.civilization.PopupAlert
import com.unciv.logic.civilization.TurnDecisionId
import com.unciv.logic.civilization.TurnDecisionSummary
import com.unciv.logic.civilization.TurnRecapBuilder
import com.unciv.logic.civilization.TurnRecapSessionCache
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.MapVisualization
import com.unciv.logic.map.mapunit.movement.GroupMovementPlanner
import com.unciv.logic.trade.Trade
import com.unciv.logic.trade.TradeRequest
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class Stage3TurnAndGroupTests {

    @Test
    fun turnDecisionSummaryMatchesPolicyEligibilityAndMandatoryBlockers() {
        val game = TestGame()
        game.makeHexagonalMap(3)
        val civ = game.addCiv(isPlayer = true)
        val otherCiv = game.addCiv()
        val city = game.addCity(civ, game.getTile(HexCoord.Zero))
        while (city.cityConstructions.constructionQueue.isNotEmpty())
            city.cityConstructions.removeFromQueue(0, false)
        val warrior = game.addUnit("Warrior", civ, game.getTile(HexCoord(1, 0)))
        warrior.due = true

        // First-city founding sets shouldOpenPolicyPicker = true even when civ cannot adopt any policy yet
        civ.policies.shouldOpenPolicyPicker = true
        assertFalse(civ.policies.canAdoptPolicy())

        val deferrableOnly = TurnDecisionSummary.from(civ)
        assertFalse(deferrableOnly.hasMandatoryBlocker)
        assertFalse("PickPolicy must not trigger when civ cannot adopt a policy", TurnDecisionId.PickPolicy in deferrableOnly.decisions)
        assertTrue(TurnDecisionId.PickConstruction in deferrableOnly.deferrable)
        assertTrue(TurnDecisionId.PickTech in deferrableOnly.deferrable)
        assertTrue(TurnDecisionId.NextUnit in deferrableOnly.deferrable)

        // Adding trade request and free GP produces mandatory blockers in priority order
        civ.tradeRequests.add(TradeRequest(otherCiv.civName, Trade()))
        civ.greatPeople.freeGreatPeople = 1
        val withBlockers = TurnDecisionSummary.from(civ)
        assertTrue(withBlockers.hasMandatoryBlocker)
        assertEquals(listOf(TurnDecisionId.ReviewTrade, TurnDecisionId.PickGreatPerson), withBlockers.mandatory)
        assertEquals(TurnDecisionId.ReviewTrade, withBlockers.firstMandatoryBlocker)
    }

    @Test
    fun turnRecapConsumesInformationalAlertsPreservesActionableAndCachesSnapshot() {
        TurnRecapSessionCache.clear()
        val game = TestGame()
        game.makeHexagonalMap(5)
        val civ = game.addCiv(isPlayer = true)
        val otherCiv = game.addCiv()
        val visibleTile = game.getTile(HexCoord.Zero)
        val unseenTile = game.getTile(HexCoord(4, 0))
        game.addUnit("Warrior", civ, visibleTile)
        civ.cache.updateViewableTiles()

        assertTrue(visibleTile in civ.viewableTiles)
        assertFalse(unseenTile in civ.viewableTiles)

        // Add informational alerts (should be consumed into recap) and actionable/story alerts (must stay)
        civ.popupAlerts.add(PopupAlert(AlertType.TechResearched, "Pottery"))
        civ.popupAlerts.add(PopupAlert(AlertType.GoldenAge, ""))
        civ.popupAlerts.add(PopupAlert(AlertType.WarDeclaration, otherCiv.civName))

        // Notification pointing only to an unseen enemy tile must not expose safeLocation
        civ.addNotification(
            "Hidden enemy event",
            LocationAction(unseenTile.position),
            NotificationCategory.War,
            NotificationIcon.War
        )
        // Notification with unseen tile first, visible tile second must return only the visible tile
        civ.addNotification(
            "Border skirmish",
            LocationAction(unseenTile.position, visibleTile.position),
            NotificationCategory.War,
            NotificationIcon.War
        )
        // Duplicate notifications should collapse with count = 2
        civ.addNotification("Repeated message", LocationAction(visibleTile.position), NotificationCategory.Production)
        civ.addNotification("Repeated message", LocationAction(visibleTile.position), NotificationCategory.Production)

        // Add 20 extra notifications to verify bounding
        repeat(20) { i ->
            civ.addNotification("Extra event $i", NotificationCategory.General)
        }

        val (recap, initiallyDismissed) = TurnRecapSessionCache.getOrCapture(civ, consumeInformationalAlerts = true)
        assertFalse(initiallyDismissed)
        assertEquals(TurnRecapBuilder.MAX_RECAP_ENTRIES, recap.size)
        // Informational alerts consumed; WarDeclaration preserved!
        assertEquals(listOf(AlertType.WarDeclaration), civ.popupAlerts.map { it.type })

        val hiddenEntry = recap.first { it.text == "Hidden enemy event" }
        assertNull("Unseen location must never be exposed in turn recap", hiddenEntry.safeLocation)

        val skirmishEntry = recap.first { it.text == "Border skirmish" }
        assertEquals(visibleTile.position, skirmishEntry.safeLocation)

        val repeatedEntry = recap.first { it.text == "Repeated message" }
        assertEquals(2, repeatedEntry.count)
        assertEquals(NotificationCategory.War, recap.first().category)

        // Dismissal and snapshot survive mid-turn notifications and screen re-creation
        TurnRecapSessionCache.setDismissed(civ, true)
        civ.addNotification("Mid-turn player action", NotificationCategory.General)
        val (recapAfterResize, dismissedAfterResize) = TurnRecapSessionCache.getOrCapture(civ, consumeInformationalAlerts = true)
        assertTrue(dismissedAfterResize)
        assertEquals(recap, recapAfterResize)
        assertTrue(recapAfterResize.none { it.text == "Mid-turn player action" })
    }

    @Test
    fun combatInterceptionAndAttackArrowsNeverLeakFoggedOrInvisibleEnemies() {
        val game = TestGame()
        game.makeHexagonalMap(6)
        val defenderCiv = game.addCiv(isPlayer = true)
        val attackerCiv = game.addCiv()
        defenderCiv.diplomacyFunctions.makeCivilizationsMeet(attackerCiv)
        defenderCiv.getDiplomacyManager(attackerCiv)!!.declareWar()

        val defenderTile = game.getTile(HexCoord.Zero)
        val foggedAttackerTile = game.getTile(HexCoord(3, 0))
        val defender = game.addUnit("Mechanized Infantry", defenderCiv, defenderTile)
        val attacker = game.addUnit("Artillery", attackerCiv, foggedAttackerTile)
        defenderCiv.cache.updateViewableTiles()
        attackerCiv.cache.updateViewableTiles()

        assertFalse("Attacker tile should be outside defender vision", foggedAttackerTile in defenderCiv.viewableTiles)

        Battle.attack(MapUnitCombatant(attacker), MapUnitCombatant(defender))

        val warNotif = defenderCiv.notifications.lastOrNull { it.category == NotificationCategory.War }
        assertNotNull(warNotif)
        assertEquals("Only defender tile should be attached when attacker is in fog", 1, warNotif!!.actions.size)
        val locations = warNotif.actions.mapNotNull { it.viewerSafeLocation(defenderCiv) }
        assertFalse("Fogged attacker tile must not appear in defender notification", foggedAttackerTile.position in locations)
        assertTrue("Defender tile should remain accessible", defenderTile.position in locations)
        assertTrue("Fogged attacker icon must be redacted", NotificationIcon.Question in warNotif.icons)
        assertFalse("Fogged attacker unit name must not leak in text", "Artillery" in warNotif.text)

        // Regular air interception from fog must not reveal hidden interceptor coordinates or icon
        val baseTile = game.getTile(HexCoord(-3, 0))
        val airTargetTile = game.getTile(HexCoord(1, 0))
        val hiddenFighterTile = game.getTile(HexCoord(4, 0))
        game.addCity(defenderCiv, baseTile)
        game.addCity(attackerCiv, hiddenFighterTile)
        val bomber = game.addUnit("Bomber", defenderCiv, baseTile)
        val fighter = game.addUnit("Fighter", attackerCiv, hiddenFighterTile)
        fighter.action = "Intercept"
        defenderCiv.cache.updateViewableTiles()
        attackerCiv.cache.updateViewableTiles()
        assertFalse(hiddenFighterTile in defenderCiv.viewableTiles)

        defenderCiv.notifications.clear()
        AirInterception.tryInterceptAirAttack(MapUnitCombatant(bomber), airTargetTile, attackerCiv, null)
        val interceptNotif = defenderCiv.notifications.lastOrNull { it.category == NotificationCategory.War }
        assertNotNull("Expected interception notification", interceptNotif)
        val interceptLocs = interceptNotif!!.actions.mapNotNull { it.viewerSafeLocation(defenderCiv) }
        assertFalse("Hidden interceptor tile must never leak", hiddenFighterTile.position in interceptLocs)
        assertFalse("Hidden interceptor unit icon must not leak", "Fighter" in interceptNotif.icons)
        assertTrue("Hidden interceptor icon should be Question", NotificationIcon.Question in interceptNotif.icons)
    }

    @Test
    fun groupMovementPlannerHandlesEscortsExhaustionCapacityAndFogPathInvariance() {
        val game = TestGame()
        game.makeHexagonalMap(6)
        val civ = game.addCiv(isPlayer = true)
        val enemyCiv = game.addCiv()
        civ.diplomacyFunctions.makeCivilizationsMeet(enemyCiv)
        civ.getDiplomacyManager(enemyCiv)!!.declareWar()

        // 1. Atomic escort planning: independent worker takes target civilian slot;
        //    escorting warrior + paired worker MUST atomically move to an adjacent tile without colliding!
        val loneWorker = game.addUnit("Worker", civ, game.getTile(HexCoord(-2, 0)))
        val escortTile = game.getTile(HexCoord(-2, 1))
        val escortWarrior = game.addUnit("Warrior", civ, escortTile)
        val escortWorker = game.addUnit("Worker", civ, escortTile)
        escortWarrior.startEscorting()
        assertTrue(escortWarrior.isEscorting())
        assertTrue(escortWorker.isEscorting())

        val target = game.getTile(HexCoord(0, 0))
        civ.cache.updateViewableTiles()

        val escortPlan = GroupMovementPlanner.planMoves(listOf(loneWorker, escortWarrior, escortWorker), target, requireMovement = true)
        assertEquals(target, escortPlan[loneWorker]?.destination)
        assertNotNull(escortPlan[escortWarrior])
        assertEquals(
            "Escort pair must share the same destination tile",
            escortPlan[escortWarrior]?.destination,
            escortPlan[escortWorker]?.destination
        )
        assertNotEquals(
            "Escort pair must not collide with independent worker's civilian slot on target",
            target,
            escortPlan[escortWarrior]?.destination
        )

        // 2. Exhausted first unit must NOT steal focal target from a ready second unit
        val w1 = game.addUnit("Warrior", civ, game.getTile(HexCoord(-1, 0)))
        val w2 = game.addUnit("Warrior", civ, game.getTile(HexCoord(-1, 1)))
        w1.currentMovement = 0f
        civ.cache.updateViewableTiles()

        val execPlan = GroupMovementPlanner.planMoves(listOf(w1, w2), target, requireMovement = true)
        assertNull("Exhausted unit must be stranded", execPlan[w1])
        assertEquals("Ready unit must receive focal target instead of being displaced by exhausted unit", target, execPlan[w2]?.destination)

        // 3. Intermediate fog & invisible-unit invariance: placing an enemy in fog along the path
        //    must produce bit-for-bit identical destinations, paths, and turn estimates!
        val midFogTile = game.getTile(HexCoord(3, 0))
        val farFogTile = game.getTile(HexCoord(4, 0))
        farFogTile.forEachTileInDistance(2) { it.setExplored(civ, true) }
        civ.cache.updateViewableTiles()
        assertFalse(midFogTile in civ.viewableTiles)
        assertFalse(farFogTile in civ.viewableTiles)

        w1.currentMovement = 2f
        val planBefore = GroupMovementPlanner.planMoves(listOf(w1, w2), farFogTile, requireMovement = true)
        game.addUnit("Warrior", enemyCiv, midFogTile)
        game.addUnit("Warrior", enemyCiv, farFogTile)
        val planAfter = GroupMovementPlanner.planMoves(listOf(w1, w2), farFogTile, requireMovement = true)

        assertEquals(
            "Hidden enemies on intermediate or destination fog tiles must not change destinations",
            planBefore.values.map { it?.destination?.position },
            planAfter.values.map { it?.destination?.position }
        )
        assertEquals(
            "Hidden enemies in fog must not change preview paths",
            planBefore.values.map { it?.path?.map { t -> t.position } },
            planAfter.values.map { it?.path?.map { t -> t.position } }
        )
        assertEquals(
            "Hidden enemies in fog must not change turn estimates",
            planBefore.values.map { it?.turnsEstimate },
            planAfter.values.map { it?.turnsEstimate }
        )

        // 4. Multi-turn exploration across unexplored intermediate tiles must still produce a path
        val unexploredFarTile = game.getTile(HexCoord(-5, 0))
        assertFalse(civ.hasExplored(unexploredFarTile))
        val explorePlan = GroupMovementPlanner.planMoves(listOf(w1), unexploredFarTile, requireMovement = true)
        assertNotNull("Unit should be able to preview movement across unexplored hexes", explorePlan[w1])
        assertTrue(explorePlan[w1]!!.path.isNotEmpty())
    }
}
