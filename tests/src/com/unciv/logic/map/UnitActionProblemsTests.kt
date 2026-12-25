package com.unciv.logic.map

import com.unciv.logic.civilization.Civilization
import com.unciv.logic.civilization.diplomacy.DiplomacyFlags
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.map.mapunit.actions.UnitActionProblems
import com.unciv.logic.map.mapunit.actions.UnitActions
import com.unciv.models.UnitAction
import com.unciv.models.UnitActionType
import com.unciv.testing.BaseTestRunner
import com.unciv.testing.TestGame
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What the player is told about actions that aren't possible right now */
@RunWith(BaseTestRunner::class)
class UnitActionProblemsTests {
    private val testGame = TestGame()
    private lateinit var civ: Civilization
    private lateinit var enemy: Civilization

    @Before
    fun initTest() {
        testGame.makeHexagonalMap(8)
        civ = testGame.addCiv(isPlayer = true)
        enemy = testGame.addCiv()
        testGame.gameInfo.currentPlayerCiv = civ
    }

    private fun MapUnit.getAction(type: UnitActionType): UnitAction = UnitActions.getUnitActions(this, type).first()
    private fun MapUnit.getReason(type: UnitActionType): String? {
        val action = getAction(type)
        assertNull("$type should be disabled", action.action)
        return action.getBlockedReason()
    }

    @Test
    fun `every disabled action of common units has a reason`() {
        val city = testGame.addCity(civ, testGame.getTile(0, 0))
        val unitNames = listOf("Settler", "Worker", "Warrior", "Catapult", "Great Scientist", "Great Engineer",
            "Great Merchant", "Great Artist", "Great Prophet", "Missionary", "Paratrooper")
        for (tile in listOf(testGame.getTile(1, 0), testGame.getTile(5, 0), city.getCenterTile()))
            for (movement in listOf(0f, 1f)) for (name in unitNames) {
                val unit = testGame.addUnit(name, civ, tile)
                unit.currentMovement = movement
                unit.health = 50
                for (action in UnitActions.getUnitActions(unit)) {
                    if (action.action != null) assertNull("$name: ${action.type}", action.getBlockedReason())
                    else assertNotNull("$name with $movement movement at ${tile.position}: ${action.type}", action.getBlockedReason())
                }
                unit.destroy()
            }
    }

    @Test
    fun `founding a city names the city that is too close`() {
        val city = testGame.addCity(civ, testGame.getTile(0, 0))
        val settler = testGame.addUnit("Settler", civ, testGame.getTile(2, 0))
        val reason = settler.getReason(UnitActionType.FoundCity)
        assertEquals("Too close to [${city.name}]: there must be at least [3] tiles between cities", reason)
    }

    @Test
    fun `founding a city does not reveal unknown cities`() {
        val hiddenCity = testGame.addCity(enemy, testGame.getTile(0, 0))
        val tile = testGame.getTile(3, 0)
        civ.viewableTiles = emptySet()
        civ.lastSeenImprovement.clear()
        assertFalse(tile.canBeSettled(civ))
        val reason = UnitActionProblems.getSettlingProblem(tile, civ)!!
        assertFalse(reason, hiddenCity.name in reason)
        assertFalse(reason, "Too close" in reason)

        civ.viewableTiles = setOf(hiddenCity.getCenterTile())
        assertTrue(hiddenCity.name in UnitActionProblems.getSettlingProblem(tile, civ)!!)
    }

    @Test
    fun `settling problem matches whether a tile can be settled`() {
        testGame.addCity(civ, testGame.getTile(0, 0))
        testGame.addCity(enemy, testGame.getTile(6, 0))
        testGame.setTileTerrain(testGame.getTile(-5, 0).position, "Ocean")
        for (tile in testGame.tileMap.values)
            assertEquals(tile.position.toString(), tile.canBeSettled(civ), UnitActionProblems.getSettlingProblem(tile, civ) == null)
    }

