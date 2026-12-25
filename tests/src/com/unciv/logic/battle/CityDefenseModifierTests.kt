package com.unciv.logic.battle

import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Modifiers for defending cities show up in the battle preview */
@RunWith(GdxTestRunner::class)
class CityDefenseModifierTests {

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
}
