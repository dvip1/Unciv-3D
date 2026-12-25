package com.unciv.logic.map.mapunit

import com.unciv.logic.civilization.Civilization
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.mapunit.movement.GroupMovementPlanner
import com.unciv.logic.map.mapunit.movement.MovementCost
import com.unciv.logic.map.tile.RoadStatus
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

/** Orders for several units at once follow the same rules as moving them one by one */
@RunWith(GdxTestRunner::class)
class GroupMovementPlannerTests {

    private fun revealAll(testGame: TestGame, civ: Civilization) {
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
