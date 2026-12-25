package com.unciv.logic.map.mapunit.actions

import com.unciv.Constants
import com.unciv.logic.city.City
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.map.mapunit.PossibleUpgrade
import com.unciv.logic.map.mapunit.UpgradeAvailability
import com.unciv.logic.map.tile.ImprovementBuildingProblem
import com.unciv.logic.map.tile.Tile
import com.unciv.models.UnitAction
import com.unciv.models.ruleset.Building
import com.unciv.models.ruleset.tile.TileImprovement
import com.unciv.models.ruleset.unique.GameContext
import com.unciv.models.ruleset.unique.UniqueType
import yairm210.purity.annotations.Pure
import yairm210.purity.annotations.Readonly

/**
 *  Tells the player why a unit can't perform an action right now, see [UnitAction.getBlockedReason].
 *
 *  These only explain - whether an action is possible is decided where the action is created.
 *  All texts are translation templates with placeholders filled, `null` means there's no known problem.
 *  Texts must not give away anything the unit's owner can't know, like the location of undiscovered cities.
 */
object UnitActionProblems {
    const val noMovement = "No movement left until next turn"
    const val notAvailableToYou = "Not available to you"
    const val insideEmpire = "Have this tile inside your empire"

    @Pure
    fun notEnough(amount: Int, statOrResource: String, available: Int) =
        "Needs [$amount] [$statOrResource], you have [$available]"

    @Pure
    fun outOfRange(distance: Int, range: Int) = "[$distance] tiles away, but the range is [$range]"

    @Readonly
    fun getMovementProblem(unit: MapUnit): String? = if (unit.hasMovement()) null else noMovement

    /** Explains [MapUnit.canAttack] */
    @Readonly
    fun getAttackProblem(unit: MapUnit): String? = when {
        unit.canAttack() -> null
        unit.isCivilian() -> "Civilian units can't attack"
        !unit.hasMovement() -> noMovement
        else -> "Has already attacked this turn"
    }

    /** Explains [Tile.canBeSettled] */
    @Readonly
    fun getSettlingProblem(tile: Tile, civ: Civilization): String? {
        if (tile.canBeSettled(civ)) return null
        if (tile.isWater || tile.isImpassible()) return "Cities can't be founded on [${tile.lastTerrain.name}]"

        val constants = tile.tileMap.gameInfo.ruleset.modOptions.constants
        @Readonly
        fun getRequiredDistance(cityTile: Tile) =
            if (cityTile.getContinent() == tile.getContinent()) constants.minimalCityDistance
            else constants.minimalCityDistanceOnDifferentContinents
        val nearestCity = tile.getTilesInDistance(maxOf(constants.minimalCityDistance, constants.minimalCityDistanceOnDifferentContinents))
            .filter { it.isCityCenter() && it.aerialDistanceTo(tile) <= getRequiredDistance(it) }
            .mapNotNull { it.getCity() }
            .filter { knowsCity(civ, it) }
            .minByOrNull { it.getCenterTile().aerialDistanceTo(tile) }
        if (nearestCity != null)
            return "Too close to [${nearestCity.name}]: there must be at least [${getRequiredDistance(nearestCity.getCenterTile())}] tiles between cities"

        val owner = tile.getOwner()
        if (owner != null && owner != civ) return "This tile belongs to [${owner.civName}]"
        return "A city can't be founded here"
    }

    @Readonly
    private fun knowsCity(civ: Civilization, city: City): Boolean {
        if (city.civ == civ) return true
        val tile = city.getCenterTile()
        return tile.isVisible(civ) || civ.getLastSeenImprovement(tile.position) == Constants.cityCenter
    }

    /** Explains [ImprovementBuildingProblem]s for [improvement] */
    @Readonly
    fun getImprovementProblem(unit: MapUnit, tile: Tile, improvement: TileImprovement): String? {
        val civ = unit.civ
        val context = GameContext(civInfo = civ, unit = unit, tile = tile)
        val problems = tile.improvementFunctions.getImprovementBuildingProblems(improvement, context).toList()
        if (problems.isEmpty()) return null
        if (ImprovementBuildingProblem.MissingTech in problems) return "Research [${improvement.techRequired}] first"
        if (ImprovementBuildingProblem.OutsideBorders in problems) return insideEmpire
        if (ImprovementBuildingProblem.MissingResources in problems) return getMissingResource(unit, improvement)
        if (tile.isCityCenter()) return "Not possible in a city"
        if (tile.improvement == improvement.name) return "This tile already has [${improvement.name}]"
        return "[${improvement.name}] can't be built on this tile"
    }

    @Readonly
    private fun getMissingResource(unit: MapUnit, improvement: TileImprovement): String? {
        val required = improvement.getMatchingUniques(UniqueType.ConsumesResources).map { it.params[1] to it.params[0].toInt() } +
            improvement.getStockpiledResourceRequirements(unit.cache.state).map { it.key to it.value }
        for ((name, amount) in required) {
            val available = unit.civ.getResourceAmount(name)
            if (available < amount) return notEnough(amount, name, available)
        }
        return null
    }

