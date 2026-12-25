package com.unciv.ui.screens.cityscreen

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Vector2
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import com.unciv.logic.map.TileMap
import com.unciv.ui.screens.basescreen.UncivStage
import com.unciv.ui.components.tilegroups.CityTileGroup
import com.unciv.ui.components.tilegroups.TileGroupMap
import com.unciv.ui.components.widgets.ZoomableScrollPane
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapHolder
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapProjection3D
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapRenderer3D
import kotlin.math.pow

class CityMapHolder : ZoomableScrollPane(20f, 20f) {

    /** Only if the map is shown in 3D */
    internal var projection3D: WorldMapProjection3D? = null
        private set

    init {
        setupZoomPanListeners()
    }

    private fun setupZoomPanListeners() {

        fun setActHit() {
            val isEnabled = !isZooming() && !isPanning
            (stage as UncivStage).performPointerEnterExitEvents = isEnabled
            val tileGroupMap = actor as TileGroupMap<*>
            tileGroupMap.shouldAct = isEnabled
            tileGroupMap.shouldHit = isEnabled
        }

        onPanStartListener = { setActHit() }
        onPanStopListener = { setActHit() }
        onZoomStartListener = { setActHit() }
        onZoomStopListener = { setActHit() }
    }

    //region 3D

    /** To be called once the [tileGroupMap] is in place.
     *  @param tileGroups must begin with that of the city */
    internal fun show3D(renderer: WorldMapRenderer3D, tileMap: TileMap, tileGroupMap: TileGroupMap<CityTileGroup>, tileGroups: List<CityTileGroup>, stageHeight: Float) {
        val projection = WorldMapProjection3D(this, tileMap, renderer, tileGroupMap, tileGroups) { emptyList<HexCoord>() }
        projection3D = projection
        cityPosition = HexMath.hex2WorldCoords(tileGroups.first().tileView.position())
        tileGroupMap.projection = projection
        val range = projection.getScaleRange(stageHeight)
        minZoom = range.start
        maxZoom = range.endInclusive
    }

    private var cityPosition = Vector2()

    /** Close enough to see the city, and far enough for all tiles it can work */
    private fun getUsualZoom() = minZoom.pow(1 - USUAL_CLOSENESS) * maxZoom.pow(USUAL_CLOSENESS)

    /** Moves the camera from where [previous] has it to the city, or shows the city right away if that's too far */
    internal fun arriveFrom(previous: ZoomableScrollPane?) {
        val from = when (previous) {
            is WorldMapHolder -> previous.projection3D
            is CityMapHolder -> previous.projection3D
            else -> null
        }?.getCameraPosition()
        val usualZoom = if (previous is CityMapHolder) previous.scaleX else getUsualZoom()
        val projection = projection3D!!
        val target = projection.getScrollPosition(cityPosition)
        val start = from?.let { projection.getScrollPosition(it) }
        if (previous == null || start == null || start.x !in 0f..maxX || start.y !in 0f..maxY) {
            zoom(usualZoom)
            scrollTo(target.x, target.y, true)
            return
        }
        // Changing the zoom does not change the scroll position, see there
        zoom(previous.scaleX)
        scrollTo(start.x, start.y, true)
        scrollTo(target.x, target.y)
        zoomTo(usualZoom)
    }

    override fun toMapDirection(deltaX: Float, deltaY: Float) =
        projection3D?.toMapDirection(deltaX, deltaY) ?: super.toMapDirection(deltaX, deltaY)

    override fun dragged(deltaX: Float, deltaY: Float, button: Int) {
        val projection3D = projection3D
        if (projection3D == null || button != Input.Buttons.MIDDLE) return super.dragged(deltaX, deltaY, button)
        projection3D.rotateBy(deltaX * WorldMapHolder.ROTATION_PER_PIXEL * scaleX)
    }

    override fun restrictX(deltaX: Float) = super.restrictX(deltaX).let { if (projection3D == null) it else it.coerceIn(0f, maxX) }
    override fun restrictY(deltaY: Float) = super.restrictY(deltaY).let { if (projection3D == null) it else it.coerceIn(0f, maxY) }

    override fun draw(batch: Batch?, parentAlpha: Float) {
        projection3D?.drawLandscape(batch!!)
        super.draw(batch, parentAlpha)
    }

    //endregion

    private companion object {
        const val USUAL_CLOSENESS = 0.62f
    }
}
