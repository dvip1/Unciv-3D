package com.unciv.renderer3d.game

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.math.collision.Ray
import com.unciv.UncivGame
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.TileMap
import com.unciv.models.UncivSound
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.OverlayGrid
import com.unciv.renderer3d.map.normalizeWrapped
import com.unciv.renderer3d.render.MapRenderer3D
import com.unciv.renderer3d.render.QualitySettings
import com.unciv.renderer3d.render.ShaderLibrary
import com.unciv.renderer3d.render.StrategyCamera
import com.unciv.renderer3d.terrain.ChunkData
import com.unciv.renderer3d.terrain.ChunkKey
import com.unciv.renderer3d.terrain.Scenery
import com.unciv.renderer3d.terrain.TerrainField
import com.unciv.renderer3d.units.Fight
import com.unciv.renderer3d.units.PlacedUnit
import com.unciv.renderer3d.units.UnitModel
import com.unciv.renderer3d.units.Weapon
import com.unciv.ui.screens.worldscreen.worldmap.UnitOnMap3D
import com.unciv.ui.screens.worldscreen.worldmap.MapArrow3D
import com.unciv.ui.screens.worldscreen.worldmap.TileOverlay3D
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapRenderer3D
import com.unciv.view.CivView
import com.unciv.view.CombatantView
import com.unciv.view.ForeignMapUnitView
import com.unciv.view.MapUnitCombatantView
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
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

    private val timer = ScheduledThreadPoolExecutor(1) { task -> Thread(task, "Map3D frames").apply { isDaemon = true } }.apply { removeOnCancelPolicy = true }
    private val pacer = FramePacer({ nanos, action -> timer.schedule(action, nanos, TimeUnit.NANOSECONDS) }) { Gdx.graphics.requestRendering() }

    /** Which game is seen through whose eyes */
    private var identity: String? = null
    private var snapshot = MapSnapshot.EMPTY

    /** For heights and picking on the GL thread. Lags behind [snapshot], as it takes a while to create. */
    private var field: TerrainField? = null
    private val nextField = BackgroundField(executor) { Gdx.graphics.requestRendering() }
    private val heights = HashMap<HexCoord, Float>()
    private var placedUnits = emptyList<PlacedUnit>()
    private var arrows = emptyList<MapArrow3D>()

    /** What [updateSounds] has seen last */
    private var heardSnapshot: MapSnapshot? = null
    private var heardX = 0f
    private var heardY = 0f
    private var heardZoom = 0f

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
            doomed.clear()
            doomedFor.clear()
            heldFrames = 0
            renderer.units.reset()
            renderer.atmosphere.clear()
            arrows = emptyList()
            renderer.overlays.set(OverlayGrid.EMPTY)
            renderer.overlays.setArrows(emptyList(), ::getSurface)
        } else if (newSnapshot.hasSameContent(snapshot)) return
        snapshot = newSnapshot
        scheduler.setMap(newSnapshot)
        renderer.setClimate(newSnapshot)
        nextField.request(newSnapshot)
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

    override fun setCamera(worldX: Float, worldY: Float, scale: Float, yaw: Float, viewWidth: Float, viewHeight: Float) {
        camera.viewportWidth = Gdx.graphics.backBufferWidth.toFloat()
        camera.viewportHeight = Gdx.graphics.backBufferHeight.toFloat()
        camera.jump(worldX, worldY, getZoom(scale, viewHeight), yaw)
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

    override fun getMovementSound(unit: ForeignMapUnitView) = getUnitModel(unit, false)?.let { chooseSound(UnitModel.valueOf(it).movementSound) }

    private var lastTake = ""

    private fun chooseSound(name: String): UncivSound {
        lastTake = Soundscape.chooseTake(name, lastTake)
        return UncivSound(lastTake)
    }

    override fun getImpactSound(attacker: CombatantView, defender: CombatantView): UncivSound? {
        if (attacker !is MapUnitCombatantView) return null
        val weapon = getUnitModel(attacker.getUnitView(), false)?.let { UnitModel.valueOf(it).weapon } ?: Weapon.None
        val name = when {
            weapon == Weapon.Bow -> "impactArrows"
            weapon > Weapon.Bow && weapon != Weapon.Gun -> if (defender.getTile().isWater) "impactSplash" else "impactBlast"
            defender.isDefeated() && !defender.isCity() && defender.getTile().isLand -> "impactFall"
            else -> return null
        }
        return chooseSound(name)
    }

    /** While positive, the frames for which units stay as they are, because the results of an attack are not to be seen yet */
    private var heldFrames = 0
    /** Units that are gone already, but fall only when they get hit */
    private val doomed = ArrayList<PlacedUnit>()
    private val doomedFor = ArrayList<Float>()

    override fun prepareAttack() {
        heldFrames = MAX_HELD_FRAMES
        Gdx.graphics.requestRendering()
    }

    override fun startAttack(attacker: CombatantView, defender: CombatantView): Float {
        heldFrames = 0
        fun find(combatant: CombatantView) = (combatant as? MapUnitCombatantView)?.let { view -> placedUnits.firstOrNull { it.id == view.getUnitView().id } }
        val attackingUnit = find(attacker)
        val defendingUnit = find(defender)
        // On maps that wrap around there may be several copies, the units tell which one we are looking at
        fun shift(x: Float): Float {
            if (snapshot.wrapColumns == 0) return x
            val width = snapshot.wrapColumns * HexGeometry.COLUMN_WIDTH
            return x + Math.round((camera.targetX - x) / width) * width
        }
        val from = attacker.getTile().position()
        val to = defender.getTile().position()
        val x = shift(HexGeometry.centerX(from))
        val y = HexGeometry.centerY(from)
        var targetX = shift(HexGeometry.centerX(to)) - x
        val targetY = HexGeometry.centerY(to) - y
        if (snapshot.wrapColumns > 0) {
            val width = snapshot.wrapColumns * HexGeometry.COLUMN_WIDTH
            targetX -= Math.round(targetX / width) * width
        }
        val pace = if (UncivGame.Current.settings.fastCombat3D) Fight.FAST else 1f
        val fight: Fight
        if (attacker is MapUnitCombatantView) {
            val weapon = attackingUnit?.model?.weapon ?: Weapon.None
            fight = Fight(weapon, (attackingUnit?.x ?: x) - x, (attackingUnit?.y ?: y) - y, targetX, targetY, pace)
            // Without a model it may be an aircraft, or not to be seen
            if (attackingUnit == null) return 0f
            renderer.units.attack(attackingUnit.id, fight)
        } else {
            // Shots must not tell where an unknown city is
            val style = snapshot.get(from.x, from.y)?.city?.style ?: return 0f
            fight = Fight(if (style >= CityStyle.Renaissance) Weapon.Cannon else Weapon.Bow, 0f, 0f, targetX, targetY, pace)
            renderer.units.bombard(fight, x, y, getHeight(from) + 0.35f)
        }
        for ((combatant, unit) in listOf(attacker to attackingUnit, defender to defendingUnit)) if (unit != null) {
            renderer.units.hitAfter(unit.id, fight.hitAt)
            if (!combatant.isDefeated()) continue
            // Stays where it was. An attacker's position is relative to the tile it attacks from.
            doomed += if (unit === attackingUnit) PlacedUnit(unit.id, unit.model, x, y, 0f, 0f, unit.health, unit.first, unit.second, 0f, unit.spot) else unit
            doomedFor += fight.hitAt
        }
        return max(0f, fight.hitAt - Fight.MIN_WINDUP)
    }

    override fun setUnits(units: List<UnitOnMap3D>) {
        if (heldFrames > 0) {
            heldFrames--
            return
        }
        placedUnits = units.map { unit ->
            // White is the usual tint of images, and red what they get when hit
            val flash = (1 - (unit.color.g + unit.color.b) / 2).coerceIn(0f, 1f)
            PlacedUnit(unit.id, UnitModel.valueOf(unit.model), unit.worldX, unit.worldY, unit.attackX * LUNGE, unit.attackY * LUNGE,
                unit.health, unit.outerColor, unit.innerColor, flash, unit.spot, unit.isWorking)
        }
    }

    /** Nobody looks at a window that is minimized, and rarely at one in the background. Getting back the focus causes a frame by itself. */
    private fun isWatched() = (Gdx.graphics as? Lwjgl3Graphics)?.window?.let { it.isFocused && !it.isIconified } ?: true

    override fun render() {
        val start = System.nanoTime()
        renderer.quality = QualitySettings.of(UncivGame.Current.settings.worldMap3DQuality)
        nextField.poll(snapshot)?.let {
            field = it
            heights.clear()
            renderer.units.forgetGround()
            renderer.overlays.setArrows(arrows, ::getSurface)
        }
        scheduler.update(UPLOAD_BUDGET_NANOS, ::getDistance)
        // Without continuous rendering there may have been a long pause
        // At most as much as for Scene2D, so its part of an attack stays in step with ours
        val delta = min(Gdx.graphics.deltaTime, 1 / 30f)
        val isAnimated = UncivGame.Current.settings.animateWorldMap3D
        // Its frames are farther apart
        val idleDelta = if (isAnimated) min(Gdx.graphics.deltaTime, MAX_IDLE_DELTA) else delta
        renderer.update(delta, idleDelta)
        for (i in doomed.indices.reversed()) {
            doomedFor[i] -= delta
            // The last time it is passed on, all of its figures fall
            if (doomedFor[i] <= 0 && doomed[i].health > 0) doomed[i] = doomed[i].copy(health = 0)
            else if (doomedFor[i] < -0.2f) { doomed.removeAt(i); doomedFor.removeAt(i) }
        }
        renderer.units.idleTime = if (isAnimated) renderer.units.idleTime + idleDelta else 0f
        val currentField = field
        renderer.units.update(if (doomed.isEmpty()) placedUnits else placedUnits.filter { unit -> doomed.none { it.id == unit.id } } + doomed, delta, renderer::isInSight) { x, y -> currentField?.height(x, y) ?: DEFAULT_HEIGHT }
        if (isAnimated) renderer.atmosphere.update(idleDelta, snapshot, camera.targetX, camera.targetY, camera.targetZoom, ::getSurface)
        else renderer.atmosphere.clear()
        updateSounds()
        renderer.render(null, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
        if (scheduler.isBusy || renderer.isAnimating || heldFrames > 0) {
            pacer.stop()
            Gdx.graphics.requestRendering()
        } else if (isAnimated && isWatched()) pacer.next(System.nanoTime() - start)
        else pacer.stop()
    }

    /** Only when something has changed, as frames are frequent and sounds are not */
    private fun updateSounds() {
        val zoom = camera.targetZoom
        if (snapshot === heardSnapshot && abs(camera.targetX - heardX) + abs(camera.targetY - heardY) < 0.3f && abs(zoom - heardZoom) < 0.03f) return
        heardSnapshot = snapshot
        heardX = camera.targetX
        heardY = camera.targetY
        heardZoom = zoom
        UncivGame.Current.musicController.worldAmbience.setLevels(Soundscape.of(snapshot, heardX, heardY, zoom))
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
    override fun hasResourceModel(name: String) = Scenery.hasModel(name)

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
        timer.shutdownNow()
        UncivGame.Current.musicController.worldAmbience.setLevels(emptyMap())
        renderer.dispose()
        shaders.dispose()
    }

    private companion object {
        const val MAX_IDLE_DELTA = 0.1f
        const val DEFAULT_HEIGHT = 0.14f
        /** Attacking units move farther than their 2D images */
        const val LUNGE = 2.5f
        /** Enough to get from an attack to its animation, but short should there be none */
        const val MAX_HELD_FRAMES = 6
        /** Industrial */
        const val FIRST_MODERN_ERA = 4
        const val UPLOAD_BUDGET_NANOS = 4_000_000L
    }
}
