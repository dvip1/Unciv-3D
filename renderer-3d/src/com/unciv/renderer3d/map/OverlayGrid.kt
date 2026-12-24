package com.unciv.renderer3d.map

import com.badlogic.gdx.graphics.Color
import com.unciv.logic.map.HexCoord
import com.unciv.ui.screens.worldscreen.worldmap.TileOverlay3D
import kotlin.math.roundToInt

/**
 * What overlay.glsl reads: an RGBA texture of [columns] x ([rows] * [LAYERS]), covering just the marked tiles.
 *
 * The layers of a tile are
 * - outer border color, and a bit for each edge with a border + [AREA] + [MARKER] if there are such
 * - inner border color
 * - area color, and a bit for each edge of the whole area
 * - marker color, and how much of the ground it covers
 */
class OverlayGrid private constructor(val firstColumn: Int, val firstRow: Int, val columns: Int, val rows: Int, val wrapColumns: Int) {
    val pixels = ByteArray(columns * rows * LAYERS * 4)

    private fun offset(column: Int, row: Int, layer: Int) = (((row - firstRow) * LAYERS + layer) * columns + column - firstColumn) * 4

    private fun put(hex: HexCoord, layer: Int, color: Color, alpha: Int) {
        val at = offset(HexGeometry.column(hex.x, hex.y), HexGeometry.row(hex.x, hex.y), layer)
        fun byte(value: Float) = (value.coerceIn(0f, 1f) * 255).roundToInt().toByte()
        pixels[at] = byte(color.r)
        pixels[at + 1] = byte(color.g)
        pixels[at + 2] = byte(color.b)
        pixels[at + 3] = alpha.toByte()
    }

    /** Alpha channel, 0 outside of the grid. Coordinates get wrapped. */
    fun alpha(hexX: Int, hexY: Int, layer: Int): Int {
        val hex = normalizeWrapped(hexX, hexY, wrapColumns)
        val column = HexGeometry.column(hex.x, hex.y)
        val row = HexGeometry.row(hex.x, hex.y)
        if (column !in firstColumn until firstColumn + columns || row !in firstRow until firstRow + rows) return 0
        return pixels[offset(column, row, layer) + 3].toInt() and 0xFF
    }

    companion object {
        const val LAYERS = 4
        const val EDGES = 63
        const val AREA = 64
        const val MARKER = 128
        val EMPTY = OverlayGrid(0, 0, 0, 0, 0)
        /** White would neither be visible on snow nor look different from the selected tile */
        private val MOVEMENT = Color(0.50f, 0.88f, 1f, 1f)

        /** Borders are only shown on tiles that [map] knows. Units may be able to move to others, so highlights are not limited to these. */
        fun of(overlays: List<TileOverlay3D>, map: RenderMap): OverlayGrid {
            val tiles = HashMap<HexCoord, TileOverlay3D>()
            for (overlay in overlays) {
                val hex = normalizeWrapped(overlay.position.x, overlay.position.y, map.wrapColumns)
                val hasBorder = overlay.borderEdges != 0 && map.get(hex.x, hex.y) != null
                if (hasBorder || overlay.areaColor != null || overlay.markerColor != null || overlay.joinsArea)
                    tiles[hex] = if (hasBorder) overlay else overlay.copy(borderEdges = 0, borderOuterColor = null, borderInnerColor = null)
            }
            if (tiles.isEmpty()) return EMPTY
            val columns = tiles.keys.map { HexGeometry.column(it.x, it.y) }
            val rows = tiles.keys.map { HexGeometry.row(it.x, it.y) }
            val firstColumn = columns.minOrNull()!!
            val firstRow = rows.minOrNull()!!
            val grid = OverlayGrid(firstColumn, firstRow, columns.maxOrNull()!! - firstColumn + 1, rows.maxOrNull()!! - firstRow + 1, map.wrapColumns)

            fun neighbor(hex: HexCoord, i: Int) =
                tiles[normalizeWrapped(hex.x + HexGeometry.neighborX[i], hex.y + HexGeometry.neighborY[i], map.wrapColumns)]
            fun areaColor(hex: HexCoord, overlay: TileOverlay3D?): Color? {
                if (overlay == null || overlay.areaColor != null) return overlay?.areaColor
                if (!overlay.joinsArea) return null
                return (0 until 6).firstNotNullOfOrNull { neighbor(hex, it)?.areaColor }
            }

            for ((hex, overlay) in tiles) {
                val area = areaColor(hex, overlay)
                val marker = overlay.markerColor
                grid.put(hex, 0, overlay.borderOuterColor ?: Color.WHITE,
                    overlay.borderEdges or (if (area != null) AREA else 0) or (if (marker != null) MARKER else 0))
                if (overlay.borderEdges != 0) grid.put(hex, 1, overlay.borderInnerColor ?: Color.BLACK, 255)
                if (area != null) {
                    var edges = 0
                    for (i in 0 until 6) {
                        val other = normalizeWrapped(hex.x + HexGeometry.neighborX[i], hex.y + HexGeometry.neighborY[i], map.wrapColumns)
                        if (areaColor(other, tiles[other])?.isSameAs(area) != true) edges = edges or (1 shl i)
                    }
                    grid.put(hex, 2, if (area.isWhite()) MOVEMENT else area, edges)
                }
                // At least 1, as there is an outline in any case
                if (marker != null) grid.put(hex, 3, marker, if (marker.isWhite()) 1 else (marker.a * 0.6f * 255).roundToInt().coerceIn(1, 255))
            }
            return grid
        }

        private fun Color.isWhite() = r > 0.95f && g > 0.95f && b > 0.95f
        private fun Color.isSameAs(other: Color) = r == other.r && g == other.g && b == other.b
    }
}