    /** Why a great person or similar can't create [improvement] at once */
    @Readonly
    fun getCreateImprovementProblem(unit: MapUnit, tile: Tile, improvement: TileImprovement): String? =
        getMovementProblem(unit)
            ?: getMissingResource(unit, improvement)
            ?: getImprovementProblem(unit, tile, improvement)
            ?: if (tile.isMarkedForCreatesOneImprovement()) getMarkedTileProblem(tile.improvementInProgress!!) else null

    @Pure
    fun getMarkedTileProblem(improvementName: String) =
        "Reserved for [$improvementName] from a city's construction queue"

    @Readonly
    fun getRepairProblem(unit: MapUnit, tile: Tile): String? = when {
        !unit.hasMovement() -> noMovement
        tile.improvementInProgress == Constants.repair -> "Already being repaired"
        tile.isEnemyTerritory(unit.civ) -> "Not possible in enemy territory"
        else -> insideEmpire
    }

    @Readonly
    fun getHurryResearchProblem(unit: MapUnit): String? {
        if (!unit.hasMovement()) return noMovement
        val current = unit.civ.tech.currentTechnologyName() ?: return "Pick a technology to research first"
        return "[$current] can't be hurried"
    }

    @Readonly
    fun getHurryConstructionProblem(unit: MapUnit, tile: Tile, wonder: Boolean): String? {
        if (!unit.hasMovement()) return noMovement
        val city = tile.getCity()
        if (!tile.isCityCenter() || city == null)
            return if (wonder) "Move into a city that is building a wonder" else "Move into a city that is constructing a building"
        if (wonder && !city.cityConstructions.isBuildingWonder()) return "[${city.name}] is not building a wonder"
        if (!wonder && city.cityConstructions.getCurrentConstruction() !is Building) return "[${city.name}] is not constructing a building"
        return "[${city.cityConstructions.currentConstructionName()}] can't be hurried"
    }

    @Readonly
    fun getTradeMissionProblem(unit: MapUnit, tile: Tile): String? {
        if (!unit.hasMovement()) return noMovement
        val owner = tile.getOwner()
        if (owner == null || !owner.isCityState) return "Move into the territory of a city-state"
        return "You are at war with [${owner.civName}]"
    }

    @Readonly
    fun getFoundReligionProblem(tile: Tile): String? = when {
        !tile.isCityCenter() -> "Move into a city first"
        tile.getCity()!!.isHolyCity() -> "[${tile.getCity()!!.name}] is already a holy city"
        else -> null
    }

    @Readonly
    fun getEnhanceReligionProblem(tile: Tile): String? =
        if (tile.isCityCenter()) null else "Move into a city first"

    @Readonly
    fun getSpreadReligionProblem(unit: MapUnit): String? {
        val city = unit.getTile().getCity() ?: return "Move into the territory of a city"
        val religion = unit.civ.gameInfo.religions[unit.religion] ?: return null
        return when {
            city.religion.getMajorityReligion()?.name == religion.name ->
                "[${city.name}] already follows [${religion.getReligionDisplayName()}]"
            city.religion.isProtectedByInquisitor(religion.name) -> "An inquisitor protects [${city.name}]"
            else -> null
        }
    }

    @Readonly
    fun getPillageProblem(unit: MapUnit, tile: Tile): String? {
        val owner = tile.getOwner()
        return when {
            !unit.hasMovement() -> noMovement
            unit.isTransported -> "Not possible while being transported"
            unit.hasUnique(UniqueType.CannotPillage, checkCivInfoUniques = true) -> "This unit can't pillage"
            owner != null && !unit.civ.isAtWarWith(owner) -> "You are not at war with [${owner.civName}]"
            else -> null
        }
    }

    /** Explains [canPerformUpgrade][com.unciv.logic.map.mapunit.UnitUpgradeManager.canPerformUpgrade] for paid upgrades */
    @Readonly
    fun getUpgradeProblem(unit: MapUnit, upgrade: PossibleUpgrade): String? {
        val civ = unit.civ
        if (upgrade.availability == UpgradeAvailability.AvailableExceptResources) {
            val available = civ.getCivResourcesByName()
            for ((name, amount) in upgrade.newResourceRequirements)
                if ((available[name] ?: 0) < amount) return notEnough(amount, name, available[name] ?: 0)
        }
        return when {
            upgrade.availability != UpgradeAvailability.Available -> null
            unit.hasUnique(UniqueType.CannotUpgrade) -> "This unit can't be upgraded"
            unit.currentTile.getOwner() != civ -> "Move into your own territory first"
            civ.gold < upgrade.goldCostOfUpgrade -> notEnough(upgrade.goldCostOfUpgrade, "Gold", civ.gold)
            !unit.hasMovement() -> noMovement
            else -> null
        }
    }
}
