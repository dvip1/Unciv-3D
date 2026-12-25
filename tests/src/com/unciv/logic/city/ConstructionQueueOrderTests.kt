package com.unciv.logic.city

import com.unciv.logic.civilization.Civilization
import com.unciv.logic.map.HexCoord
import com.unciv.models.ruleset.Building
import com.unciv.models.ruleset.PerpetualConstruction
import com.unciv.models.stats.Stat
import com.unciv.models.stats.Stats
import com.unciv.testing.BaseTestRunner
import com.unciv.testing.TestGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Buildings can be queued behind those they need, and never get in front of them */
@RunWith(BaseTestRunner::class)
class ConstructionQueueOrderTests {
    private val testGame = TestGame()
    private lateinit var civ: Civilization
    private lateinit var city: City
    private lateinit var constructions: CityConstructions
    private val library get() = building("Library")
    private val university get() = building("University")
    private val school get() = building("Public School")

    private fun building(name: String) = testGame.ruleset.buildings[name]!!
    private val queue get() = constructions.constructionQueue.toList()
    private fun add(vararg buildings: Building) = buildings.forEach { constructions.addToQueue(it) }

    /** Unlike [CityConstructions.removeAll], this doesn't let the automation choose something then */
    private fun clearQueue() {
        while (constructions.currentConstructionName() !in listOf("", PerpetualConstruction.Idle.name)) constructions.removeFromQueue(0, false)
    }

    @Before
    fun setUp() {
        testGame.makeHexagonalMap(5)
        civ = testGame.addCiv()
        for (tech in testGame.ruleset.technologies.keys) civ.tech.addTechnology(tech, false)
        city = testGame.addCity(civ, testGame.getTile(HexCoord.Zero))
        constructions = city.cityConstructions
        clearQueue()
    }

    @Test
    fun `a building can only be queued behind the one it needs`() {
        assertFalse(constructions.canAddToQueue(university))
        add(library, university)
        assertEquals(listOf("Library", "University"), queue)
    }

    @Test
    fun `finds everything that has to be built before`() {
        assertEquals(listOf("Library", "University"), constructions.getBuildingsToQueueBefore(school)!!.map { it.name })
        add(library)
        assertEquals(listOf("University"), constructions.getBuildingsToQueueBefore(school)!!.map { it.name })
        assertEquals(emptyList<Building>(), constructions.getBuildingsToQueueBefore(university))
    }

    @Test
    fun `queueing others is no help if something else is missing`() {
        civ.tech.techsResearched.remove(school.requiredTech!!)
        assertNull(constructions.getBuildingsToQueueBefore(school))
        constructions.addBuilding(library)
        assertNull("already there", constructions.getBuildingsToQueueBefore(library))
    }

    @Test
    fun `queue survives validation and the building is built in its turn`() {
        add(library, university)
        constructions.endTurn(Stats()) // Validates the queue
        assertEquals(listOf("Library", "University"), queue)
        constructions.addProductionPoints(library.getProductionCost(civ, city))
        constructions.constructIfEnough()
        assertTrue(constructions.isBuilt("Library"))
        assertEquals("University", constructions.currentConstructionName())
        constructions.addProductionPoints(university.getProductionCost(civ, city))
        constructions.constructIfEnough()
        assertTrue(constructions.isBuilt("University"))
    }

    @Test
    fun `can't be bought before the one it needs is there`() {
        civ.addGold(10_000)
        add(library, university)
        val cost = university.getStatBuyCost(city, Stat.Gold)!!
        assertFalse(constructions.isConstructionPurchaseAllowed(university, Stat.Gold, cost))
        constructions.addBuilding(library)
        assertTrue(constructions.isConstructionPurchaseAllowed(university, Stat.Gold, cost))
    }

    @Test
    fun `moving keeps the order that is needed`() {
        add(library, university, building("Monument"))
        assertFalse(constructions.moveEntry(1, 0))
        assertFalse(constructions.moveEntry(0, 2))
        assertEquals("no change", 1, constructions.raisePriority(1))
        assertEquals("no change", 0, constructions.lowerPriority(0))
        constructions.moveEntryToTop(1)
        constructions.moveEntryToEnd(0)
        assertEquals(listOf("Library", "University", "Monument"), queue)
        assertTrue(constructions.moveEntry(2, 0))
        assertEquals(listOf("Monument", "Library", "University"), queue)
        assertEquals(1, constructions.lowerPriority(0))
        assertEquals(listOf("Library", "Monument", "University"), queue)
    }

    @Test
    fun `perpetual constructions stay last`() {
        add(library, building("Monument"))
        constructions.addToQueue(PerpetualConstruction.Science)
        assertFalse(constructions.moveEntry(2, 0))
        assertFalse(constructions.moveEntry(0, 2))
        assertTrue(constructions.moveEntry(0, 1))
        assertEquals(listOf("Monument", "Library", PerpetualConstruction.Science.name), queue)
        assertFalse(constructions.moveEntry(0, 7))
    }

    @Test
    fun `removing a building also removes what needs it`() {
        add(library, building("Monument"), university, school)
        constructions.removeFromQueue(0, false)
        assertEquals(listOf("Monument"), queue)
        clearQueue()
        add(library, university)
        constructions.removeFromQueue(0, false)
        assertEquals(listOf(PerpetualConstruction.Idle.name), queue)
    }

    @Test
    fun `buildings that need each other in a mod are no endless search`() {
        val first = testGame.createBuilding()
        val second = testGame.createBuilding()
        val third = testGame.createBuilding()
        first.requiredBuilding = second.name
        second.requiredBuilding = third.name
        third.requiredBuilding = first.name
        for (building in listOf(first, second, third)) assertNull(constructions.getBuildingsToQueueBefore(building))
        // Needed by one that isn't part of the circle
        val outside = testGame.createBuilding()
        outside.requiredBuilding = first.name
        assertNull(constructions.getBuildingsToQueueBefore(outside))
    }
}