    @Test
    fun `upgrade tells the missing gold`() {
        val city = testGame.addCity(civ, testGame.getTile(0, 0))
        val archer = testGame.addUnit("Archer", civ, city.getCenterTile())
        val upgradeTo = archer.upgrade.getUpgradesOfKind(false).first()
        for (tech in upgradeTo.upgradedUnit.requiredTechs()) civ.tech.addTechnology(tech)
        civ.addGold(35 - civ.gold)
        val cost = archer.upgrade.getUpgradesOfKind(false).first().goldCostOfUpgrade
        assertEquals("Needs [$cost] [Gold], you have [35]", archer.getReason(UnitActionType.Upgrade))

        civ.addGold(cost)
        assertNotNull(archer.getAction(UnitActionType.Upgrade).action)
        archer.currentMovement = 0f
        assertEquals(UnitActionProblems.noMovement, archer.getReason(UnitActionType.Upgrade))
    }

    @Test
    fun `research includes missing prerequisites and replaces the plan`() {
        testGame.addCity(civ, testGame.getTile(0, 0))
        val view = GameView(testGame.gameInfo, civ).civView
        civ.tech.techsToResearch = arrayListOf("Pottery")
        assertTrue(view.canResearch("Bronze Working"))
        assertTrue(view.tryResearch("Bronze Working"))
        assertEquals(listOf("Mining", "Bronze Working"), civ.tech.techsToResearch)
        assertTrue(view.isPlannedToBeResearched("Bronze Working"))
        assertFalse(view.isPlannedToBeResearched("Pottery"))

        civ.tech.addTechnology("Mining")
        civ.tech.addTechnology("Bronze Working")
        assertFalse(view.canResearch("Bronze Working"))
        assertFalse(view.tryResearch("Bronze Working"))
        assertFalse(view.tryResearch("No such tech"))
    }

    @Test
    fun `turns to a tech include its prerequisites`() {
        testGame.addCity(civ, testGame.getTile(0, 0), initialPopulation = 5)
        civ.updateStatsForNextTurn()
        val view = GameView(testGame.gameInfo, civ).civView
        val turns = view.turnsToTechWithPrerequisites("Bronze Working").toInt()
        assertTrue(turns > civ.tech.turnsToTech("Bronze Working").toInt())
        view.tryResearch("Bronze Working")
        assertEquals(turns, view.turnsToTechWithPrerequisites("Bronze Working").toInt())
    }

    @Test
    fun `only the current player can start research`() {
        testGame.gameInfo.currentPlayerCiv = enemy
        civ.tech.techsToResearch = arrayListOf("Pottery")
        assertFalse(GameView(testGame.gameInfo, civ).civView.tryResearch("Mining"))
        assertEquals(listOf("Pottery"), civ.tech.techsToResearch)
    }

    @Test
    fun `policies tell what is missing`() {
        testGame.addCity(civ, testGame.getTile(0, 0))
        val policies = testGame.ruleset.policies
        val needed = civ.policies.getCultureNeededForNextPolicy()
        assertEquals("Needs [$needed] [Culture], you have [0]", civ.policies.getAdoptionProblem(policies["Tradition"]!!))
        assertEquals("Adopt [Tradition] first", civ.policies.getAdoptionProblem(policies["Aristocracy"]!!))
        assertTrue(civ.policies.getAdoptionProblem(policies["Rationalism"]!!)!!.startsWith("Unlocked at the ["))
        civ.policies.freePolicies = 1
        assertNull(civ.policies.getAdoptionProblem(policies["Tradition"]!!))
    }

    @Test
    fun `city states tell why protection is not possible`() {
        val cityState = testGame.addCiv(cityStateType = "Cultured")
        testGame.addCity(cityState, testGame.getTile(-6, 0))
        testGame.addCity(enemy, testGame.getTile(6, 0)) // Would count as defeated
        cityState.diplomacyFunctions.makeCivilizationsMeet(enemy)
        val functions = cityState.cityStateFunctions
        val diplomacy = cityState.getDiplomacyManager(enemy)!!
        diplomacy.setInfluence(-20f)
        assertEquals("Needs [0] [Influence], you have [-20]", functions.getPledgeProtectionProblem(enemy))
        diplomacy.setInfluence(10f)
        assertNull(functions.getPledgeProtectionProblem(enemy))
        assertTrue(functions.otherCivCanPledgeProtection(enemy))
        functions.addProtectorCiv(enemy)
        val turns = diplomacy.getFlag(DiplomacyFlags.RecentlyPledgedProtection)
        assertEquals("You can revoke your protection in [$turns] turns", functions.getWithdrawProtectionProblem(enemy))
    }
}
