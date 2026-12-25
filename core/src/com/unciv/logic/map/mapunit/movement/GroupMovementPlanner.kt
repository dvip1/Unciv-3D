package com.unciv.logic.map.mapunit.movement

import com.unciv.Constants
import com.unciv.logic.civilization.diplomacy.RelationshipLevel
import com.unciv.logic.map.HexMath
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.map.tile.Tile
import com.unciv.models.ruleset.unique.UniqueType
import yairm210.purity.annotations.LocalState
import yairm210.purity.annotations.Readonly
import java.util.BitSet
import kotlin.math.min

/**
 * Viewer-safe, formation-aware destination & path planner for multi-unit group orders.
 *
 * Guarantees:
 * - Uses the single authoritative [MovementCost] ruleset (with `viewerSafe = true`) and exact
 *   last-movement-point + turn-by-turn semantics matching [UnitMovement], so visible maps agree 100%.
 * - Spreads units competing for the same 1UPT slot into nearby explored hexes around the focal target.
 * - Plans escort pairs atomically against both military and civilian reservation sets and both units' constraints.
 * - Respects air-unit landing capacity and paratrooper 1UPT reservations.
 * - Strictly viewer-safe: preview planning and pathing NEVER inspect fogged tiles' units, fogged roads/pillage,
 *   or invisible foreign units, so hidden enemies cannot alter displayed routes, turn estimates, or destination availability.
 */
object GroupMovementPlanner {

    private const val MAX_SPREAD_RADIUS = 2

    data class PlannedUnitMove(
        val destination: Tile,
        val path: List<Tile>,
        val turnsEstimate: Int
    )

    private class TurnStepNode(
        val tile: Tile,
        val parent: Tile,
        val totalMovement: Float
    )

    /**
     * Viewer-safe check for whether [unit] can enter adjacent [tile] (ignoring live hidden occupancy/ZoC).
     * Shared by [TileInfoTable] and the planner so terrain/border passability has one source of truth.
     */
    @Readonly
    fun isViewerSafeAdjacentPassable(unit: MapUnit, tile: Tile): Boolean {
        if (unit.cache.cannotMove) return false
        val escortPartner = if (unit.isEscorting()) unit.getOtherEscortUnit() else null
        if (!isTerrainAndBordersPassable(unit, tile, allowUnexplored = true)) return false
        if (escortPartner != null && !isTerrainAndBordersPassable(escortPartner, tile, allowUnexplored = true)) return false
        return true
    }

    /**
     * Viewer-safe check for whether clicking [tile] should offer movement preview for [unit].
     * Unlike live `canMoveTo`, does not inspect hidden enemy units on fogged tiles or invisible foreign units.
     */
    @Readonly
    fun isViewerSafeDestinationCandidate(unit: MapUnit, tile: Tile): Boolean {
        if (unit.cache.cannotMove) return false
        if (unit.baseUnit.isAirUnit()) {
            val maxRange = unit.getAirUnitMovementRange()
            if (unit.getTile().aerialDistanceTo(tile) > maxRange) return false
            if (!unit.civ.hasExplored(tile)) return false
            return getViewerSafeFreeAirCapacity(unit, tile) > 0
        }
        if (unit.isPreparingParadrop()) {
            val dist = unit.getTile().aerialDistanceTo(tile)
            if (tile !in unit.civ.viewableTiles || tile.isImpassible()) return false
            val matchesFilter = unit.cache.paradropDestinationTileFilters.any { (filter, maxDist) ->
                dist <= maxDist && tile.matchesShownFilter(filter, unit.civ)
            }
            if (!matchesFilter) return false
            if (!isTerrainAndBordersPassable(unit, tile, allowUnexplored = false)) return false
            return isViewerSafeOccupancyAllowed(unit, tile, emptySet())
        }
        val escortPartner = if (unit.isEscorting()) unit.getOtherEscortUnit() else null
        if (!isTerrainAndBordersPassable(unit, tile, allowUnexplored = true)) return false
        if (!isViewerSafeOccupancyAllowed(unit, tile, emptySet())) return false
        if (escortPartner != null) {
            if (!isTerrainAndBordersPassable(escortPartner, tile, allowUnexplored = true)) return false
            if (!isViewerSafeOccupancyAllowed(escortPartner, tile, emptySet())) return false
        }
        return true
    }

