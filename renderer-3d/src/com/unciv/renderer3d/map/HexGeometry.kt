package com.unciv.renderer3d.map

import com.unciv.logic.map.HexCoord
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Allocation-light counterpart of [com.unciv.logic.map.HexMath] for per-vertex work. Same convention:
 * hexes have circumradius 1, +x is 10 o'clock, +y is 2 o'clock.
 *
 * "Map plane" coordinates are HexMath's world coordinates (y up/north). In 3D, `X = mapX`, `Z = -mapY`, `Y` = height.
 */
object HexGeometry {
    const val SQRT3 = 1.7320508f
    const val COLUMN_WIDTH = 1.5f

    /** Corners counter-clockwise from 3 o'clock */
    val cornerX = FloatArray(6) { cos(Math.PI * it / 3).toFloat() }
    val cornerY = FloatArray(6) { sin(Math.PI * it / 3).toFloat() }

    /** Neighbor offsets as (hexX, hexY) for clock positions 2, 4, 6, 8, 10, 12 */
    val neighborX = intArrayOf(0, -1, -1, 0, 1, 1)
    val neighborY = intArrayOf(1, 0, -1, -1, 0, 1)

    fun centerX(hexX: Int, hexY: Int) = COLUMN_WIDTH * (hexY - hexX)
    fun centerY(hexX: Int, hexY: Int) = SQRT3 / 2 * (hexX + hexY)
    fun centerX(hex: HexCoord) = centerX(hex.x, hex.y)
    fun centerY(hex: HexCoord) = centerY(hex.x, hex.y)

    fun column(hexX: Int, hexY: Int) = hexY - hexX
    fun row(hexX: Int, hexY: Int) = Math.floorDiv(hexX + hexY, 2)

    fun fromColumnRow(column: Int, row: Int): HexCoord {
        val sum = 2 * row + Math.floorMod(column, 2)
        return HexCoord.of((sum - column) / 2, (sum + column) / 2)
    }

    /** The hex containing a map plane point */
    fun nearest(mapX: Float, mapY: Float): HexCoord {
        val sum = mapY / (SQRT3 / 2)
        val diff = mapX / COLUMN_WIDTH
        val a = (sum - diff) / 2
        val b = -(sum + diff) / 2
        val c = -a - b
        var ra = a.roundToInt()
        var rb = b.roundToInt()
        val rc = c.roundToInt()
        val da = abs(ra - a)
        val db = abs(rb - b)
        val dc = abs(rc - c)
        if (da > db && da > dc) ra = -rb - rc
        else if (db > dc) rb = -ra - rc
        return HexCoord.of(ra, -rb)
    }
}
