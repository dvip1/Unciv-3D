package com.unciv.ui.screens.worldscreen.worldmap

import com.badlogic.gdx.graphics.Color
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import com.unciv.ui.components.MapArrowType
import com.unciv.ui.components.MiscArrowTypes
import com.unciv.ui.components.TintedMapArrow
import com.unciv.ui.components.UnitMovementMemoryType
import com.unciv.ui.components.tilegroups.TileGroup

/** Markings on the ground of one tile. Must not be changed after creation. */
data class TileOverlay3D(
    val position: HexCoord,
    /** Bit n is set for borders towards the neighbor at clock position 2 * (n + 1) */
    val borderEdges: Int = 0,
    val borderOuterColor: Color? = null,
    val borderInnerColor: Color? = null,
    /** Part of a larger area, e.g. where a unit can move to */
    val areaColor: Color? = null,
    /** Emphasis on this very tile, e.g. as it is selected or can be attacked. Alpha is significant. */
    val markerColor: Color? = null,
    /** Not part of an area itself, but should not look like a hole in one. For the unit whose range it is. */
    val joinsArea: Boolean = false
)

/** Coordinates are those of [HexMath.hex2WorldCoords]. On wrapping maps, the target may be beyond the edge. */
data class MapArrow3D(val fromX: Float, val fromY: Float, val toX: Float, val toY: Float, val color: Color)

/**
 *  Tells a [WorldMapRenderer3D] about everything that the 2D map would draw flat onto the ground.
 *
 *  Reads the state of the tile layers instead of being told by those who change them, thus shows exactly what 2D would.
 */
internal class WorldMapOverlays3D(private val renderer: WorldMapRenderer3D, private val tileGroups: Collection<TileGroup>,
                                  /** Where the selected units are */ private val getUnitPositions: () -> Collection<HexCoord>) {
    private var lastState: Long? = null

    /** The renderer may have dropped what it had */
    fun invalidate() { lastState = null }

    /** Meant to be called each frame, does next to nothing without changes */
    fun update() {
        val unitPositions = getUnitPositions()
        var state = unitPositions.hashCode().toLong()
        for (group in tileGroups) {
            state = state * 31 + group.layerBorders.shownEdges
            if (group.layerBorders.shownEdges != 0) state = state.mix(group.layerBorders.outerColor).mix(group.layerBorders.innerColor)
            state = state.mix(group.layerMisc.shownTerrainOverlay).mix(getMarker(group))
            if (group.layerMisc.arrows3D.isNotEmpty()) for (arrow in group.layerMisc.arrows3D) state = state * 31 + arrow.hashCode()
        }
        if (state == lastState) return
        lastState = state
        renderer.setOverlays(tileGroups.mapNotNull { getOverlay(it, unitPositions) }, tileGroups.flatMap { getArrows(it) })
    }

    private fun getMarker(group: TileGroup) = group.layerOverlay.shownHighlight ?: group.layerMisc.shownHexOutline

    private fun Long.mix(color: Color?) = this * 31 + if (color == null) 7 else Color.rgba8888(color).toLong()

    private fun getOverlay(group: TileGroup, unitPositions: Collection<HexCoord>): TileOverlay3D? {
        val edges = group.layerBorders.shownEdges
        val area = group.layerMisc.shownTerrainOverlay
        val marker = getMarker(group)
        val hasUnit = group.tileView.position() in unitPositions
        if (edges == 0 && area == null && marker == null && !hasUnit) return null
        return TileOverlay3D(group.tileView.position(), edges, group.layerBorders.outerColor?.cpy(), group.layerBorders.innerColor?.cpy(),
            area?.cpy(), marker?.cpy(), hasUnit)
    }

    private fun getArrows(group: TileGroup): List<MapArrow3D> {
        if (group.layerMisc.arrows3D.isEmpty()) return emptyList()
        val from = HexMath.hex2WorldCoords(group.tileView.position())
        return group.layerMisc.arrows3D.map { (target, type) -> MapArrow3D(from.x, from.y, from.x + target.x, from.y + target.y, getColor(type)) }
    }

    /** As in the images used in 2D */
    private fun getColor(type: MapArrowType): Color = when (type) {
        UnitMovementMemoryType.UnitMoved -> Color(0.35f, 0.5f, 1f, 1f)
        UnitMovementMemoryType.UnitAttacked, MiscArrowTypes.UnitHasAttacked -> Color(1f, 0.12f, 0f, 1f)
        UnitMovementMemoryType.UnitWithdrew -> Color(0f, 1f, 0.47f, 1f)
        is TintedMapArrow -> type.color.cpy()
        else -> Color.WHITE.cpy()
    }
}
