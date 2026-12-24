package com.unciv.renderer3d

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.normalizeWrapped
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class HexGeometryTest {
    private val hexes = (-12..12).flatMap { x -> (-12..12).map { HexCoord.of(x, it) } }

    @Test
    fun `centers and rows agree with HexMath`() {
        for (hex in hexes) {
            val expected = HexMath.hex2WorldCoords(hex)
            assertEquals(expected.x, HexGeometry.centerX(hex), 1e-3f)
            assertEquals(expected.y, HexGeometry.centerY(hex), 1e-3f)
            assertEquals(HexMath.getColumn(hex), HexGeometry.column(hex.x, hex.y))
        }
    }

    @Test
    fun `column and row round trip, matching HexMath`() {
        for (column in -9..9) for (row in -9..9) {
            val hex = HexGeometry.fromColumnRow(column, row)
            assertEquals(column, HexGeometry.column(hex.x, hex.y))
            assertEquals(row, HexGeometry.row(hex.x, hex.y))
            assertEquals(HexMath.getTileCoordsFromColumnRow(column, row), hex)
        }
    }

    @Test
    fun `neighbors are at their clock positions`() {
        for (i in 0 until 6)
            assertEquals(HexMath.getClockPositionToHexcoord((i + 1) * 2), HexCoord.of(HexGeometry.neighborX[i], HexGeometry.neighborY[i]))
    }

    @Test
    fun `nearest finds the closest center`() {
        val random = Random(1)
        repeat(3000) {
            val x = random.nextFloat() * 14 - 7
            val y = random.nextFloat() * 14 - 7
            val expected = hexes.minByOrNull {
                val dx = HexGeometry.centerX(it) - x
                val dy = HexGeometry.centerY(it) - y
                dx * dx + dy * dy
            }
            assertEquals(expected, HexGeometry.nearest(x, y))
        }
    }

    @Test
    fun `wrapping shifts by whole map widths`() {
        for (hex in hexes) {
            val normalized = normalizeWrapped(hex.x, hex.y, 8)
            val columns = HexGeometry.column(hex.x, hex.y) - HexGeometry.column(normalized.x, normalized.y)
            assertEquals(0, Math.floorMod(columns, 8))
            assert(HexGeometry.column(normalized.x, normalized.y) in -4 until 4)
            assertEquals(HexGeometry.centerY(hex), HexGeometry.centerY(normalized), 1e-4f)
        }
    }
}
