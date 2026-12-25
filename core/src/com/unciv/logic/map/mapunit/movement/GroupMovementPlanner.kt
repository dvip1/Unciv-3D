package com.unciv.logic.map.mapunit.movement

import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.map.tile.Tile
import com.unciv.models.ruleset.unique.UniqueType
import yairm210.purity.annotations.LocalState
import yairm210.purity.annotations.Readonly
import java.util.PriorityQueue
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Viewer-safe, formation-aware destination & path planner for multi-unit group orders.
 *
 * Guarantees:
 * - Spreads units competing for the same 1UPT slot into nearby explored hexes around the focal target.
 * - Plans escort pairs atomically against both military and civilian reservation sets and both units' constraints.
 * - Respects air-unit landing capacity and paratrooper 1UPT reservations.
 * - Strictly viewer-safe: preview planning and pathing NEVER inspect fogged tiles' units or invisible foreign units,
 *   so hidden enemies cannot alter displayed routes, turn estimates, or destination availability.
 */
object GroupMovementPlanner {

    private const val MAX_SPREAD_RADIUS = 2
    private const val MAX_PREVIEW_SEARCH_NODES = 600

    data class PlannedUnitMove(
        val destination: Tile,
        val path: List<Tile>,
        val turnsEstimate: Int
    )

    /**
     * Viewer-safe check for whether clicking [tile] should offer movement preview for [unit].
     * Unlike live `canMoveTo`, does not inspect hidden enemy units on fogged tiles or invisible foreign units.
     */
    @Readonly
    fun isViewerSafeDestinationCandidate(unit: MapUnit, tile: Tile): Boolean {
        if (unit.cache.cannotMove) return false
        if (unit.baseUnit.isAirUnit()) {
            val maxRange = unit.getRange() * 2
            if (unit.getTile().aerialDistanceTo(tile) > maxRange) return false
            if (!unit.civ.hasExplored(tile)) return false
            return getViewerSafeFreeAirCapacity(unit, tile) > 0
        }
        if (unit.isPreparingParadrop()) {
            val dist = unit.getTile().aerialDistanceTo(tile)
            if (tile !in unit.civ.viewableTiles || tile.isImpassible()) return false
            val matchesFilter = unit.cache.paradropDestinationTileFilters.any { (filter, maxDist) ->
                dist <= maxDist && tile.matchesFilter(filter, unit.civ)
            }
            if (!matchesFilter) return false
            if (!isTerrainAndBordersPassable(unit, tile, allowUnexplored = false)) return false
            return isViewerSafeOccupancyAllowed(unit, tile, emptySet())
        }
        if (!isTerrainAndBordersPassable(unit, tile, allowUnexplored = true)) return false
        return isViewerSafeOccupancyAllowed(unit, tile, emptySet())
    }

