package com.unciv.ui.screens.worldscreen.worldmap

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.unciv.UncivGame
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import com.unciv.logic.map.MapShape
import com.unciv.logic.map.TileMap
import com.unciv.ui.components.tilegroups.CityTileGroup
import com.unciv.ui.components.tilegroups.TileGroup
import com.unciv.ui.components.tilegroups.TileGroupMap
import com.unciv.ui.components.tilegroups.TileGroupMapProjection
import com.unciv.ui.components.widgets.UnitIconGroup
import com.unciv.ui.components.widgets.ZoomableScrollPane
import com.unciv.view.CivView
import com.unciv.view.CombatantView
import com.unciv.view.ForeignMapUnitView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 *  Shows the actors of a [TileGroupMap] on top of a 3D landscape.
 *
 *  Used by the [WorldMapHolder] and by the [CityScreen][com.unciv.ui.screens.cityscreen.CityScreen], which only has actors for
 *  the surroundings of the city. The renderer shows the entire landscape in both cases.
 *
 *  The [mapHolder] keeps working in the flat coordinates of the 2D map: its scroll position and scale define the camera, so
 *  everything built on them (minimap, zoom buttons, keyboard panning, restoring the view after next turn) needs no changes.
 *  Only drawing and hit detection differ:
 *  - Borders, highlights and arrows are left to the renderer, see [WorldMapOverlays3D].
 *  - Roads and other flat things are drawn lying on the ground, by giving the batch a perspective matrix.
 *  - Units are up to the renderer too, see [UnitOnMap3D]. Those it has no model for are 2D images.
 *  - Such images and icons are drawn upright at the projected position of their tile.
 *  - Actors that receive input (city buttons, move buttons) are wrapped in an [Anchor], which is moved
 *    so that regular Scene2D hit detection finds them where they are drawn.
 */
