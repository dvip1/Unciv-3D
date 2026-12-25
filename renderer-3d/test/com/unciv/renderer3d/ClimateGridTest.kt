package com.unciv.renderer3d

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.ClimateGrid
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.map.normalizeWrapped
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClimateGridTest {
    private fun map(wrap: Int = 0, tile: (column: Int, row: Int) -> RenderTile?): RenderMap {
        val tiles = HashMap<HexCoord, RenderTile>()
        for (column in 0 until 20) for (row in 0 until 20) tile(column, row)?.let { tiles[HexGeometry.fromColumnRow(column, row).let { hex -> normalizeWrapped(hex.x, hex.y, wrap) }] = it }
        return object : RenderMap {
            override fun get(hexX: Int, hexY: Int) = tiles[normalizeWrapped(hexX, hexY, wrap)]
            override val explored get() = tiles.keys
            override val wrapColumns = wrap
        }
    }
    private fun ClimateGrid.at(column: Int, row: Int, channel: Int) = HexGeometry.fromColumnRow(column, row).let { get(HexGeometry.centerX(it), HexGeometry.centerY(it), channel) }

    @Test
    fun `regions differ, with a gradual change between them`() {
        val grid = ClimateGrid.of(map { column, _ -> if (column < 10) RenderTile(Biome.Desert) else RenderTile(Biome.Grass, vegetation = Vegetation.Jungle) })!!
        assertEquals(1f, grid.at(3, 10, 0), 0.02f)
        assertEquals(0f, grid.at(3, 10, 1), 0.02f)
        assertEquals(0f, grid.at(16, 10, 0), 0.02f)
        assertEquals(1f, grid.at(16, 10, 1), 0.02f)
        assertTrue(grid.at(10, 10, 0) in 0.2f..0.8f)
    }

    @Test
    fun `unexplored tiles leave no trace`() {
        val known = map { column, _ -> if (column < 10) RenderTile(Biome.Grass) else null }
        val grid = ClimateGrid.of(known)!!
        assertTrue(grid.pixels.all { it.toInt() == 0 })
        assertNull(ClimateGrid.of(map { _, _ -> null }))
    }

    @Test
    fun `both ends of a round world meet`() {
        val grid = ClimateGrid.of(map(20) { column, _ -> RenderTile(if (column == 0) Biome.Snow else Biome.Grass) })!!
        assertTrue(grid.wraps)
        assertEquals(grid.at(1, 10, 2), grid.at(19, 10, 2), 0.12f)
        assertTrue(grid.at(19, 10, 2) > 0.1f)
        val width = 20 * HexGeometry.COLUMN_WIDTH
        assertEquals(grid.get(3f, 8f, 2), grid.get(3f + width, 8f, 2), 0f)
    }

    @Test
    fun `the hash changes with the landscape, not with what stands on it`() {
        val before = map { _, _ -> RenderTile(Biome.Grass) }
        assertEquals(ClimateGrid.hash(before), ClimateGrid.hash(map { _, _ -> RenderTile(Biome.Grass, visible = false) }))
        assertNotEquals(ClimateGrid.hash(before), ClimateGrid.hash(map { column, row -> RenderTile(if (column == 4 && row == 4) Biome.Desert else Biome.Grass) }))
        assertArrayEquals(ClimateGrid.of(before)!!.pixels, ClimateGrid.of(map { _, _ -> RenderTile(Biome.Grass, visible = false) })!!.pixels)
    }
}