    /**
     * Viewer-safe single-turn reachable tiles for HUD range highlighting.
     * Uses only explored terrain, visible non-invisible units, and visible enemy ZoC so
     * hidden/invisible enemies never alter displayed movement highlights.
     */
    fun getViewerSafeReachableTilesInCurrentTurn(unit: MapUnit): List<Tile> {
        val start = unit.getTile()
        if (unit.cache.cannotMove) return listOf(start)
        if (unit.baseUnit.isAirUnit()) {
            val result = ArrayList<Tile>()
            start.forEachTileInDistanceRange(IntRange(1, unit.getRange() * 2)) { result.add(it) }
            return result
        }
        if (unit.isPreparingParadrop()) {
            val maxDist = unit.cache.paradropDestinationTileFilters.maxOfOrNull { it.value } ?: return emptyList()
            val result = ArrayList<Tile>()
            start.forEachTileInDistance(maxDist) { tile ->
                if (isViewerSafeDestinationCandidate(unit, tile)) result.add(tile)
            }
            return result
        }

        val escortPartner = if (unit.isEscorting()) unit.getOtherEscortUnit() else null
        val budget = if (escortPartner != null) min(unit.currentMovement, escortPartner.currentMovement) else unit.currentMovement
        val maxMove = if (escortPartner != null) min(unit.getMaxMovement(), escortPartner.getMaxMovement()).toFloat() else unit.getMaxMovement().toFloat()
        if (budget <= 0f) return listOf(start)

        data class Node(val tile: Tile, val cost: Float)
        val open = PriorityQueue<Node>(compareBy { it.cost })
        val bestCost = HashMap<Tile, Float>()
        bestCost[start] = 0f
        open.add(Node(start, 0f))

        while (open.isNotEmpty()) {
            val cur = open.poll()
            if (cur.cost > (bestCost[cur.tile] ?: Float.POSITIVE_INFINITY)) continue
            if (cur.cost >= budget) continue

            for (neighbor in cur.tile.neighbors) {
                if (!isTerrainAndBordersPassable(unit, neighbor, allowUnexplored = true)) continue
                if (escortPartner != null && !isTerrainAndBordersPassable(escortPartner, neighbor, allowUnexplored = true)) continue

                val canStepInto = isViewerSafePassThroughAllowed(unit, neighbor) &&
                    (escortPartner == null || isViewerSafePassThroughAllowed(escortPartner, neighbor))
                if (!canStepInto) continue

                val stepPrimary = viewerSafeStepCost(unit, cur.tile, neighbor, max(1f, unit.getMaxMovement().toFloat()))
                val stepCost = if (escortPartner != null) {
                    max(stepPrimary, viewerSafeStepCost(escortPartner, cur.tile, neighbor, max(1f, escortPartner.getMaxMovement().toFloat())))
                } else stepPrimary
                val nextCost = if (cur.cost == 0f && stepCost >= maxMove) budget else cur.cost + stepCost
                if (nextCost > budget && cur.cost > 0f) continue

                val prev = bestCost[neighbor]
                if (prev == null || nextCost < prev) {
                    bestCost[neighbor] = nextCost
                    open.add(Node(neighbor, nextCost))
                }
            }
        }
        return bestCost.keys.toList()
    }
    /**
     * Plans executable destinations (and viewer-safe preview paths/turns) for each unit in [units]
     * moving toward [targetTile].
     */
    fun planMoves(
        units: List<MapUnit>,
        targetTile: Tile,
        requireMovement: Boolean = true
    ): LinkedHashMap<MapUnit, PlannedUnitMove?> {
        val plan = LinkedHashMap<MapUnit, PlannedUnitMove?>(units.size)
        if (units.isEmpty()) return plan

        // Only units that can actually move are treated as vacating their current tile
        val vacatingGroup = units.filter { u ->
            !u.cache.cannotMove && (!requireMovement || u.hasMovement())
        }.toSet()

        val reservedMilitary = HashSet<Tile>()
        val reservedCivilian = HashSet<Tile>()
        val reservedAirSlots = HashMap<Tile, Int>()

        for (unit in units) {
            if (unit in plan) continue

            val escortPartner = if (unit.isEscorting()) unit.getOtherEscortUnit() else null

            if (requireMovement && (!unit.hasMovement() || (escortPartner != null && !escortPartner.hasMovement()))) {
                plan[unit] = null
                if (escortPartner != null && escortPartner in units) plan[escortPartner] = null
                continue
            }

            if (unit.cache.cannotMove || (escortPartner != null && escortPartner.cache.cannotMove)) {
                plan[unit] = null
                if (escortPartner != null && escortPartner in units) plan[escortPartner] = null
                continue
            }

            // Air units: validate range AND remaining air capacity on targetTile
            if (unit.baseUnit.isAirUnit()) {
                val usedReserved = reservedAirSlots[targetTile] ?: 0
                val freeAirCapacity = getViewerSafeFreeAirCapacity(unit, targetTile) - usedReserved
                val withinRange = unit.getTile().aerialDistanceTo(targetTile) <= unit.getRange() * 2
                if (withinRange && freeAirCapacity > 0 && unit.civ.hasExplored(targetTile)) {
                    reservedAirSlots[targetTile] = usedReserved + 1
                    plan[unit] = PlannedUnitMove(targetTile, listOf(targetTile), 1)
                } else {
                    plan[unit] = null
                }
                continue
            }

            // Paratroopers: validate paradrop range/filter/visibility AND reserve 1UPT slot
            if (unit.isPreparingParadrop()) {
                @LocalState val slotSet = if (unit.isCivilian()) reservedCivilian else reservedMilitary
                val dist = unit.getTile().aerialDistanceTo(targetTile)
                val matchesFilter = targetTile in unit.civ.viewableTiles && !targetTile.isImpassible() &&
                    unit.cache.paradropDestinationTileFilters.any { (filter, maxDist) ->
                        dist <= maxDist && targetTile.matchesFilter(filter, unit.civ)
                    }
                val canDrop = matchesFilter &&
                    targetTile !in slotSet &&
                    isTerrainAndBordersPassable(unit, targetTile, allowUnexplored = false) &&
                    isViewerSafeOccupancyAllowed(unit, targetTile, vacatingGroup)
                if (canDrop) {
                    slotSet.add(targetTile)
                    plan[unit] = PlannedUnitMove(targetTile, listOf(targetTile), 1)
                } else {
                    plan[unit] = null
                }
                continue
            }

            // Single non-escorting unit targets only targetTile (classic behavior, viewer-safe path)
            val candidates = if (units.size == 1) {
                listOf(targetTile)
            } else {
                buildCandidateRingOrder(unit, targetTile)
            }

            var chosenMove: PlannedUnitMove? = null
            for (candidate in candidates) {
                if (!areSlotsAvailable(unit, escortPartner, candidate, reservedMilitary, reservedCivilian)) continue
                if (!isTerrainAndBordersPassable(unit, candidate, allowUnexplored = true)) continue
                if (!isViewerSafeOccupancyAllowed(unit, candidate, vacatingGroup)) continue
                if (escortPartner != null) {
                    if (!isTerrainAndBordersPassable(escortPartner, candidate, allowUnexplored = true)) continue
                    if (!isViewerSafeOccupancyAllowed(escortPartner, candidate, vacatingGroup)) continue
                }

                // For escorts, compute ONE atomic shared path traversable by both units together
                val move = computeViewerSafePath(unit, candidate, vacatingGroup, escortPartner) ?: continue
                chosenMove = move
                break
            }

            plan[unit] = chosenMove
            if (escortPartner != null && escortPartner in units) {
                plan[escortPartner] = chosenMove
            }
            if (chosenMove != null) {
                reserveSlots(unit, escortPartner, chosenMove.destination, reservedMilitary, reservedCivilian)
            }
        }

        return plan
    }

