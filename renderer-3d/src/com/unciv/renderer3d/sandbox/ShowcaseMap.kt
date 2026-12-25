package com.unciv.renderer3d.sandbox

import com.badlogic.gdx.graphics.Color
import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.Culture
import com.unciv.renderer3d.map.Resource
import com.unciv.renderer3d.map.WorldWonder
import com.unciv.renderer3d.map.Feature
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Improvement
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Road
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.map.Wonder
import com.unciv.renderer3d.units.PlacedUnit
import com.unciv.renderer3d.units.UnitModel
import com.unciv.ui.screens.worldscreen.worldmap.UnitOnMap3D

/** Every improvement, feature, natural wonder and kind of road, for judging models. Columns 0 to 23, rows downwards from 0. Cities of all eras by size. */
class ShowcaseMap : RenderMap {
    private val tiles = HashMap<HexCoord, RenderTile>()
    override val explored: Collection<HexCoord> get() = tiles.keys
    override val wrapColumns = 0
    override fun get(hexX: Int, hexY: Int) = tiles[HexCoord.of(hexX, hexY)]

    init {
        for (row in -1..ROWS) for (column in -1..COLUMNS) tiles[at(column, row)] = RenderTile(Biome.Grass)
        val inWater = listOf(Improvement.OffshorePlatform, Improvement.FishingBoats)
        for ((i, improvement) in Improvement.values().withIndex()) {
            val column = i % 12 * 2
            val row = i / 12 * 2
            val biome = when (improvement) {
                in inWater -> Biome.Coast
                Improvement.Mine, Improvement.Quarry, Improvement.OilWell, Improvement.Camp -> Biome.Plains
                Improvement.Moai, Improvement.AncientRuins, Improvement.HolySite -> Biome.Desert
                else -> Biome.Grass
            }
            val onHill = improvement in listOf(Improvement.Mine, Improvement.TerraceFarm, Improvement.Quarry, Improvement.Moai)
            val vegetation = if (improvement == Improvement.LumberMill || improvement == Improvement.Camp) Vegetation.Forest else Vegetation.None
            set(column, row, RenderTile(biome, if (onHill) Relief.Hill else Relief.Flat, vegetation, improvement = improvement))
            // The same on hills and pillaged
            if (improvement !in inWater) set(column + 1, row, RenderTile(biome, Relief.Hill, vegetation, improvement = improvement, pillaged = i % 2 == 1))
        }
        for ((i, wonder) in Wonder.values().withIndex())
            set(i % 8 * 3 + 1, 5 + i / 8 * 3, RenderTile(if (wonder.inWater) Biome.Coast else if (wonder in listOf(Wonder.Uluru, Wonder.Crater, Wonder.Solomon, Wonder.GrandMesa)) Biome.Desert else Biome.Grass,
                wonder = wonder, feature = if (wonder == Wonder.Fountain) Feature.Spring else Feature.None))
        for (row in 11..12) for (column in 0..3) set(column, row, RenderTile(Biome.Grass, feature = Feature.Marsh))
        set(5, 11, RenderTile(Biome.Desert, feature = Feature.Oasis))
        set(7, 11, RenderTile(Biome.Plains, feature = Feature.Lake))
        for (column in 9..12) for (row in 11..12) set(column, row, RenderTile(Biome.Desert, feature = if (row == 11) Feature.FloodPlains else Feature.None, hasBottomRiver = row == 11,
            hasBottomLeftRiver = row == 11 && column % 2 == 1, hasBottomRightRiver = row == 11 && column % 2 == 1))
        for (row in 11..13) for (column in 14..23) set(column, row, RenderTile(Biome.Coast))
        set(15, 12, RenderTile(Biome.Coast, feature = Feature.Atoll))
        set(17, 12, RenderTile(Biome.Coast, feature = Feature.Reef))
        for (row in 11..12) for (column in 19..22) set(column, row, RenderTile(Biome.Ocean, feature = Feature.Ice))
        roads()
        // By era from left to right, by size downwards. The last two rows have walls, the last one is at the coast.
        for (row in CITY_ROW until CITY_ROW + 10) for (column in 0 until COLUMNS) set(column, row, RenderTile(if (row == CITY_ROW + 9) Biome.Coast else Biome.Grass))
        for (style in CityStyle.values()) for (size in 1..CityLook.LARGEST)
            set(1 + style.ordinal * 3, CITY_ROW + size * 2, RenderTile(Biome.Grass, city = CityLook(size, style, walls = size == 2 || size == 4)))
        // Cities that have to fit in: on a hill with roads, between rivers, and at a corner of the coast
        val everywhere = RenderTile.packRoads { if (it % 2 == 0) Road.Road else Road.None }
        set(22, CITY_ROW + 2, RenderTile(Biome.Plains, Relief.Hill, roads = everywhere, city = CityLook(3, CityStyle.Medieval)))
        set(22, CITY_ROW + 5, RenderTile(Biome.Grass, hasBottomRiver = true, hasBottomRightRiver = true, roads = RenderTile.packRoads { if (it == 1 || it == 4) Road.Road else Road.None }, city = CityLook(4, CityStyle.Classical, true)))
        set(22, CITY_ROW + 8, RenderTile(Biome.Grass, roads = RenderTile.packRoads { if (it == 5) Road.Railroad else Road.None }, city = CityLook(4, CityStyle.Industrial)))
        set(23, CITY_ROW + 8, RenderTile(Biome.Coast))
        for (row in WONDER_ROW until WONDER_ROW + 5) for (column in 0 until COLUMNS) set(column, row, RenderTile(Biome.Grass))
        for ((i, wonders) in WorldWonder.values().toList().chunked(5).withIndex())
            set(1 + i % 8 * 3, WONDER_ROW + 1, RenderTile(Biome.Grass, city = CityLook(1 + i % 4, CityStyle.values()[(i * 6 / 7).coerceAtMost(6)], walls = i % 3 == 1, wonders = wonders)))
        for (row in UNIQUE_ROW until UNIQUE_ROW + 5) for (column in 0 until COLUMNS) set(column, row, RenderTile(Biome.Grass))
        // Cities by region from left to right, by era downwards
        for (row in REGION_ROW until REGION_ROW + 7) for (column in 0 until COLUMNS) set(column, row, RenderTile(Biome.Grass))
        for ((i, culture) in Culture.values().drop(1).withIndex()) for (era in 0..2)
            set(1 + i * 6 + era % 2 * 3, REGION_ROW + 1 + era * 2, RenderTile(if (culture == Culture.Eastern) Biome.Desert else Biome.Grass, city = CityLook(3 + era % 2, CityStyle.values()[1 + era], era == 1, culture = culture)))
        // Resources without and with their improvement
        for (row in RESOURCE_ROW until RESOURCE_ROW + 9) for (column in 0 until COLUMNS) set(column, row, RenderTile(Biome.Plains))
        for ((i, resource) in Resource.values().withIndex()) {
            val biome = when (resource) {
                Resource.Fish, Resource.Whales, Resource.Pearls, Resource.Crab -> Biome.Coast
                Resource.Oil, Resource.Incense -> Biome.Desert
                Resource.Deer, Resource.Furs -> Biome.Tundra
                Resource.Horses, Resource.Cattle, Resource.Sheep, Resource.Citrus, Resource.Stone -> Biome.Grass
                else -> Biome.Plains
            }
            val improvement = when (resource) {
                Resource.Cattle, Resource.Sheep, Resource.Horses -> Improvement.Pasture
                Resource.Deer, Resource.Bison, Resource.Ivory, Resource.Furs, Resource.Truffles -> Improvement.Camp
                Resource.Marble, Resource.Stone -> Improvement.Quarry
                Resource.Wheat -> Improvement.Farm
                Resource.Oil -> Improvement.OilWell
                Resource.Iron, Resource.Coal, Resource.Copper, Resource.Aluminum, Resource.Uranium, Resource.Gold, Resource.Silver, Resource.Gems, Resource.Salt -> Improvement.Mine
                else -> if (biome == Biome.Coast) Improvement.FishingBoats else Improvement.Plantation
            }
            set(i % 12 * 2, RESOURCE_ROW + i / 12 * 3, RenderTile(biome, resource = resource, vegetation = if (resource == Resource.Deer) Vegetation.Forest else Vegetation.None))
            set(i % 12 * 2, RESOURCE_ROW + 1 + i / 12 * 3, RenderTile(biome, resource = resource, improvement = improvement))
        }
        for (column in 0..5) set(column, REGION_ROW + 6, RenderTile(if (column < 4) Biome.Grass else Biome.Desert, if (column == 2) Relief.Hill else Relief.Flat, if (column == 1 || column == 3) Vegetation.Forest else Vegetation.None,
            fallout = true, improvement = if (column == 0) Improvement.Farm else null, pillaged = true))
        for (row in UNIT_ROW until UNIT_ROW + 5) for (column in 0 until COLUMNS) set(column, row, RenderTile(if (row < UNIT_ROW + 3) Biome.Grass else Biome.Coast))
    }

