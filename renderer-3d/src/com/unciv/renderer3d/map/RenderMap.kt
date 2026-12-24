package com.unciv.renderer3d.map

import com.unciv.logic.map.HexCoord

enum class Biome { Grass, Plains, Desert, Tundra, Snow, Coast, Ocean, Lake;
    val isWater get() = this >= Coast
}
enum class Relief { Flat, Hill, Mountain }
enum class Vegetation { None, Forest, Jungle }

/**
 * Everything the renderer may know about one tile.
 * Instances exist only for tiles the player has explored, see [RenderMap.get].
 */
data class RenderTile(
    val biome: Biome,
    val relief: Relief = Relief.Flat,
    val vegetation: Vegetation = Vegetation.None,
    val hasBottomRightRiver: Boolean = false,
    val hasBottomRiver: Boolean = false,
    val hasBottomLeftRiver: Boolean = false,
    /** Currently observed; `false` means explored but under fog of war */
    val visible: Boolean = true,
    val settlement: Boolean = false,
    /** Atlas region of a visible unit's icon */
    val unitIcon: String? = null,
)

/**
 * The renderer's only source of map data.
 *
 * Implementations must return `null` both for unexplored tiles and for coordinates outside the map, so that nothing derived
 * from it - terrain, normals, shadows, mesh extents - can depend on information hidden from the player.
 */
interface RenderMap {
    /** [hexX]/[hexY] may be any coordinate, implementations of wrapping maps normalize it */
    fun get(hexX: Int, hexY: Int): RenderTile?
    /** Canonical coordinates of all explored tiles */
    val explored: Collection<HexCoord>
    /** Number of columns after which the map repeats horizontally, or 0. Always even, as in Unciv. */
    val wrapColumns: Int
}

/** Shifts by whole map widths into columns `-wrap/2 until wrap/2` */
fun normalizeWrapped(hexX: Int, hexY: Int, wrapColumns: Int): HexCoord {
    if (wrapColumns == 0) return HexCoord.of(hexX, hexY)
    val half = wrapColumns / 2
    // One map width is `half` steps along each of the opposing axes, which keeps x + y, thus the height on screen
    val shift = Math.floorDiv(HexGeometry.column(hexX, hexY) + half, wrapColumns) * half
    return HexCoord.of(hexX + shift, hexY - shift)
}