    /** Convenience helper returning only the planned destination tile per unit. */
    fun planDestinations(
        units: List<MapUnit>,
        targetTile: Tile,
        requireMovement: Boolean = true
    ): LinkedHashMap<MapUnit, Tile?> {
        val moves = planMoves(units, targetTile, requireMovement)
        val result = LinkedHashMap<MapUnit, Tile?>(moves.size)
        for ((u, move) in moves) result[u] = move?.destination
        return result
    }

    @Readonly
    private fun areSlotsAvailable(
        unit: MapUnit,
        escortPartner: MapUnit?,
        tile: Tile,
        reservedMilitary: Set<Tile>,
        reservedCivilian: Set<Tile>
    ): Boolean {
        val primaryFree = if (unit.isCivilian()) tile !in reservedCivilian else tile !in reservedMilitary
        if (!primaryFree) return false
        if (escortPartner != null) {
            val partnerFree = if (escortPartner.isCivilian()) tile !in reservedCivilian else tile !in reservedMilitary
            if (!partnerFree) return false
        }
        return true
    }

    private fun reserveSlots(
        unit: MapUnit,
        escortPartner: MapUnit?,
        tile: Tile,
        reservedMilitary: MutableSet<Tile>,
        reservedCivilian: MutableSet<Tile>
    ) {
        if (unit.isCivilian()) reservedCivilian.add(tile) else reservedMilitary.add(tile)
        if (escortPartner != null) {
            if (escortPartner.isCivilian()) reservedCivilian.add(tile) else reservedMilitary.add(tile)
        }
    }