    /** All models, ships in water. The last ones are in special situations. */
    fun units(): List<PlacedUnit> {
        val nations = listOf("#46008c" to "#f1c40a", "#8b1a1a" to "#f0f0f0", "#1b4aa0" to "#ffffff", "#e8e2d0" to "#2a6b2a", "#101010" to "#d03020", "#d8a020" to "#402000")
        fun unit(i: Int, model: UnitModel, column: Int, row: Int, health: Int = 100, spot: UnitOnMap3D.Spot = UnitOnMap3D.Spot.Center): PlacedUnit {
            val hex = at(column, row)
            val (first, second) = nations[i % nations.size]
            return PlacedUnit(i, model, HexGeometry.centerX(hex), HexGeometry.centerY(hex), health = health, first = Color.valueOf(first), second = Color.valueOf(second), spot = spot)
        }
        val (ships, onLand) = UnitModel.values().partition { it.isShip }
        val (others, unique) = onLand.partition { it.kind == it }
        return unique.mapIndexed { i, model -> unit(130 + i, model, 1 + i % 7, UNIQUE_ROW + i / 7) } + others.mapIndexed { i, model -> unit(i, model, i % 15, UNIT_ROW + i / 15) } + ships.mapIndexed { i, model -> unit(100 + i, model, i % 15, UNIT_ROW + 3 + i / 15) } +
            listOf(unit(200, UnitModel.Swordsman, 12, 14, spot = UnitOnMap3D.Spot.Gate), unit(200 + 6, UnitModel.Spearman, 6, 16, 45, UnitOnMap3D.Spot.Back), unit(200 + 12, UnitModel.Worker, 6, 16, spot = UnitOnMap3D.Spot.Front),
                unit(202, UnitModel.Archer, 2, 14), unit(203, UnitModel.Knight, 1, 15), unit(204, UnitModel.Tank, 1, 17))
    }

