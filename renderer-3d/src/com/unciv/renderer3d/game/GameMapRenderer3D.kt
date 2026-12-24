package com.unciv.renderer3d.game

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.math.collision.Ray
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.TileMap
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.OverlayGrid
import com.unciv.renderer3d.map.normalizeWrapped
import com.unciv.renderer3d.render.MapRenderer3D
import com.unciv.renderer3d.render.ShaderLibrary
import com.unciv.renderer3d.render.StrategyCamera
import com.unciv.renderer3d.terrain.ChunkData
import com.unciv.renderer3d.terrain.ChunkKey
import com.unciv.renderer3d.terrain.TerrainField
import com.unciv.renderer3d.units.PlacedUnit
import com.unciv.renderer3d.units.UnitModel
import com.unciv.ui.screens.worldscreen.worldmap.UnitOnMap3D
import com.unciv.ui.screens.worldscreen.worldmap.MapArrow3D
import com.unciv.ui.screens.worldscreen.worldmap.TileOverlay3D
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapRenderer3D
import com.unciv.view.CivView
import com.unciv.view.ForeignMapUnitView
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/** Shows a running game using [MapRenderer3D] */
class GameMapRenderer3D : WorldMapRenderer3D {
    private val shaders = ShaderLibrary()
    private val renderer = MapRenderer3D(shaders)
    private val camera get() = renderer.camera

    private val workerCount = (Runtime.getRuntime().availableProcessors() / 3).coerceIn(1, 3)
    private val executor = Executors.newFixedThreadPool(workerCount) { task ->
        Thread(task, "Map3D").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }
    private val scheduler = ChunkScheduler(object : ChunkTarget {
        override fun clear(wrapColumns: Int) = renderer.reset(wrapColumns)
        override fun put(key: Any, parts: List<ChunkData>) = renderer.putChunk(key, parts)
        override fun remove(key: Any) = renderer.removeChunk(key)
    }, executor, workerCount * 2) { Gdx.graphics.requestRendering() }

    /** Which game is seen through whose eyes */
    private var identity: String? = null
    private var snapshot = MapSnapshot.EMPTY

    /** For heights and picking on the GL thread. Lags behind [snapshot], as it takes a while to create. */
    private var field: TerrainField? = null
    private val nextField = AtomicReference<Pair<MapSnapshot, TerrainField>?>()
    private val heights = HashMap<HexCoord, Float>()
    private var placedUnits = emptyList<PlacedUnit>()
    private var arrows = emptyList<MapArrow3D>()

    override fun updateMap(tileMap: TileMap, civView: CivView) {
        val civ = civView.getCiv()
        val newIdentity = "${civ.gameInfo.gameId}/${civ.civID}/${civView.spectatorMode}"
        val newSnapshot = MapSnapshot.of(tileMap, civView)
        if (newIdentity != identity || newSnapshot.wrapColumns != snapshot.wrapColumns) {
            identity = newIdentity
            scheduler.clear(newSnapshot.wrapColumns)
            field = null
            heights.clear()
            placedUnits = emptyList()
            renderer.units.reset()
            arrows = emptyList()
            renderer.overlays.set(OverlayGrid.EMPTY)
            renderer.overlays.setArrows(emptyList(), ::getSurface)
        } else if (newSnapshot.hasSameContent(snapshot)) return
        snapshot = newSnapshot
        scheduler.setMap(newSnapshot)
        executor.execute {
            nextField.set(newSnapshot to TerrainField(newSnapshot))
            Gdx.graphics.requestRendering()
        }
    }

    override fun setOverlays(tiles: List<TileOverlay3D>, arrows: List<MapArrow3D>) {
        renderer.overlays.set(OverlayGrid.of(tiles, snapshot))
        this.arrows = arrows
        renderer.overlays.setArrows(arrows, ::getSurface)
    }

    private fun getSurface(x: Float, y: Float) = field?.let { max(it.height(x, y), TerrainField.WATER_LEVEL) } ?: DEFAULT_HEIGHT

    override fun getScaleRange(viewHeight: Float) = getScale(1f, viewHeight)..getScale(0f, viewHeight)

    private fun getScale(zoom: Float, viewHeight: Float) =
        viewHeight / (2 * StrategyCamera.distance(zoom) * tan(Math.toRadians(camera.fieldOfView / 2.0)).toFloat())

    override fun setCamera(worldX: Float, worldY: Float, scale: Float, viewWidth: Float, viewHeight: Float) {
        camera.viewportWidth = Gdx.graphics.backBufferWidth.toFloat()
        camera.viewportHeight = Gdx.graphics.backBufferHeight.toFloat()
        camera.jump(worldX, worldY, getZoom(scale, viewHeight))
        camera.update(0f)
    }