    @Readonly
    private fun getViewerSafeFreeAirCapacity(unit: MapUnit, tile: Tile): Int {
        var freeSlots = 0
        val city = tile.getCity()
        if (tile.isCityCenter() && city != null && city.civ == unit.civ) {
            val occupiedCitySlots = tile.airUnits.count { !it.isTransported && it != unit }
            freeSlots += (city.getMaxAirUnits() - occupiedCitySlots).coerceAtLeast(0)
        }
        val carrier = tile.militaryUnit
        if (carrier != null && carrier.civ == unit.civ && carrier.canTransport(unit)) {
            freeSlots += carrier.checkCarryCapacity(unit).coerceAtLeast(0)
        }
        return freeSlots
    }

    @Readonly
    private fun buildCandidateRingOrder(unit: MapUnit, targetTile: Tile): List<Tile> {
        val currentTile = unit.getTile()
        val result = ArrayList<Tile>()
        for (distance in 0..MAX_SPREAD_RADIUS) {
            val ring = ArrayList<Tile>()
            targetTile.forEachTileAtDistance(distance) { tile ->
                if (tile == targetTile || unit.civ.hasExplored(tile)) ring.add(tile)
            }
            ring.sortWith(
                compareBy<Tile>(
                    { it.aerialDistanceTo(currentTile) },
                    { it.position.x },
                    { it.position.y }
                )
            )
            result.addAll(ring)
        }
        return result
    }