    private fun roads() {
        // Odd columns are shifted up by half a hex
        val path = listOf(0 to 16, 1 to 16, 2 to 16, 3 to 16, 4 to 15, 5 to 15, 6 to 15, 7 to 15, 8 to 14, 9 to 15, 10 to 15, 11 to 15, 12 to 14)
        val branch = listOf(4 to 14, 4 to 16, 4 to 17)
        for (row in 14..17) for (column in 0..12) {
            val relief = if (column in 6..8) Relief.Hill else Relief.Flat
            set(column, row, RenderTile(if (column < 9) Biome.Grass else Biome.Plains, relief, if (column in 1..2) Vegetation.Forest else Vegetation.None,
                improvement = if (column in 9..10) Improvement.Farm else null, city = if (column == 12 && row == 14) CityLook(3, CityStyle.Classical, true) else null))
        }
        set(5, 15, tiles[at(5, 15)]!!.copy(hasBottomLeftRiver = true))
        set(5, 14, tiles[at(5, 14)]!!.copy(hasBottomLeftRiver = true))
        set(4, 15, tiles[at(4, 15)]!!.copy(hasBottomRightRiver = true))
        val hexes = (path + branch).map { at(it.first, it.second) }.toSet()
        for (hex in hexes) set(hex, tiles[hex]!!.copy(roads = RenderTile.packRoads { i ->
            val other = HexCoord.of(hex.x + HexGeometry.neighborX[i], hex.y + HexGeometry.neighborY[i])
            if (other !in hexes) Road.None else if (HexGeometry.column(hex.x, hex.y) + HexGeometry.column(other.x, other.y) > 2 * (7 - 12)) Road.Railroad else Road.Road
        }))
    }

    private fun set(column: Int, row: Int, tile: RenderTile) = set(at(column, row), tile)
    private fun set(hex: HexCoord, tile: RenderTile) { tiles[hex] = tile }

    companion object {
        const val COLUMNS = 24
        const val ROWS = 64
        const val UNIT_ROW = 19
        const val CITY_ROW = 25
        const val WONDER_ROW = 36
        const val UNIQUE_ROW = 42
        const val REGION_ROW = 48
        const val RESOURCE_ROW = 55
        fun at(column: Int, row: Int) = HexGeometry.fromColumnRow(column - COLUMNS / 2, ROWS / 2 - row)
    }
}