    /**
     * Viewer-safe single-turn reachable tiles for HUD range highlighting.
     * Uses the exact [MovementCost] ruleset (`viewerSafe = true`) and last-movement-point entry rule
     * matching [UnitMovement.getMovementToTilesAtPosition] so visible maps match real movement 100%,
     * while hidden/invisible enemies never alter displayed highlights.
     */
    fun getViewerSafeReachableTilesInCurrentTurn(unit: MapUnit): List<Tile> {
        val start = unit.getTile()
        if (unit.cache.cannotMove) return listOf(start)
        if (unit.baseUnit.isAirUnit()) {
            val result = ArrayList<Tile>()
            start.forEachTileInDistanceRange(IntRange(1, unit.getAirUnitMovementRange())) { result.add(it) }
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
        val distanceToTiles = getViewerSafeMovementToTilesAtPosition(
            unit = unit,
            start = start,
            unitMovement = unit.currentMovement,
            considerZoneOfControl = true,
            escortPartner = escortPartner,
            escortMovement = escortPartner?.currentMovement ?: 0f,
            tilesToIgnoreBitset = null,
            passThroughCache = null,
            movementCostCache = null
        )
        return distanceToTiles.keys.toList()
    }

    /**
     * Viewer-safe equivalent of [UnitMovement.getMovementToTilesAtPosition].
     * Preserves exact Civ V / Unciv movement semantics:
     * - Any remaining movement allows entering an adjacent passable tile (depleting movement to [usableMovement]).
     * - Unexplored neighbors cost 1 movement.
     * - Tiles that cannot be passed through are marked reachable at [usableMovement] (not expanded further),
     *   matching [UnitMovement.getMovementToTilesAtPosition] so attackable/occupied edge tiles behave identically.
     */
    private fun getViewerSafeMovementToTilesAtPosition(
        unit: MapUnit,
        start: Tile,
        unitMovement: Float,
        considerZoneOfControl: Boolean,
        escortPartner: MapUnit?,
        escortMovement: Float,
        tilesToIgnoreBitset: BitSet?,
        passThroughCache: HashMap<Int, Boolean>?,
        movementCostCache: HashMap<Int, Float>?
    ): LinkedHashMap<Tile, TurnStepNode> {
        val distanceToTiles = LinkedHashMap<Tile, TurnStepNode>()
        distanceToTiles[start] = TurnStepNode(start, start, 0f)

        if (unitMovement <= 0f || unit.cache.cannotMove) return distanceToTiles
        if (escortPartner != null && (escortMovement <= 0f || escortPartner.cache.cannotMove)) return distanceToTiles

        val usableMovement = if (escortPartner != null) min(unitMovement, escortMovement) else unitMovement
        var tilesToCheck = listOf(start)

        while (tilesToCheck.isNotEmpty()) {
            val updatedTiles = ArrayList<Tile>()
            for (tileToCheck in tilesToCheck) {
                val tileToCheckMovement = distanceToTiles[tileToCheck]!!.totalMovement
                for (neighbor in tileToCheck.neighbors) {
                    if (tilesToIgnoreBitset != null && tilesToIgnoreBitset.get(neighbor.zeroBasedIndex)) continue

                    var totalDistanceToTile: Float = when {
                        !neighbor.isExplored(unit.civ) ->
                            tileToCheckMovement + 1f

                        !canViewerSafePassThroughCached(unit, escortPartner, neighbor, passThroughCache) ->
                            usableMovement

                        else -> {
                            val stepCost = if (movementCostCache != null) {
                                val key = HexMath.tilesAndNeighborUniqueIndex(tileToCheck, neighbor)
                                movementCostCache.getOrPut(key) {
                                    MovementCost.getMovementCostBetweenAdjacentTilesEscort(
                                        unit, tileToCheck, neighbor,
                                        considerZoneOfControl = considerZoneOfControl,
                                        includeEscortUnit = escortPartner != null,
                                        viewerSafe = true
                                    )
                                }
                            } else {
                                MovementCost.getMovementCostBetweenAdjacentTilesEscort(
                                    unit, tileToCheck, neighbor,
                                    considerZoneOfControl = considerZoneOfControl,
                                    includeEscortUnit = escortPartner != null,
                                    viewerSafe = true
                                )
                            }
                            tileToCheckMovement + stepCost
                        }
                    }

                    val currentBestPath = distanceToTiles[neighbor]
                    if (currentBestPath == null || currentBestPath.totalMovement > totalDistanceToTile) {
                        if (totalDistanceToTile < usableMovement - Constants.minimumMovementEpsilon) {
                            updatedTiles.add(neighbor)
                        } else {
                            totalDistanceToTile = usableMovement
                        }
                        distanceToTiles[neighbor] = TurnStepNode(neighbor, tileToCheck, totalDistanceToTile)
                    }
                }
            }
            tilesToCheck = updatedTiles
        }

        return distanceToTiles
    }

    private fun canViewerSafePassThroughCached(
        unit: MapUnit,
        escortPartner: MapUnit?,
        tile: Tile,
        cache: HashMap<Int, Boolean>?
    ): Boolean {
        if (cache == null) {
            return isViewerSafePassThroughBoth(unit, escortPartner, tile)
        }
        return cache.getOrPut(tile.zeroBasedIndex) {
            isViewerSafePassThroughBoth(unit, escortPartner, tile)
        }
    }

    @Readonly
    private fun isViewerSafePassThroughBoth(unit: MapUnit, escortPartner: MapUnit?, tile: Tile): Boolean {
        if (!isTerrainAndBordersPassable(unit, tile, allowUnexplored = true)) return false
        if (!isViewerSafePassThroughAllowed(unit, tile)) return false
        if (escortPartner != null) {
            if (!isTerrainAndBordersPassable(escortPartner, tile, allowUnexplored = true)) return false
            if (!isViewerSafePassThroughAllowed(escortPartner, tile)) return false
        }
        return true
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
                val withinRange = unit.getTile().aerialDistanceTo(targetTile) <= unit.getAirUnitMovementRange()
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
                        dist <= maxDist && targetTile.matchesShownFilter(filter, unit.civ)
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

            val validCandidates = candidates.filter { candidate ->
                areSlotsAvailable(unit, escortPartner, candidate, reservedMilitary, reservedCivilian) &&
                    isTerrainAndBordersPassable(unit, candidate, allowUnexplored = true) &&
                    isViewerSafeOccupancyAllowed(unit, candidate, vacatingGroup) &&
                    (escortPartner == null || (
                        isTerrainAndBordersPassable(escortPartner, candidate, allowUnexplored = true) &&
                            isViewerSafeOccupancyAllowed(escortPartner, candidate, vacatingGroup)
                    ))
            }

            // Compute ONE shared multi-target search across all valid candidates so unreachable
            // destinations never repeat a full-map BFS per spread ring tile.
            val chosenMove = if (validCandidates.isEmpty()) null
            else computeViewerSafePath(unit, targetTile, validCandidates, vacatingGroup, escortPartner)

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
     * Full-map, turn-by-turn viewer-safe pathfinder matching [UnitMovement.getShortestPath] semantics:
     * - No artificial node cap: reaches any valid tile on the map just like [UnitMovement.canReach].
     * - Uses exact [MovementCost] (`viewerSafe = true`) and last-movement-point entry per turn, so
     *   multi-turn estimates on mixed flat/hills, roads, railroads, rivers, embarking, and unit uniques
     *   match real execution 100% on visible maps.
     * - When [escortPartner] is non-null, validates ONE shared atomic path traversable by both units together.
     */
    private fun computeViewerSafePath(
        unit: MapUnit,
        focalDestination: Tile,
        orderedCandidates: List<Tile>,
        vacatingGroup: Set<MapUnit>,
        escortPartner: MapUnit? = null,
        avoidDamagingTerrain: Boolean = false
    ): PlannedUnitMove? {
        if (orderedCandidates.isEmpty()) return null
        val start = unit.getTile()
        if (orderedCandidates.first() == start) {
            return PlannedUnitMove(start, emptyList(), 1)
        }

        // First try a path avoiding damaging terrain for Carthage-like impassable-passing land units,
        // without ever sacrificing candidate rank (e.g., if rank-0 targetTile is a Mountain, prefer reaching it).
        val damageFreeCandidate: PlannedUnitMove? =
            if (!avoidDamagingTerrain && unit.civ.passThroughImpassableUnlocked && unit.baseUnit.isLandUnit) {
                computeViewerSafePath(
                    unit, focalDestination, orderedCandidates, vacatingGroup, escortPartner, avoidDamagingTerrain = true
                )
            } else null
        if (damageFreeCandidate != null && damageFreeCandidate.destination == orderedCandidates.first()) {
            return damageFreeCandidate
        }

        val reachableCandidates = orderedCandidates.filter { candidate ->
            candidate == start ||
                candidate.neighbors.any { !it.isExplored(unit.civ) || isViewerSafePassThroughBoth(unit, escortPartner, it) }
        }
        if (reachableCandidates.isEmpty()) return null
        val candidateRank = HashMap<Tile, Int>(reachableCandidates.size)
        for ((index, tile) in reachableCandidates.withIndex()) candidateRank[tile] = index

        val tileCount = start.tileMap.tileList.size
        val visitedTilesBitset = BitSet(tileCount)
        visitedTilesBitset.set(start.zeroBasedIndex)

        val passThroughCache = HashMap<Int, Boolean>()
        val zocCostCache = HashMap<Int, Float>()
        val noZocCostCache = HashMap<Int, Float>()
        val canEndTurnCache = HashMap<Tile, Boolean>()

        // Maps each reached tile to the chain of single-hex steps taken within that turn from its turn-start tile,
        // and maps each turn-start tile to its parent turn-start tile.
        val turnParent = HashMap<Tile, Tile?>()
        val turnSubPath = HashMap<Tile, List<Tile>>()
        turnParent[start] = null

        val unitMaxMovement = unit.getMaxMovement().toFloat()
        val escortMaxMovement = escortPartner?.getMaxMovement()?.toFloat() ?: 0f

        fun isUnfriendlyCityState(tile: Tile): Boolean = tile.getOwner().let {
            it != null && it.isCityState &&
                it.getDiplomacyManager(unit.civ)?.isRelationshipLevelLT(RelationshipLevel.Friend) == true
        }

        val comparison: Comparator<Tile> = if (unit.type.isLandUnit())
            compareBy({ !it.isLand }, { it.aerialDistanceTo(focalDestination) }, ::isUnfriendlyCityState)
        else
            compareBy({ it.aerialDistanceTo(focalDestination) }, ::isUnfriendlyCityState)

        // Track best candidate strictly by candidateRank (focal destination rank 0 always beats spread-ring tiles)
        var bestCandidateRank = candidateRank[start] ?: Int.MAX_VALUE
        var bestCandidateMove: PlannedUnitMove? = if (bestCandidateRank != Int.MAX_VALUE) {
            PlannedUnitMove(start, emptyList(), 1)
        } else null

        var tilesToCheck = listOf(start)
        val newTilesToCheck = ArrayList<Tile>()
        var turnNumber = 1

        while (tilesToCheck.isNotEmpty()) {
            newTilesToCheck.clear()
            val tilesByPreference = tilesToCheck.sortedWith(comparison)

            for (tileToCheck in tilesByPreference) {
                val isFirstTurn = (turnNumber == 1)
                val stepMap = getViewerSafeMovementToTilesAtPosition(
                    unit = unit,
                    start = tileToCheck,
                    unitMovement = if (isFirstTurn) unit.currentMovement else unitMaxMovement,
                    considerZoneOfControl = isFirstTurn,
                    escortPartner = escortPartner,
                    escortMovement = if (isFirstTurn) (escortPartner?.currentMovement ?: 0f) else escortMaxMovement,
                    tilesToIgnoreBitset = if (isFirstTurn) null else visitedTilesBitset,
                    passThroughCache = passThroughCache,
                    movementCostCache = if (isFirstTurn) zocCostCache else noZocCostCache
                )

                for (reachableTile in stepMap.keys) {
                    if (reachableTile == tileToCheck) continue
                    if (avoidDamagingTerrain && unit.getDamageFromTerrain(reachableTile) > 0) continue

                    val rank = candidateRank[reachableTile]
                    if (rank != null && rank < bestCandidateRank) {
                        val fullPath = reconstructFullHexPath(
                            start = start,
                            turnStart = tileToCheck,
                            destination = reachableTile,
                            finalStepMap = stepMap,
                            turnParent = turnParent,
                            turnSubPath = turnSubPath
                        )
                        bestCandidateRank = rank
                        bestCandidateMove = PlannedUnitMove(reachableTile, fullPath, turnNumber)
                        if (rank == 0) return preferDamageFreeIfSameDestination(bestCandidateMove, damageFreeCandidate)
                    }

                    if (turnParent.containsKey(reachableTile)) continue

                    val canEndTurnHere = canEndTurnCache.getOrPut(reachableTile) {
                        !reachableTile.isExplored(unit.civ) || (
                            isTerrainAndBordersPassable(unit, reachableTile, allowUnexplored = true) &&
                                isViewerSafeOccupancyAllowed(unit, reachableTile, vacatingGroup) &&
                                (escortPartner == null || (
                                    isTerrainAndBordersPassable(escortPartner, reachableTile, allowUnexplored = true) &&
                                        isViewerSafeOccupancyAllowed(escortPartner, reachableTile, vacatingGroup)
                                ))
                        )
                    }
                    if (!canEndTurnHere) continue

                    turnParent[reachableTile] = tileToCheck
                    turnSubPath[reachableTile] = extractSubPath(tileToCheck, reachableTile, stepMap)
                    newTilesToCheck.add(reachableTile)
                }
            }

            if (newTilesToCheck.isEmpty()) {
                // Edge case: unit has 0 currentMovement on turn 1; stay on start and begin moving on turn 2
                if (turnNumber == 1 && (unit.currentMovement <= Constants.minimumMovementEpsilon ||
                        (escortPartner != null && escortPartner.currentMovement <= Constants.minimumMovementEpsilon))
                ) {
                    turnNumber++
                    continue
                }
                return preferDamageFreeIfSameDestination(bestCandidateMove, damageFreeCandidate)
            }

            for (tile in newTilesToCheck) visitedTilesBitset.set(tile.zeroBasedIndex)
            tilesToCheck = newTilesToCheck.filterNot { tile ->
                tile.neighbors.all { visitedTilesBitset.get(it.zeroBasedIndex) }
            }
            turnNumber++
        }

        return preferDamageFreeIfSameDestination(bestCandidateMove, damageFreeCandidate)
    }

    @Readonly
    private fun preferDamageFreeIfSameDestination(
        normalMove: PlannedUnitMove?,
        damageFreeMove: PlannedUnitMove?
    ): PlannedUnitMove? {
        if (normalMove == null) return damageFreeMove
        if (damageFreeMove != null && damageFreeMove.destination == normalMove.destination) return damageFreeMove
        return normalMove
    }

    private fun extractSubPath(
        turnStart: Tile,
        reached: Tile,
        stepMap: Map<Tile, TurnStepNode>
    ): List<Tile> {
        val segment = ArrayList<Tile>()
        var cursor = reached
        while (cursor != turnStart) {
            segment.add(cursor)
            val node = stepMap[cursor] ?: break
            if (node.parent == cursor) break
            cursor = node.parent
        }
        segment.reverse()
        return segment
    }

    private fun reconstructFullHexPath(
        start: Tile,
        turnStart: Tile,
        destination: Tile,
        finalStepMap: Map<Tile, TurnStepNode>,
        turnParent: Map<Tile, Tile?>,
        turnSubPath: Map<Tile, List<Tile>>
    ): List<Tile> {
        val segments = ArrayList<List<Tile>>()
        segments.add(extractSubPath(turnStart, destination, finalStepMap))
        var cursor: Tile? = turnStart
        while (cursor != null && cursor != start) {
            val sub = turnSubPath[cursor]
            if (sub != null) segments.add(sub)
            cursor = turnParent[cursor]
        }
        segments.reverse()
        val fullPath = ArrayList<Tile>()
        for (segment in segments) fullPath.addAll(segment)
        return fullPath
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
        if (tile.isExplored(unit.civ)) {
            val city = tile.getCity()
            if (tile.isCityCenter() && city != null && city.civ != unit.civ && !city.hasJustBeenConquered) {
                return false
            }
        }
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
            val isLandCapture = !unit.isCivilian()
                && !(unit.baseUnit.isLandUnit && other.getTile().isWater && !unit.cache.canMoveOnWater)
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
        var specificOceanAllowed = false
        if (tile.isWater && unit.baseUnit.isLandUnit && !unit.cache.canMoveOnWater) {
            if (!unit.civ.tech.unitsCanEmbark || unit.cache.cannotEmbark) return false
            if (tile.isOcean && !unit.civ.tech.embarkedUnitsCanEnterOcean) {
                if (!unitSpecificAllowOcean(unit)) return false
                specificOceanAllowed = true
            }
        }
        if (tile.isOcean && !unit.civ.tech.allUnitsCanEnterOcean && unit.cache.cannotEnterOceanTiles && !specificOceanAllowed) {
            if (!unitSpecificAllowOcean(unit)) return false
        }
        val owner = tile.getOwner()
        if (owner != null && owner != unit.civ) {
            if (unit.cache.canEnterCityStates && owner.isCityState) return true
            if (!unit.cache.canEnterForeignTerrain && !tile.canCivPassThrough(unit.civ)) return false
        }
        return true
    }

    @Readonly
    private fun unitSpecificAllowOcean(unit: MapUnit): Boolean {
        if (!unit.civ.tech.specificUnitsCanEnterOcean) return false
        var allowed = false
        unit.civ.forEachMatchingUnique(UniqueType.UnitsMayEnterOcean) { unique ->
            if (!allowed && unit.matchesFilter(unique.params[0])) allowed = true
        }
        return allowed
    }
}