    /**
     * Viewer-safe Dijkstra pathfinder using ONLY explored/passable terrain, visible non-invisible units,
     * and visible enemy ZoC. When [escortPartner] is non-null, validates ONE shared atomic path traversable
     * by both units together at every step.
     */
    private fun computeViewerSafePath(
        unit: MapUnit,
        destination: Tile,
        vacatingGroup: Set<MapUnit>,
        escortPartner: MapUnit? = null
    ): PlannedUnitMove? {
        val start = unit.getTile()
        if (start == destination) {
            return PlannedUnitMove(destination, emptyList(), 1)
        }

        val unitMaxMove = max(1f, unit.getMaxMovement().toFloat())
        val partnerMaxMove = escortPartner?.let { max(1f, it.getMaxMovement().toFloat()) } ?: unitMaxMove
        val maxMovement = min(unitMaxMove, partnerMaxMove)
        val currentMove = (escortPartner?.let { min(unit.currentMovement, it.currentMovement) } ?: unit.currentMovement).coerceAtLeast(0f)

        data class Node(val tile: Tile, val cost: Float, val fScore: Float)
        val open = PriorityQueue<Node>(compareBy<Node> { it.fScore }.thenBy { it.cost })
        val gScore = HashMap<Tile, Float>()
        val parent = HashMap<Tile, Tile>()
        val closed = HashSet<Tile>()

        gScore[start] = 0f
        open.add(Node(start, 0f, start.aerialDistanceTo(destination).toFloat()))

        var expanded = 0
        while (open.isNotEmpty() && expanded < MAX_PREVIEW_SEARCH_NODES) {
            val current = open.poll()
            if (current.tile in closed) continue
            closed.add(current.tile)
            expanded++

            if (current.tile == destination) {
                val path = ArrayList<Tile>()
                var cursor: Tile? = destination
                while (cursor != null && cursor != start) {
                    path.add(cursor)
                    cursor = parent[cursor]
                }
                path.reverse()
                val totalCost = current.cost
                val turns = if (currentMove >= totalCost) {
                    1
                } else {
                    val afterFirstTurn = (totalCost - currentMove).coerceAtLeast(0f)
                    1 + ceil(afterFirstTurn / maxMovement).toInt().coerceAtLeast(1)
                }
                return PlannedUnitMove(destination, path, turns)
            }

            for (neighbor in current.tile.neighbors) {
                if (neighbor in closed) continue
                if (!isTerrainAndBordersPassable(unit, neighbor, allowUnexplored = true)) continue
                if (escortPartner != null && !isTerrainAndBordersPassable(escortPartner, neighbor, allowUnexplored = true)) continue

                if (neighbor == destination) {
                    if (!isViewerSafeOccupancyAllowed(unit, neighbor, vacatingGroup)) continue
                    if (escortPartner != null && !isViewerSafeOccupancyAllowed(escortPartner, neighbor, vacatingGroup)) continue
                } else {
                    if (!isViewerSafePassThroughAllowed(unit, neighbor)) continue
                    if (escortPartner != null && !isViewerSafePassThroughAllowed(escortPartner, neighbor)) continue
                }

                val primaryStep = viewerSafeStepCost(unit, current.tile, neighbor, unitMaxMove)
                val stepCost = if (escortPartner != null) {
                    max(primaryStep, viewerSafeStepCost(escortPartner, current.tile, neighbor, partnerMaxMove))
                } else primaryStep
                val tentativeG = current.cost + stepCost
                val prevBest = gScore[neighbor]
                if (prevBest == null || tentativeG < prevBest) {
                    gScore[neighbor] = tentativeG
                    parent[neighbor] = current.tile
                    val heuristic = neighbor.aerialDistanceTo(destination) * 0.5f
                    open.add(Node(neighbor, tentativeG, tentativeG + heuristic))
                }
            }
        }
        return null
    }

    @Readonly
    private fun viewerSafeStepCost(unit: MapUnit, from: Tile, to: Tile, maxMovement: Float): Float {
        if (!unit.civ.hasExplored(to)) return 1f
        // Viewer-safe road check: only use road discount when both tiles are currently visible and have unpillaged roads
        val roadDiscount = from in unit.civ.viewableTiles && to in unit.civ.viewableTiles &&
            !from.roadIsPillaged && !to.roadIsPillaged &&
            from.roadStatus != com.unciv.logic.map.tile.RoadStatus.None &&
            to.roadStatus != com.unciv.logic.map.tile.RoadStatus.None &&
            unit.baseUnit.isLandUnit
        if (roadDiscount) return 0.5f

        var cost = to.lastTerrain.movementCost.toFloat().coerceAtLeast(1f)
        if (unit.baseUnit.isLandUnit && from.isConnectedByRiver(to) && !to.isCityCenter()) {
            cost = maxMovement
        }
        // Apply ZoC ONLY from currently visible, non-invisible hostile units
        if (to in unit.civ.viewableTiles && from in unit.civ.viewableTiles && isInVisibleEnemyZoc(unit, from) && isInVisibleEnemyZoc(unit, to)) {
            cost = maxMovement
        }
        return cost.coerceAtMost(maxMovement)
    }

    @Readonly
    private fun isInVisibleEnemyZoc(unit: MapUnit, tile: Tile): Boolean {
        if (unit.cache.ignoresZoneOfControl) return false
        for (neighbor in tile.neighbors) {
            if (neighbor !in unit.civ.viewableTiles) continue
            val enemy = neighbor.militaryUnit ?: continue
            if (enemy.civ != unit.civ && unit.civ.isAtWarWith(enemy.civ) && enemy.isVisibleTo(unit.civ) && enemy.baseUnit.isLandUnit == unit.baseUnit.isLandUnit) {
                return true
            }
        }
        return false
    }

