package com.unciv.logic.civilization

import com.unciv.logic.map.HexCoord
import com.unciv.logic.trade.Trade
import com.unciv.logic.trade.TradeRequest
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The summary at the start of a turn, and what is left to decide in it */
@RunWith(GdxTestRunner::class)
class TurnRecapTests {

    @Before
    fun clearRecapCache() {
        TurnRecapSessionCache.clear()
    }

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
}