internal class WorldMapProjection3D(
    private val mapHolder: ZoomableScrollPane,
    private val tileMap: TileMap,
    private val renderer: WorldMapRenderer3D,
    private val tileGroupMap: TileGroupMap<out TileGroup>,
    /** The first one must be where [HexMath.hex2WorldCoords] says, others may be in another copy of a wrapping map */
    tileGroups: Collection<TileGroup>,
    /** Where the selected units are */
    getUnitPositions: () -> Collection<HexCoord>
) : TileGroupMapProjection {

    /** Has its position and scale managed by [WorldMapProjection3D]. Children use the same coordinates as in 2D. */
    class Anchor(val tileGroup: TileGroup) : Group() {
        init { touchable = Touchable.childrenOnly }
    }

    /** Center of the hex image within a [TileGroup] */
    private val centerX = tileGroups.first().run { hexagonImagePosition.first + hexagonImageOriginX }
    private val centerY = tileGroups.first().run { hexagonImagePosition.second + hexagonImageOriginY }
    /** Center of hex (0,0) in the coordinates of [tileGroupMap] */
    private val originX = tileGroups.first().run { x + centerX - HexMath.hex2WorldCoords(tileView.position()).x * HEX_RADIUS }
    private val originY = tileGroups.first().run { y + centerY - HexMath.hex2WorldCoords(tileView.position()).y * HEX_RADIUS }

    private inner class ProjectedTile(val group: TileGroup) {
        val position = group.tileView.position()
        /** Ground plane coordinates of the center */
        val worldX = (group.x + centerX - originX) / HEX_RADIUS
        val worldY = (group.y + centerY - originY) / HEX_RADIUS
        private val isWonder = group.tileView.naturalWonder != null
        /** Without borders, highlights and arrows, see [WorldMapOverlays3D] */
        val lyingLayers = listOf(group.layerTerrain.takeIf { !isWonder }, group.layerFeatures, group.layerMisc, group.layerOverlay)
        val uprightLayers = listOfNotNull(group.layerTerrain.takeIf { isWonder }, group.layerResource, group.layerImprovement,
            group.layerYield, group.layerUnitArt, group.layerUnitFlag)
        var isVisible = false
        /** Offset to the copy nearest to the camera on wrapping maps */
        var shiftX = 0f
        var height = 0f
        /** In a [CityTileGroup] this is a button and not just information */
        val citizenIcon get() = if (group is CityTileGroup) group.layerMisc.workedIcon else null
        /** Projection of the center in stage coordinates */
        val onStage = Vector2()
    }

    /** From the farthest to the nearest, so these get drawn last. See [sortTiles]. */
    private var tiles = tileGroups.map { ProjectedTile(it) }.sortedByDescending { it.worldY }
    private var sortedForYaw = 0f
    /** Moving to another copy of a wrapping map makes a difference, too */
    private var isSorted = true
    private val tilesByGroup = tiles.associateBy { it.group }
    private val tilesByPosition = tiles.associateBy { it.position }

    private val wrapWidth = if (!tileMap.mapParameters.worldWrap) 0f
        else if (mapHolder.continuousScrollingX) tileGroupMap.width / HEX_RADIUS
        else getWrapWidth(tileMap)

    /** A unit flag floats so far above its tile that it may cover another one, but clicking it should still mean the unit */
    private class PlacedFlag(val actor: Actor, val tile: ProjectedTile, x: Float, y: Float, radius: Float) : MapLabels.Flag(x, y, radius)
    private val placedFlags = ArrayList<PlacedFlag>()
    private class DrawnFlag(val tile: ProjectedTile, val x: Float, val y: Float, val radius: Float)
    private val drawnFlags = ArrayList<DrawnFlag>()

    private val overlays = WorldMapOverlays3D(renderer, tileGroups, getUnitPositions)
    private val overlayAnchors = ArrayList<Anchor>()
    /** Before the first update there is nothing we may show */
    private var hasMap = false
    private var uprightScale = 1f
    /** How far icons of resources that have models are reduced, from 0 to 1 when zoomed in */
    private var iconReduction = 0f

    private val point = Vector3()
    private val savedProjection = Matrix4()
    private val savedTransform = Matrix4()
    private val matrix = Matrix4()

    fun updateMap(civView: CivView) = guarded {
        renderer.updateMap(tileMap, civView)
        overlays.invalidate()
        hasMap = true
    }

    /** A problem with 3D must never keep anyone from playing */
    private inline fun guarded(action: () -> Unit) {
        try {
            action()
        } catch (ex: Exception) {
            hasMap = false
            WorldMapRenderer3D.abandon(renderer, ex)
        }
    }

    //region Sounds and animations

    fun getMovementSound(unit: ForeignMapUnitView) = renderer.getMovementSound(unit)
    fun getImpactSound(attacker: CombatantView, defender: CombatantView) = renderer.getImpactSound(attacker, defender)

    fun prepareAttack() = guarded { renderer.prepareAttack() }

    fun startAttack(attacker: CombatantView, defender: CombatantView): Float {
        var delay = 0f
        if (hasMap) guarded { delay = renderer.startAttack(attacker, defender) }
        return delay
    }

    /** In seconds. Slower than in 2D, where a unit is just an icon. */
    fun getMovementDuration(tiles: Int) = min(0.4f + 0.25f * tiles, 1.5f)

    //endregion
    //region Camera

    fun getScaleRange(stageHeight: Float): ClosedFloatingPointRange<Float> {
        val range = renderer.getScaleRange(stageHeight)
        return range.start / HEX_RADIUS..range.endInclusive / HEX_RADIUS
    }

    /** Distances on screen get shorter towards the horizon, this is the factor at the center of the view */
    fun getVerticalForeshortening(): Float {
        val x = cameraX()
        val y = cameraY()
        val forwardX = -sin(yaw) / 2
        val forwardY = cos(yaw) / 2
        val length = project(x + forwardX, y + forwardY, 0f).y - project(x - forwardX, y - forwardY, 0f).y
        return (length / (mapHolder.scaleY * HEX_RADIUS)).coerceIn(0.2f, 1f)
    }

    /** What dragging the ground on the screen means for the flat map */
    fun toMapDirection(deltaX: Float, deltaY: Float): Vector2 {
        val away = deltaY / getVerticalForeshortening()
        return Vector2(deltaX * cos(yaw) - away * sin(yaw), deltaX * sin(yaw) + away * cos(yaw))
    }

    private val yaw get() = WorldMapRenderer3D.yaw

    /** Turns the camera around what it looks at, counterclockwise for positive [radians] */
    fun rotateBy(radians: Float, smoothly: Boolean = false) {
        WorldMapRenderer3D.targetYaw += radians
        if (!smoothly) WorldMapRenderer3D.yaw = WorldMapRenderer3D.targetYaw
        onRotated()
    }

    /** To the next multiple of [STEPS_PER_TURN], so a few steps always lead back to north */
    fun rotateStep(direction: Int) {
        val step = 2 * PI.toFloat() / STEPS_PER_TURN
        rotateBy((round(WorldMapRenderer3D.targetYaw / step) + direction) * step - WorldMapRenderer3D.targetYaw, true)
    }

    /** North up again, the shorter way */
    fun resetRotation() {
        val turn = 2 * PI.toFloat()
        WorldMapRenderer3D.yaw -= round(yaw / turn) * turn
        WorldMapRenderer3D.targetYaw = 0f
        onRotated()
    }

    private fun updateRotation() {
        val target = WorldMapRenderer3D.targetYaw
        if (yaw == target) return
        // There may have been a long time without any frames before
        val blend = 1 - exp(-min(Gdx.graphics.deltaTime, 1 / 30f) * 10)
        WorldMapRenderer3D.yaw = if (abs(target - yaw) < 0.002f) target else yaw + (target - yaw) * blend
        onRotated()
    }

    private fun onRotated() {
        mapHolder.onViewportChanged()
        Gdx.graphics.requestRendering()
    }

    private fun sortTiles() {
        if (abs(yaw - sortedForYaw) >= 0.02f) isSorted = false
        if (isSorted) return
        isSorted = true
        sortedForYaw = yaw
        val forwardX = -sin(yaw)
        val forwardY = cos(yaw)
        tiles = tiles.sortedByDescending { (it.worldX + it.shiftX) * forwardX + it.worldY * forwardY }
    }

    private fun cameraX() = (mapHolder.visualScrollX - originX) / HEX_RADIUS
    private fun cameraY() = (mapHolder.maxY - mapHolder.visualScrollY - originY) / HEX_RADIUS

    /** What the camera looks at, on the ground plane */
    fun getCameraPosition() = Vector2(cameraX(), cameraY())

    /** The scroll position for the camera to be there, or at the same place in another copy of a wrapping map */
    fun getScrollPosition(camera: Vector2): Vector2 {
        val centerWorldX = (tileGroupMap.width / 2 - originX) / HEX_RADIUS
        val x = if (wrapWidth == 0f) camera.x else camera.x + round((centerWorldX - camera.x) / wrapWidth) * wrapWidth
        return Vector2(x * HEX_RADIUS + originX, mapHolder.maxY - camera.y * HEX_RADIUS - originY)
    }

    /** Unprojects a stage point onto the y=0 ground plane at the given [scale] (exact under changing perspective pitch). */
    fun unprojectGroundAt(stageX: Float, stageY: Float, scale: Float): Vector2? {
        if (!hasMap) return null
        val stage = mapHolder.stage ?: return null
        if (stage.width <= 0f || stage.height <= 0f) return null
        var hit: Vector2? = null
        guarded {
            renderer.setCamera(cameraX(), cameraY(), scale * HEX_RADIUS, yaw, stage.width, stage.height)
            val inv = Matrix4(renderer.viewProjection).inv()
            val ndcX = stageX / stage.width * 2f - 1f
            val ndcY = stageY / stage.height * 2f - 1f
            val near = Vector3(ndcX, ndcY, -1f).prj(inv)
            val far = Vector3(ndcX, ndcY, 1f).prj(inv)
            val dy = far.y - near.y
            if (abs(dy) >= 1e-5f) {
                val t = -near.y / dy
                if (t > 0f) hit = Vector2(near.x + (far.x - near.x) * t, -(near.z + (far.z - near.z) * t))
            }
        }
        return hit
    }

    /** Draws the landscape. Must happen before the scroll pane enables clipping. */
    fun drawLandscape(batch: Batch) {
        if (!hasMap) return
        val stage = mapHolder.stage
        updateRotation()
        batch.end()
        guarded {
            renderer.setCamera(cameraX(), cameraY(), mapHolder.scaleX * HEX_RADIUS, yaw, stage.width, stage.height)
            renderer.setUnits(collectUnits())
            if (WorldMapRenderer3D.setShownBy(this)) overlays.invalidate()
            overlays.update()
            renderer.render()
        }
        stage.viewport.apply()
        batch.begin()
        if (hasMap) projectTiles()
    }

    private fun getShiftX(worldX: Float) = if (wrapWidth == 0f) 0f else round((cameraX() - worldX) / wrapWidth) * wrapWidth

    private fun collectUnits(): List<UnitOnMap3D> {
        val units = ArrayList<UnitOnMap3D>()
        fun collect(actor: Actor) {
            if (actor !is Group || !actor.isVisible) return
            for (unit in actor.children) {
                if (unit !is UnitOnMap3D || !unit.isVisible) continue
                unit.worldX = (actor.x + centerX - originX) / HEX_RADIUS
                unit.worldX += getShiftX(unit.worldX)
                unit.worldY = (actor.y + centerY - originY) / HEX_RADIUS
                unit.attackX = unit.x / HEX_RADIUS
                unit.attackY = unit.y / HEX_RADIUS
                units += unit
            }
        }
        for (tile in tiles) tile.group.layerUnitArt.forEachOwnedActor(::collect)
        // Moving ones
        for (actor in tileGroupMap.children) if (actor !is Anchor && !tileGroupMap.isMapLayer(actor)) collect(actor)
        return units
    }

    private fun projectTiles() {
        val stage = mapHolder.stage
        // Icons should grow less than the landscape when zooming in, there's more than enough space
        uprightScale = max(MIN_UPRIGHT_SCALE, sqrt(mapHolder.scaleX))
        val scales = getScaleRange(stage.height)
        val closeness = ln(mapHolder.scaleX / scales.start) / ln(scales.endInclusive / scales.start)
        iconReduction = if (UncivGame.Current.settings.showResourceOverlay3D) 0f else ((closeness - 0.22f) / 0.2f).coerceIn(0f, 1f)
        val margin = HEX_RADIUS * mapHolder.scaleX * 2
        for (tile in tiles) {
            val shiftX = getShiftX(tile.worldX)
            if (shiftX != tile.shiftX) isSorted = false
            tile.shiftX = shiftX
            project(tile.worldX + tile.shiftX, tile.worldY, 0f)
            tile.isVisible = abs(point.z) <= 1f && point.x in -margin..stage.width + margin && point.y in -margin..stage.height + margin
            if (!tile.isVisible) continue
            tile.height = renderer.getHeight(tile.position)
            project(tile.worldX + tile.shiftX, tile.worldY, tile.height)
            tile.onStage.set(point.x, point.y)
        }
        sortTiles()
    }

    /** Projects to stage coordinates, returning [point]. Its z is beyond 1 if there is no valid projection. */
    private fun project(worldX: Float, worldY: Float, height: Float): Vector3 {
        val m = renderer.viewProjection.`val`
        val w = m[Matrix4.M30] * worldX + m[Matrix4.M31] * height - m[Matrix4.M32] * worldY + m[Matrix4.M33]
        if (w <= 0f) return point.set(0f, 0f, 2f)
        point.set(worldX, height, -worldY).prj(renderer.viewProjection)
        point.x = (point.x + 1) / 2 * mapHolder.stage.width
        point.y = (point.y + 1) / 2 * mapHolder.stage.height
        return point
    }

    /** Where a point given relative to [tileGroup] is on the stage */
    fun toStageCoordinates(tileGroup: TileGroup, local: Vector2): Vector2 {
        val tile = tilesByGroup[tileGroup]
        if (tile == null || !tile.isVisible) return local.set(-FAR_AWAY, -FAR_AWAY)
        return local.sub(centerX, centerY).scl(uprightScale).add(tile.onStage)
    }

    //endregion
    //region Drawing

    override fun draw(batch: Batch, parentAlpha: Float) {
        if (!hasMap) return
        savedProjection.set(batch.projectionMatrix)
        savedTransform.set(batch.transformMatrix)
        drawLyingLayers(batch, parentAlpha)
        placeCityButtons()
        batch.projectionMatrix = savedProjection
        batch.transformMatrix = matrix.setToScaling(uprightScale, uprightScale, 1f)
        drawUpright(batch, parentAlpha)
        batch.transformMatrix = savedTransform
        drawAnchors(batch, parentAlpha)
    }

    private fun drawLyingLayers(batch: Batch, parentAlpha: Float) {
        batch.projectionMatrix = renderer.viewProjection
        // Every matrix change costs a draw call, so collect tiles that can share one
        val tilesByShift = tiles.filter { it.isVisible }.groupBy { it.shiftX }
        for (layerIndex in tiles.first().lyingLayers.indices) {
            for ((shiftX, shiftedTiles) in tilesByShift) {
                var matrixHeight = Float.NaN
                for (tile in shiftedTiles) tile.lyingLayers[layerIndex]?.forEachOwnedActor {
                    // There are too many of the others to give each its own height
                    val height = if (tile.lyingLayers[layerIndex] === tile.group.layerOverlay) tile.height + OVERLAY_LIFT else LYING_HEIGHT
                    if (!it.isVisible || tile.group.layerOverlay.isHighlight(it) || tile.group.layerMisc.isShownBy3D(it)) return@forEachOwnedActor
                    if (it === tile.citizenIcon) return@forEachOwnedActor
                    if (height != matrixHeight) batch.transformMatrix = getGroundMatrix(shiftX, height)
                    matrixHeight = height
                    it.draw(batch, parentAlpha)
                }
            }
        }
    }

    /** From the coordinates of [tileGroupMap] to a horizontal plane in 3D */
    private fun getGroundMatrix(shiftX: Float, height: Float) = matrix.idt().apply {
        `val`[Matrix4.M00] = 1 / HEX_RADIUS
        `val`[Matrix4.M03] = shiftX - originX / HEX_RADIUS
        `val`[Matrix4.M11] = 0f
        `val`[Matrix4.M13] = height
        `val`[Matrix4.M21] = -1 / HEX_RADIUS
        `val`[Matrix4.M23] = originY / HEX_RADIUS
    }

    private fun isReduced(tile: ProjectedTile): Boolean {
        val view = tile.group.tileView
        return iconReduction > 0f && !view.isCityCenter() && view.naturalWonder == null && view.resource?.let { renderer.hasResourceModel(it) } == true
    }

    /** Icons that only have to tell what the model next to them is */
    private fun drawReducedIcons(batch: Batch, parentAlpha: Float) {
        if (iconReduction == 0f) return
        val size = 1 - 0.42f * iconReduction
        val alpha = parentAlpha * (1 - 0.38f * iconReduction)
        batch.transformMatrix = matrix.setToScaling(uprightScale * size, uprightScale * size, 1f)
        for (tile in tiles) if (tile.isVisible && isReduced(tile)) tile.group.layerResource.forEachOwnedActor {
            // Keeps its distance from the center of the tile
            val x = tile.onStage.x + (it.x + it.width / 2 - tile.group.x - centerX) * uprightScale
            val y = tile.onStage.y + (it.y + it.height / 2 - tile.group.y - centerY) * uprightScale
            drawAt(it, x / (uprightScale * size) - it.width / 2, y / (uprightScale * size) - it.height / 2, batch, alpha)
        }
        batch.transformMatrix = matrix.setToScaling(uprightScale, uprightScale, 1f)
    }

    private fun drawUpright(batch: Batch, parentAlpha: Float) {
        drawnFlags.clear()
        drawReducedIcons(batch, parentAlpha)
        for (tile in tiles) {
            if (!tile.isVisible) continue
            for (layer in tile.uprightLayers) {
                // The city is there as a model already
                if (layer === tile.group.layerImprovement && tile.group.tileView.isCityCenter()) continue
                if (layer === tile.group.layerUnitFlag) continue // After all others
                if (layer === tile.group.layerResource && isReduced(tile)) continue
                layer.forEachOwnedActor { drawUpright(it, tile, batch, parentAlpha) }
            }
            tile.citizenIcon?.let { drawUpright(it, tile, batch, parentAlpha) }
        }
        placedFlags.clear()
        for (tile in tiles) if (tile.isVisible) tile.group.layerUnitFlag.forEachOwnedActor { placeFlag(it, tile, batch, parentAlpha) }
        MapLabels.spread(placedFlags, cityButtons)
        for (flag in placedFlags) {
            drawnFlags += DrawnFlag(flag.tile, flag.x, flag.y, flag.radius)
            drawAt(flag.actor, flag.x / uprightScale - flag.actor.width / 2, (flag.y - flag.radius) / uprightScale, batch, parentAlpha)
        }
        // Whatever was added to the map directly - moving units and effects
        for (actor in tileGroupMap.children) {
            if (actor is Anchor || tileGroupMap.isMapLayer(actor)) continue
            val worldX = (actor.x + centerX - originX) / HEX_RADIUS
            val worldY = (actor.y + centerY - originY) / HEX_RADIUS
            val hex = HexMath.roundHexCoords(HexMath.world2HexCoords(Vector2(worldX, worldY)))
            val nearest = tilesByPosition[HexCoord.of(hex.x.toInt(), hex.y.toInt())] ?: continue
            if (!nearest.isVisible) continue
            project(worldX + nearest.shiftX, worldY, nearest.height)
            drawAt(actor, point.x / uprightScale - centerX, point.y / uprightScale - centerY, batch, parentAlpha)
        }
    }

    private fun drawUpright(actor: Actor, tile: ProjectedTile, batch: Batch, parentAlpha: Float) = drawAt(actor,
        actor.x - tile.group.x + tile.onStage.x / uprightScale - centerX,
        actor.y - tile.group.y + tile.onStage.y / uprightScale - centerY, batch, parentAlpha)

    private fun placeFlag(flag: Actor, tile: ProjectedTile, batch: Batch, parentAlpha: Float) {
        if (!flag.isVisible) return
        val unit = (flag as? UnitIconGroup)?.unitView
        val model = unit?.let { tile.group.layerUnitArt.getSpriteSlot(it)?.model3D }
        if (model == null) {
            project(tile.worldX + tile.shiftX, tile.worldY, tile.height + FLAG_HEIGHT)
        } else {
            project(tile.worldX + tile.shiftX + model.spot.x, tile.worldY + model.spot.y, tile.height + FLAG_HEIGHT * model.spot.scale)
        }
        val radius = flag.height / 2 * uprightScale
        placedFlags += PlacedFlag(flag, tile, point.x, point.y + radius, radius)
    }

    /** Moving the actor instead of the batch allows drawing all of them in one go */
    private fun drawAt(actor: Actor, x: Float, y: Float, batch: Batch, parentAlpha: Float) {
        if (!actor.isVisible) return
        val oldX = actor.x
        val oldY = actor.y
        actor.setPosition(x, y)
        actor.draw(batch, parentAlpha)
        actor.setPosition(oldX, oldY)
    }

    //endregion
    //region Interactive actors

    /** Shows [actor], which is positioned as in 2D, at the projected position of [tileGroup]
     *  @return What to [remove][Actor.remove] to get rid of it */
    fun addAnchored(tileGroup: TileGroup, actor: Actor): Actor {
        val anchor = Anchor(tileGroup)
        anchor.addActor(actor)
        overlayAnchors += anchor
        tileGroupMap.addActor(anchor)
        return anchor
    }

    /** What they cover, which flags have to avoid */
    private val cityButtons = ArrayList<Rectangle>()

    private fun placeCityButtons() {
        cityButtons.clear()
        for (tile in tiles) {
            val layer = tile.group.layerCityButton
            val anchor = layer.anchor ?: continue
            if (tile.isVisible) {
                // The button hovers above the city, or lies below it when moved down
                val target = projectToVector(tile, 0f, CITY_BUTTON_HEIGHT)
                    .lerp(projectToVector(tile, -CITY_BUTTON_DISTANCE, 0f), layer.getMovedDownFraction())
                place(anchor, target, 0f)
                val bounds = Rectangle()
                if (anchor.isVisible && layer.getButtonBounds(bounds)) cityButtons += bounds
            } else anchor.setPosition(-FAR_AWAY, -FAR_AWAY)
        }
    }

    private fun drawAnchors(batch: Batch, parentAlpha: Float) {
        for (tile in tiles) if (tile.isVisible) tile.group.layerCityButton.anchor?.let { if (it.isVisible) it.draw(batch, parentAlpha) }
        overlayAnchors.removeAll { it.parent == null }
        for (anchor in overlayAnchors) {
            val tile = tilesByGroup[anchor.tileGroup] ?: continue
            if (tile.isVisible) {
                place(anchor, tile.onStage, centerY)
                anchor.draw(batch, parentAlpha)
            } else anchor.setPosition(-FAR_AWAY, -FAR_AWAY)
        }
    }

    /** @param offsetY Away from the camera */
    private fun projectToVector(tile: ProjectedTile, offsetY: Float, lift: Float) =
        project(tile.worldX + tile.shiftX - offsetY * sin(yaw), tile.worldY + offsetY * cos(yaw), tile.height + lift).let { Vector2(it.x, it.y) }

    /** Puts the point of the tile that is horizontally centered and at [referenceY] at [onStage] */
    private fun place(anchor: Anchor, onStage: Vector2, referenceY: Float) {
        val target = tileGroupMap.stageToLocalCoordinates(Vector2(onStage))
        val scale = uprightScale / mapHolder.scaleX
        anchor.setScale(scale)
        anchor.setPosition(target.x - (anchor.tileGroup.x + centerX) * scale, target.y - (anchor.tileGroup.y + referenceY) * scale)
    }

    override fun hit(x: Float, y: Float, touchable: Boolean): Actor? {
        if (!hasMap) return null
        val stage = mapHolder.stage ?: return null
        val local = Vector2()
        fun hitAnchor(anchor: Anchor) = anchor.hit(anchor.parentToLocalCoordinates(local.set(x, y)).x, local.y, touchable)
        for (anchor in overlayAnchors.asReversed()) if (anchor.parent != null) hitAnchor(anchor)?.let { return it }
        for (tile in tiles.asReversed()) tile.group.layerCityButton.anchor?.let { hitAnchor(it) }?.let { return it }

        val onStage = tileGroupMap.localToStageCoordinates(local.set(x, y))
        for (tile in tiles.asReversed()) {
            val icon = tile.citizenIcon ?: continue
            if (!tile.isVisible || !icon.isTouchable) continue
            val dx = onStage.x - tile.onStage.x - (icon.x + icon.width / 2 - tile.group.x - centerX) * uprightScale
            val dy = onStage.y - tile.onStage.y - (icon.y + icon.height / 2 - tile.group.y - centerY) * uprightScale
            if (Vector2.len(dx, dy) < icon.width / 2 * uprightScale) return icon
        }
        val hex = renderer.pick(onStage.x / stage.width * 2 - 1, onStage.y / stage.height * 2 - 1)
        val tile = hex?.let { tileMap.getIfTileExistsOrNull(it.x, it.y) }?.let { tilesByPosition[it.position] }
        // Whichever has its center closer, or a flag could make it impossible to click the tile behind it
        val tileDistance = tile?.onStage?.dst(onStage) ?: Float.MAX_VALUE
        val flag = drawnFlags.lastOrNull { Vector2.dst(it.x, it.y, onStage.x, onStage.y) < min(it.radius, tileDistance) }
        return (flag?.tile ?: tile)?.group
    }

    //endregion

    private companion object {
        /** Distance from the center of a hex to its corners in a [TileGroupMap] */
        const val HEX_RADIUS = 0.8f * TileGroupMap.groupSize
        const val MIN_UPRIGHT_SCALE = 0.8f
        const val STEPS_PER_TURN = 8
        /** Slightly above flat land. The same for hills, as roads of neighboring tiles would not fit together otherwise. */
        const val LYING_HEIGHT = 0.18f
        /** Above the heads of riders */
        const val FLAG_HEIGHT = 0.42f
        const val OVERLAY_LIFT = 0.04f
        const val CITY_BUTTON_HEIGHT = 0.5f
        const val CITY_BUTTON_DISTANCE = 0.75f
        /** Out of reach for any pointer */
        const val FAR_AWAY = 1e6f

        fun getWrapWidth(tileMap: TileMap): Float {
            val size = tileMap.mapParameters.mapSize
            val radius = if (tileMap.mapParameters.shape == MapShape.rectangular) size.width / 2 else size.radius
            return abs(HexMath.hex2WorldCoords(HexCoord.of(radius, -radius)).x)
        }
    }
}