    @Readonly
    private fun isViewerSafePassThroughAllowed(unit: MapUnit, tile: Tile): Boolean {
        if (tile !in unit.civ.viewableTiles) return true
        val visibleUnits = tile.getUnits().filter { it.civ == unit.civ || it.isVisibleTo(unit.civ) }
        val hostileBlocker = visibleUnits.firstOrNull { other ->
            !other.baseUnit.isAirUnit() && other.civ != unit.civ && unit.civ.isAtWarWith(other.civ) &&
                !(other.isCivilian() && !(unit.baseUnit.isLandUnit && tile.isWater && !unit.cache.canMoveOnWater))
        }
        return hostileBlocker == null
    }

    @Readonly
    private fun isViewerSafeOccupancyAllowed(unit: MapUnit, tile: Tile, vacatingGroup: Set<MapUnit>): Boolean {
        if (tile !in unit.civ.viewableTiles) return true
        val visibleUnits = tile.getUnits().filter { it.civ == unit.civ || it.isVisibleTo(unit.civ) }
        val blocker = visibleUnits.firstOrNull { other ->
            other != unit && other !in vacatingGroup && isSlotBlockedBy(unit, other)
        }
        return blocker == null
    }

    @Readonly
    private fun isSlotBlockedBy(unit: MapUnit, other: MapUnit): Boolean {
        if (other.baseUnit.isAirUnit()) return false
        if (other.civ != unit.civ) {
            val isLandCapture = !(unit.baseUnit.isLandUnit && other.getTile().isWater && !unit.cache.canMoveOnWater)
                && other.isCivilian() && unit.civ.isAtWarWith(other.civ)
            return !isLandCapture
        }
        return other.isCivilian() == unit.isCivilian()
    }

    @Readonly
    private fun isTerrainAndBordersPassable(unit: MapUnit, tile: Tile, allowUnexplored: Boolean = true): Boolean {
        if (!unit.civ.hasExplored(tile)) {
            return allowUnexplored && unit.movement.isUnknownTileWeShouldAssumeToBePassable(tile)
        }
        if (tile.isImpassible()) {
            val canPassImpassable = unit.cache.canPassThroughImpassableTiles
                || (unit.cache.canEnterIceTiles && tile.terrainFeatureObjects.any { it.isIce })
                || (unit.civ.passThroughImpassableUnlocked && unit.civ.passableImpassables.contains(tile.lastTerrain.name))
            if (!canPassImpassable) return false
        }
        if (tile.isLand && unit.baseUnit.isWaterUnit && !tile.isCityCenter()) return false
        if (tile.isWater && unit.baseUnit.isLandUnit && !unit.cache.canMoveOnWater) {
            if (!unit.civ.tech.unitsCanEmbark || unit.cache.cannotEmbark) return false
            if (tile.isOcean && !unit.civ.tech.embarkedUnitsCanEnterOcean) return false
        }
        if (tile.isOcean && !unit.civ.tech.allUnitsCanEnterOcean && unit.cache.cannotEnterOceanTiles) {
            var hasUnitOceanUnique = false
            unit.civ.forEachMatchingUnique(UniqueType.UnitsMayEnterOcean) { unique ->
                if (!hasUnitOceanUnique && unit.matchesFilter(unique.params[0])) hasUnitOceanUnique = true
            }
            if (!hasUnitOceanUnique) return false
        }
        val city = tile.getCity()
        if (tile.isCityCenter() && city != null && city.civ != unit.civ) return false
        val owner = tile.getOwner()
        if (owner != null && owner != unit.civ) {
            if (unit.cache.canEnterCityStates && owner.isCityState) return true
            if (!unit.cache.canEnterForeignTerrain && !tile.canCivPassThrough(unit.civ)) return false
        }
        return true
    }
}
