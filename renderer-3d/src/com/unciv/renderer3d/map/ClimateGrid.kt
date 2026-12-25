package com.unciv.renderer3d.map

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * How warm, humid and cold the surroundings of every point of the map are, for the color of the light and haze.
 * Blurred, so it changes over some tiles. Unexplored ones count as temperate, which tells nothing about them.
 *
 * @property pixels RGBA, one byte each: warm, humid, cold, unused. Rows go up the map plane.
 * @property x,y Map plane position of the lower left corner
 * @property wraps Whether the left and right end meet
 */
class ClimateGrid(val pixels: ByteArray, val columns: Int, val rows: Int, val x: Float, val y: Float, val width: Float, val height: Float, val wraps: Boolean) {
    fun get(atX: Float, atY: Float, channel: Int): Float {
        var column = floor((atX - x) / width * columns).toInt()
        val row = floor((atY - y) / height * rows).toInt()
        if (wraps) column = Math.floorMod(column, columns)
        if (column !in 0 until columns || row !in 0 until rows) return 0f
        return (pixels[(row * columns + column) * 4 + channel].toInt() and 0xFF) / 255f
    }

    companion object {
        /** Aimed size of a pixel, as hexes are 1.7 apart */
        private const val CELL = 0.85f
        /** Pixels to each side, applied twice */
        private const val BLUR = 2
        private const val MARGIN = 5f

        private fun warm(tile: RenderTile) = if (tile.biome == Biome.Desert && tile.feature != Feature.FloodPlains) 1f else if (tile.biome == Biome.Plains) 0.2f else 0f
        private fun humid(tile: RenderTile) = if (tile.vegetation == Vegetation.Jungle) 1f else if (tile.feature == Feature.Marsh) 0.6f else 0f
        private fun cold(tile: RenderTile) = if (tile.biome == Biome.Snow) 1f else if (tile.biome == Biome.Tundra) 0.55f else 0f

        /** Whatever makes a difference to [of] */
        fun hash(map: RenderMap): Int {
            var sum = map.wrapColumns + 1
            for (hex in map.explored) {
                val tile = map.get(hex.x, hex.y) ?: continue
                // In any order
                sum += (hex.x * 73856093 xor hex.y * 19349663) * 31 + ((hex.x * 7919 + hex.y) or 1) * (1 + tile.biome.ordinal * 4 + tile.vegetation.ordinal + tile.feature.ordinal * 64)
            }
            return sum
        }

        /** @return `null` for an empty map */
        fun of(map: RenderMap): ClimateGrid? {
            if (map.explored.isEmpty()) return null
            val wraps = map.wrapColumns > 0
            var left = Float.MAX_VALUE; var right = -Float.MAX_VALUE; var bottom = Float.MAX_VALUE; var top = -Float.MAX_VALUE
            for (hex in map.explored) {
                val centerX = HexGeometry.centerX(hex)
                val centerY = HexGeometry.centerY(hex)
                left = min(left, centerX - MARGIN); right = max(right, centerX + MARGIN)
                bottom = min(bottom, centerY - MARGIN); top = max(top, centerY + MARGIN)
            }
            if (wraps) { left = 0f; right = map.wrapColumns * HexGeometry.COLUMN_WIDTH }
            val columns = ceil((right - left) / CELL).toInt()
            val rows = ceil((top - bottom) / CELL).toInt()
            val stepX = (right - left) / columns
            val stepY = (top - bottom) / rows
            val channels = Array(3) { FloatArray(columns * rows) }
            for (row in 0 until rows) for (column in 0 until columns) {
                val hex = HexGeometry.nearest(left + (column + 0.5f) * stepX, bottom + (row + 0.5f) * stepY)
                val tile = map.get(hex.x, hex.y) ?: continue
                val i = row * columns + column
                channels[0][i] = warm(tile)
                channels[1][i] = humid(tile)
                channels[2][i] = cold(tile)
            }
            val pixels = ByteArray(columns * rows * 4)
            for ((c, channel) in channels.withIndex()) {
                repeat(2) {
                    blur(channel, columns, rows, 1, columns, wraps)
                    blur(channel, rows, columns, columns, 1, false)
                }
                for (i in channel.indices) pixels[i * 4 + c] = (channel[i].coerceIn(0f, 1f) * 255).toInt().toByte()
            }
            return ClimateGrid(pixels, columns, rows, left, bottom, right - left, top - bottom, wraps)
        }

        /** Averages along lines of [length] values that are [step] apart */
        private fun blur(values: FloatArray, length: Int, lines: Int, step: Int, lineStep: Int, wraps: Boolean) {
            val line = FloatArray(length)
            for (n in 0 until lines) {
                for (i in 0 until length) line[i] = values[n * lineStep + i * step]
                for (i in 0 until length) {
                    var sum = 0f
                    for (d in -BLUR..BLUR) sum += line[if (wraps) Math.floorMod(i + d, length) else (i + d).coerceIn(0, length - 1)]
                    values[n * lineStep + i * step] = sum / (2 * BLUR + 1)
                }
            }
        }
    }
}