    /** Inverse of [getScale], which decreases with zoom */
    private fun getZoom(scale: Float, viewHeight: Float): Float {
        var low = 0f
        var high = 1f
        repeat(20) {
            val middle = (low + high) / 2
            if (getScale(middle, viewHeight) > scale) low = middle else high = middle
        }
        return (low + high) / 2
    }

    override val viewProjection: Matrix4 get() = camera.combined

    override fun getUnitModel(unit: ForeignMapUnitView, has2DImage: Boolean): String? = when {
        unit.isEmbarked() -> if (unit.civ().getEra().eraNumber >= FIRST_MODERN_ERA) UnitModel.ModernTransport else UnitModel.Transport
        has2DImage -> UnitModel.of(unit.name)
        else -> UnitModel.similarTo(unit.getBaseUnit())
    }?.name

    override fun setUnits(units: List<UnitOnMap3D>) {
        placedUnits = units.map { unit ->
            // White is the usual tint of images, and red what they get when hit
            val flash = (1 - (unit.color.g + unit.color.b) / 2).coerceIn(0f, 1f)
            PlacedUnit(unit.id, UnitModel.valueOf(unit.model), unit.worldX, unit.worldY, unit.attackX * LUNGE, unit.attackY * LUNGE,
                unit.health, unit.outerColor, unit.innerColor, flash, unit.spot)
        }
    }

    override fun render() {
        nextField.getAndSet(null)?.let { (fieldSnapshot, newField) ->
            if (fieldSnapshot === snapshot) {
                field = newField
                heights.clear()
                renderer.overlays.setArrows(arrows, ::getSurface)
            }
        }
        scheduler.update(UPLOAD_BUDGET_NANOS, ::getDistance)
        // Without continuous rendering there may have been a long pause
        val delta = min(Gdx.graphics.deltaTime, 0.05f)
        renderer.update(delta)
        val currentField = field
        renderer.units.update(placedUnits, delta) { x, y -> currentField?.height(x, y) ?: DEFAULT_HEIGHT }
        renderer.render(null, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
        if (scheduler.isBusy || renderer.units.isAnimating) Gdx.graphics.requestRendering()
    }

    private fun getDistance(key: ChunkKey): Float {
        val center = HexGeometry.fromColumnRow(key.x * ChunkKey.SIZE + ChunkKey.SIZE / 2, key.y * ChunkKey.SIZE + ChunkKey.SIZE / 2)
        var dx = abs(HexGeometry.centerX(center) - camera.targetX)
        val dy = HexGeometry.centerY(center) - camera.targetY
        if (snapshot.wrapColumns > 0) {
            val width = snapshot.wrapColumns * HexGeometry.COLUMN_WIDTH
            dx = abs(dx % width).let { min(it, width - it) }
        }
        return dx * dx + dy * dy
    }

    override fun hasModel(name: String) = MapSnapshot.isShown(name)

    override fun getHeight(position: HexCoord): Float {
        val field = field ?: return DEFAULT_HEIGHT
        return heights.getOrPut(normalizeWrapped(position.x, position.y, snapshot.wrapColumns)) {
            val x = HexGeometry.centerX(position)
            val y = HexGeometry.centerY(position)
            var sum = field.height(x, y)
            for (i in 0 until 6) sum += field.height(x + HexGeometry.cornerX[i] * 0.5f, y + HexGeometry.cornerY[i] * 0.5f)
            max(sum / 7, TerrainField.WATER_LEVEL)
        }
    }

    override fun pick(deviceX: Float, deviceY: Float): HexCoord? {
        val near = Vector3(deviceX, deviceY, -1f).prj(camera.invProjectionView)
        val direction = Vector3(deviceX, deviceY, 1f).prj(camera.invProjectionView).sub(near).nor()
        val field = field
        val (x, y) = if (field != null) camera.pick(Ray(near, direction), field) ?: return null
        else {
            if (direction.y >= -1e-3f) return null
            val distance = (DEFAULT_HEIGHT - near.y) / direction.y
            near.x + direction.x * distance to -(near.z + direction.z * distance)
        }
        // Unciv's own coordinates differ for some tiles, but getIfTileExistsOrNull finds them - if we are at most one map width off
        return HexGeometry.nearest(x, y).let { normalizeWrapped(it.x, it.y, snapshot.wrapColumns) }
    }

    override fun dispose() {
        executor.shutdownNow()
        renderer.dispose()
        shaders.dispose()
    }

    private companion object {
        const val DEFAULT_HEIGHT = 0.14f
        /** Attacking units move farther than their 2D images */
        const val LUNGE = 2.5f
        /** Industrial */
        const val FIRST_MODERN_ERA = 4
        const val UPLOAD_BUDGET_NANOS = 4_000_000L
    }
}
