package com.unciv.renderer3d.sandbox

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.Feature
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Improvement
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Road
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.map.Wonder

/** Every improvement, feature, natural wonder and kind of road, for judging models. Columns 0 to 23, rows downwards from 0. */
class ShowcaseMap : RenderMap {
    private val tiles = HashMap<HexCoord, RenderTile>()
    override val explored: Collection<HexCoord> get() = tiles.keys
    override val wrapColumns = 0
    override fun get(hexX: Int, hexY: Int) = tiles[HexCoord.of(hexX, hexY)]

    init {
        for (row in -1..ROWS) for (column in -1..COLUMNS) tiles[at(column, row)] = RenderTile(if (row >= ROWS - 1) Biome.Coast else Biome.Grass)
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
    }

    private fun roads() {
        // Odd columns are shifted up by half a hex
        val path = listOf(0 to 16, 1 to 16, 2 to 16, 3 to 16, 4 to 15, 5 to 15, 6 to 15, 7 to 15, 8 to 14, 9 to 15, 10 to 15, 11 to 15, 12 to 14)
        val branch = listOf(4 to 14, 4 to 16, 4 to 17)
        for (row in 14..17) for (column in 0..12) {
            val relief = if (column in 6..8) Relief.Hill else Relief.Flat
            set(column, row, RenderTile(if (column < 9) Biome.Grass else Biome.Plains, relief, if (column in 1..2) Vegetation.Forest else Vegetation.None,
                improvement = if (column in 9..10) Improvement.Farm else null, settlement = column == 12 && row == 14))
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
        const val ROWS = 20
        fun at(column: Int, row: Int) = HexGeometry.fromColumnRow(column - COLUMNS / 2, ROWS / 2 - row)
    }
}
