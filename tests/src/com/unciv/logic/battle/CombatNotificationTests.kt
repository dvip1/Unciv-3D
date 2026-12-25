package com.unciv.logic.battle

import com.unciv.logic.civilization.LocationAction
import com.unciv.logic.civilization.NotificationCategory
import com.unciv.logic.civilization.NotificationIcon
import com.unciv.logic.map.HexCoord
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Messages about a battle name what was visible, and nothing else */
@RunWith(GdxTestRunner::class)
class CombatNotificationTests {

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
    fun `air sweep doesn't name an interceptor it destroyed out of sight`() {
        for (visible in listOf(true, false)) {
            val game = TestGame()
            game.makeHexagonalMap(8)
            val us = game.addCiv(isPlayer = true)
            val enemy = game.addCiv()
            us.diplomacyFunctions.makeCivilizationsMeet(enemy)
            us.getDiplomacyManager(enemy)!!.declareWar()
            val ourBase = game.addCity(us, game.tileMap[-4, 0])
            val enemyBase = game.addCity(enemy, game.tileMap[4, 0])
            val sweeper = game.addUnit("Jet Fighter", us, ourBase.getCenterTile())
            val interceptor = game.addUnit("Fighter", enemy, enemyBase.getCenterTile())
            interceptor.health = 1
            us.viewableTiles = hashSetOf(ourBase.getCenterTile()).apply { if (visible) add(enemyBase.getCenterTile()) }
            us.notifications.clear()

            AirInterception.airSweep(MapUnitCombatant(sweeper), game.tileMap[1, 0])

            assertTrue("The interceptor should be gone", interceptor.isDestroyed)
            val message = us.notifications.single { "destroyed" in it.text }
            assertEquals(message.text, visible, "[Fighter]" in message.text)
            assertEquals(message.text, !visible, "[Unknown]" in message.text)
        }
    }
}
