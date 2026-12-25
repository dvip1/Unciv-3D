package com.unciv.renderer3d.units

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Mesh
import com.badlogic.gdx.graphics.VertexAttribute
import com.badlogic.gdx.graphics.VertexAttributes.Usage
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.Disposable
import com.unciv.renderer3d.render.ModelLibrary
import com.unciv.renderer3d.terrain.TerrainField
import com.unciv.ui.screens.worldscreen.worldmap.UnitOnMap3D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A unit in the current frame, in map plane coordinates */
class PlacedUnit(
    /** Remembers the direction it faces */
    val id: Int,
    val model: UnitModel,
    /** While moving this is between tiles */
    val x: Float, val y: Float,
    /** Added while lunging at an enemy, which it then faces */
    val lungeX: Float = 0f, val lungeY: Float = 0f,
    val health: Int = 100,
    val first: Color, val second: Color,
    /** 0 to 1, for having been hit */
    val flash: Float = 0f,
    val spot: UnitOnMap3D.Spot = UnitOnMap3D.Spot.Center,
    /** Swinging a tool */
    val isWorking: Boolean = false
) {
    fun copy(health: Int) = PlacedUnit(id, model, x, y, 0f, 0f, health, first, second, 0f, spot)
}

/**
 * Draws all units, whose models may move each frame. Everything is instanced by model, and collected anew whenever something has changed.
 */
class UnitLayer(private val effects: BattleEffects? = null) : Disposable {
    /** What has to change smoothly although the game does not */
    private class State(var x: Float, var y: Float, var angle: Float, var dx: Float, var dy: Float) {
        var phase = 0f
        var stride = 0f
        var lastSeen = 0L
        var fight: Fight? = null
        /** Until when a wound is not to be seen yet, by [clock] */
        var hitAt = -1f
        /** Figures standing, crew not included */
        var shown = -1
        /** Way since dust was raised last */
        var way = 0f
        /** Where shots leave from, while fighting */
        val muzzles = ArrayList<Vector3>()
        /** When each of the [muzzles] fires, in seconds after the first */
        val delays = ArrayList<Float>()
        /** Of the last step, for figures that lag behind */
        var directionX = 0f
        var directionY = 0f
        /** Where figures stand, and how high the ground is there. Finding that out takes much longer than looking whether it is still the same place. */
        val ground = FloatArray(MAX_FIGURES * 3) { Float.NaN }
    }

    /** Someone who has fallen, or something that sinks */
    private class Fallen(val model: String, val values: FloatArray, val random: Float) {
        /** Not everybody falls at once */
        var time = -0.32f * random
    }

    private val fallen = ArrayList<Fallen>()
    private var clock = 0f
    /** Seconds of idle movement. These need another frame all the time, so whoever draws decides whether there are any. */
    var idleTime = 0f

    private class Batch(val mesh: Mesh, val triangles: Int, val capacity: Int, val motion: UnitMotion) { var count = 0 }

    private val states = HashMap<Int, State>()
    private val batches = HashMap<String, Batch>()
    private val instances = HashMap<String, Instances>()
    private var frame = 0L
    private var lastContent = 0
    private var isUploaded = true

    /** Whether units still turn or walk, so another frame is needed */
    var isAnimating = false
        private set
    /** Figures and vehicles that are falling or sinking */
    val fallenCount get() = fallen.size
    /** Whether the last [update] changed anything, and thus shadows */
    var hasChanged = false
        private set
    /** For profiling */
    var triangles = 0L
        private set

    private class Instances {
        var items = FloatArray(16 * FLOATS)
        var size = 0
        fun add(value: Float) {
            if (size == items.size) items = items.copyOf(size * 2)
            items[size++] = value
        }
    }

    /** Pairs of map plane coordinates where units stand */
    val positions = ArrayList<Float>()

    /** After the ground has changed */
    fun forgetGround() { for (state in states.values) state.ground.fill(Float.NaN) }

    fun reset() {
        states.clear()
        fallen.clear()
        bombardments.clear()
    }

    /** Makes a unit attack. Its positions passed to [update] have to be those after the attack from now on. */
    fun attack(id: Int, fight: Fight) {
        val state = states[id] ?: return
        state.fight = fight
        state.hitAt = clock + fight.hitAt
    }

    /** Leaves a unit unharmed for some more seconds. If its health is lower then, some of its figures fall. */
    fun hitAfter(id: Int, seconds: Float) { states[id]?.hitAt = clock + seconds }

    /** An attack by something that is no unit, from [x],[y] on the map plane */
    fun bombard(fight: Fight, x: Float, y: Float, height: Float) {
        bombardments += Bombardment(fight, x, y, List(4) { Vector3(x + (it % 2 - 0.5f) * 0.3f, height, -y + (it / 2 - 0.5f) * 0.2f) })
    }

    private class Bombardment(val fight: Fight, val x: Float, val y: Float, val muzzles: List<Vector3>) { val delays = muzzles.indices.map { it * 0.07f } }
    private val bombardments = ArrayList<Bombardment>()

    /** Fires and hits when it is time */
    private fun advance(fight: Fight, muzzles: List<Vector3>, delays: List<Float>, x: Float, y: Float, delta: Float, height: (Float, Float) -> Float) {
        val before = fight.time
        fight.time += delta
        isAnimating = true
        val effects = effects ?: return
        fun passes(moment: Float) = before < moment && fight.time >= moment
        val fires = passes(fight.strikeAt)
        val hits = passes(fight.hitAt)
        if (!fires && !hits) return
        val targetX = x + fight.targetX
        val targetY = y + fight.targetY
        val ground = height(targetX, targetY)
        val target = Vector3(targetX, max(ground, TerrainField.WATER_LEVEL) + if (fight.weapon == Weapon.Torpedo) 0f else 0.05f, -targetY)
        if (fires) effects.fire(fight.weapon, muzzles, delays, target, fight.hitAt - fight.strikeAt)
        if (hits) effects.hit(fight.weapon, target, ground < TerrainField.WATER_LEVEL)
    }

    /** @param height of the ground at a point of the map plane
     *  @param isInSight Whether a unit at some point could be seen, or its shadow. Others are not drawn, but still move. */
    fun update(units: List<PlacedUnit>, delta: Float, isInSight: (Float, Float) -> Boolean = { _, _ -> true }, height: (Float, Float) -> Float) {
        frame++
        clock += delta
        isAnimating = false
        positions.clear()
        for (list in instances.values) list.size = 0
        for (unit in units) place(unit, delta, isInSight, height)
        states.values.removeAll { it.lastSeen < frame }
        for (one in bombardments) advance(one.fight, one.muzzles, one.delays, one.x, one.y, delta, height)
        bombardments.removeAll { it.fight.isOver }
        for (one in fallen) {
            one.time += delta
            // Falls within half a second, lies for a moment, sinks into the ground
            one.values[FALL] = if (one.time < 0) 0f else if (one.time < 1.3f) min(1f, one.time / 0.5f) else 1 + (one.time - 1.3f)
            val list = instances.getOrPut(one.model) { Instances() }
            for (value in one.values) list.add(value)
        }
        fallen.removeAll { it.time > 2.1f }
        if (fallen.isNotEmpty()) isAnimating = true

        var content = 0
        for ((model, list) in instances) {
            content = content * 31 + model.hashCode() + list.size
            for (i in 0 until list.size) content = content * 31 + list.items[i].toRawBits()
        }
        hasChanged = content != lastContent
        lastContent = content
        if (hasChanged) isUploaded = false
    }

    private fun place(unit: PlacedUnit, delta: Float, isInSight: (Float, Float) -> Boolean, height: (Float, Float) -> Float) {
        val model = unit.model
        val spot = unit.spot
        val isNew = unit.id !in states
        val state = states.getOrPut(unit.id) { State(unit.x, unit.y, getRestAngle(unit), spot.x, spot.y) }
        state.lastSeen = frame

        state.fight?.let {
            advance(it, state.muzzles, state.delays, unit.x, unit.y, delta, height)
            if (it.isOver) state.fight = null
        }
        val fight = state.fight
        val unitX = unit.x + (fight?.offsetX ?: 0f)
        val unitY = unit.y + (fight?.offsetY ?: 0f)
        val movedX = unitX - state.x
        val movedY = unitY - state.y
        val moved = sqrt(movedX * movedX + movedY * movedY)
        state.x = unitX
        state.y = unitY
        // What the 2D map does when attacking, it doesn't know about ours
        val lungeX = if (fight == null) unit.lungeX else 0f
        val lungeY = if (fight == null) unit.lungeY else 0f
        val lunge = sqrt(lungeX * lungeX + lungeY * lungeY)
        val isAiming = fight != null && !fight.isWalking
        val isWalking = !isNew && !isAiming && moved > 1e-4f && moved < MAX_STEP
        val isBacking = fight != null && fight.time > fight.strikeAt
        if (isWalking && !isBacking || lunge > 0.005f || isAiming) {
            // Ships show the side their guns are on
            val directionX = if (isAiming) (if (model.hasBroadside) fight!!.aimY else fight!!.aimX) else if (isWalking) movedX else lungeX
            val directionY = if (isAiming) (if (model.hasBroadside) -fight!!.aimX else fight!!.aimY) else if (isWalking) movedY else lungeY
            var turn = atan2(-directionX, -directionY) - state.angle
            while (turn > PI) turn -= 2 * PI.toFloat()
            while (turn < -PI) turn += 2 * PI.toFloat()
            state.angle += turn * (1 - exp(-delta * 16))
        }
        if (isWalking && moved > 0) { state.directionX = movedX / moved; state.directionY = movedY / moved }
        state.stride += ((if (isWalking || lunge > 0.005f) 1f else 0f) - state.stride) * (1 - exp(-delta * 14))
        if (state.stride < 0.02f && !isWalking) state.stride = 0f
        else {
            state.phase += delta * 15
            isAnimating = true
        }
        val toSpotX = spot.x - state.dx
        val toSpotY = spot.y - state.dy
        if (abs(toSpotX) + abs(toSpotY) > 0.004f) {
            val part = 1 - exp(-delta * 9)
            state.dx += toSpotX * part
            state.dy += toSpotY * part
            isAnimating = true
        } else { state.dx = spot.x; state.dy = spot.y }

        val scale = model.scale * spot.scale
        val x = unitX + state.dx + lungeX
        val y = unitY + state.dy + lungeY
        if (isWalking) raiseDust(unit, state, x, y, moved, height) else state.way = 0f
        if (fight == null && clock >= state.hitAt + 0.5f && !isInSight(x, y)) {
            state.shown = if (unit.health <= 0) 0 else if (model.figures == 1) 1 else ceil(model.figures * unit.health.coerceIn(1, 100) / 100f).toInt()
            return
        }
        if (!model.isShip) { positions += x; positions += y }
        val total = model.figures
        var alive = if (unit.health <= 0) 0 else if (total == 1) 1 else ceil(total * unit.health.coerceIn(1, 100) / 100f).toInt()
        // Wounds show when the blow lands
        val isFighting = clock < state.hitAt + 0.5f
        if (isFighting) isAnimating = true
        val fallsNow = isFighting && clock >= state.hitAt && alive < state.shown
        if (clock < state.hitAt) alive = max(alive, state.shown)
        if (fight != null) { state.muzzles.clear(); state.delays.clear() }
        for (i in 0 until alive) add(unit, state, model.model, i, total, x, y, spacing(model) * scale, scale, height)
        if (fallsNow) for (i in alive until state.shown) add(unit, state, model.model, i, total, x, y, spacing(model) * scale, scale, height, falls = true)
        if (fallsNow && alive == 0 && (model.isVehicle || model.isShip)) effects?.wreck(Vector3(x, max(height(x, y), TerrainField.WATER_LEVEL) + 0.1f, -y))
        state.shown = alive
        if (model.crew != null && (alive > 0 || fallsNow)) for (side in -1..1 step 2) {
            val distance = (if (model.figures > 1) 0.42f else 0.27f) * scale
            val ahead = if (model == UnitModel.Settler) 0.10f else -0.10f
            add(unit, state, model.crew, 7 + side, 0, x, y, 0f, spot.scale, height, side * distance, -ahead * scale, alive == 0)
        }
    }

    private fun add(unit: PlacedUnit, state: State, model: String, i: Int, total: Int, x: Float, y: Float, spacing: Float, scale: Float, height: (Float, Float) -> Float,
                    besideX: Float = 0f, besideY: Float = 0f, falls: Boolean = false) {
        val random = ((unit.id * 73 + i * 151) * 2654435761L ushr 8 and 0xFFFF) / 65535f
        val c = cos(state.angle)
        val s = sin(state.angle)
        // Formation as seen from above, with the unit facing south
        var fx = besideX
        var fy = besideY
        if (total > 1) {
            val columns = if (total > 4) 3 else 2
            val row = i / columns
            val inRow = minOf(columns, total - row * columns)
            fx = (i % columns - (inRow - 1) / 2f) * spacing + (random - 0.5f) * spacing * 0.18f + (if (row == 1 && columns == 3) spacing * 0.22f else 0f)
            fy = (row - (((total + columns - 1) / columns) - 1) / 2f) * spacing * 1.05f + (random * 7 % 1 - 0.5f) * spacing * 0.2f
        }
        // The same turn as in unit.vert, where Z is the negated y
        var px = x + fx * c + fy * s
        var py = y - fx * s + fy * c
        val fight = state.fight
        if (total > 1) {
            // Some are faster than others
            if (fight != null) { px += fight.lagX(random); py += fight.lagY(random) }
            else { val lag = 0.16f * scale * random * state.stride; px -= state.directionX * lag; py -= state.directionY * lag }
        }
        val ground = if (unit.model.isShip) TerrainField.WATER_LEVEL - 0.01f else max(getGround(state, i, px, py, height), TerrainField.WATER_LEVEL - 0.02f)
        val hover = if (unit.model == UnitModel.Helicopter) 0.12f else 0f
        val angle = state.angle + if (total > 1 || besideX != 0f) (random - 0.5f) * 0.25f else 0f
        val blow = when {
            fight != null -> fight.progress(if (total > 1) random else 0f)
            // Goes on by itself, see unit.vert. So nothing changes here, which would need new shadows each frame.
            unit.isWorking && idleTime > 0 -> -1 - random
            else -> 0f
        }
        // The crew of a cannon has other things to do
        if (fight != null && !falls && (besideX == 0f || fight.weapon == Weapon.Gun)) {
            val delay = fight.delay(if (total > 1) random else 0f)
            val muzzleY = ground + hover + muzzleHeight(unit.model) * scale
            if (unit.model.hasBroadside) for (gun in -1..2) {
                state.delays += delay + (gun + 1) * 0.08f
                val along = (gun - 0.5f) * 0.11f * scale
                state.muzzles += Vector3(px + (fight.aimX * 0.05f + fight.aimY * along) * scale, muzzleY, -(py + (fight.aimY * 0.05f - fight.aimX * along) * scale))
            } else {
                state.delays += delay
                val ahead = (if (unit.model.isShip || unit.model.isVehicle && unit.model.crew == null) 0.20f else 0.12f) * scale
                state.muzzles += Vector3(px + fight.aimX * ahead, muzzleY, -(py + fight.aimY * ahead))
            }
        }
        val target = if (falls) null else instances.getOrPut(model) { Instances() }
        val values = values
        size = 0
        fun add(value: Float) { values[size++] = value }
        run {
            // Falling figures don't all turn the same way
            val turn = if (falls) angle + (random - 0.5f) * 1.6f else angle
            add(px); add(ground + hover); add(-py); add(scale)
            add(cos(turn)); add(sin(turn)); add(state.phase * (0.9f + 0.2f * random) + random * 6.28f); add(if (falls) 0f else state.stride)
            add(linear(unit.first.r)); add(linear(unit.first.g)); add(linear(unit.first.b)); add(unit.flash)
            add(linear(unit.second.r)); add(linear(unit.second.g)); add(linear(unit.second.b)); add(0.88f + 0.24f * (random * 13 % 1))
            add(blow); add(0f); add(random); add(0f)
        }
        if (target == null) fallen += Fallen(model, values.copyOf(), random) else for (value in values) target.add(value)
    }

    private fun getGround(state: State, i: Int, x: Float, y: Float, height: (Float, Float) -> Float): Float {
        val known = state.ground
        if (known[i * 3] == x && known[i * 3 + 1] == y) return known[i * 3 + 2]
        known[i * 3] = x
        known[i * 3 + 1] = y
        return height(x, y).also { known[i * 3 + 2] = it }
    }

    /** Of the instance being collected */
    private val values = FloatArray(FLOATS)
    private var size = 0

    private fun muzzleHeight(model: UnitModel) = when {
        model == UnitModel.Trebuchet -> 0.42f
        model == UnitModel.Elephant -> 0.44f
        model == UnitModel.Helicopter || model == UnitModel.RocketArtillery || model == UnitModel.MobileSam || model == UnitModel.Catapult -> 0.22f
        model.isShip -> 0.12f
        model.isVehicle -> 0.13f
        else -> 0.21f
    }

    private fun raiseDust(unit: PlacedUnit, state: State, x: Float, y: Float, moved: Float, height: (Float, Float) -> Float) {
        val effects = effects ?: return
        val model = unit.model
        val directionX = -sin(state.angle)
        val directionY = -cos(state.angle)
        state.way += moved
        if (state.way < 0.11f) return
        state.way = 0f
        if (model.isShip) return effects.wake(Vector3(x - directionX * 0.22f, TerrainField.WATER_LEVEL + 0.006f, -(y - directionY * 0.22f)), directionX, -directionY)
        val ground = height(x, y)
        if (ground < TerrainField.WATER_LEVEL || model == UnitModel.Helicopter) return
        val amount = if (model.isVehicle) 1f else if (model.kind in UnitModel.Horseman..UnitModel.Elephant) 0.8f else 0.45f
        val side = (state.way * 977 + clock * 31) % 1f - 0.5f
        effects.dust(Vector3(x - directionX * 0.12f + directionY * side * 0.4f, ground + 0.02f, -(y - directionY * 0.12f - directionX * side * 0.4f)), amount)
    }

    /** Very dark or saturated colors would leave nothing of the shape */
    private fun linear(value: Float) = 0.025f + 0.72f * value * value

    private fun spacing(model: UnitModel) = when (model.kind) {
        UnitModel.Tank, UnitModel.ModernArmor, UnitModel.Landship, UnitModel.MechanizedInfantry, UnitModel.AntiAircraftGun, UnitModel.MobileSam,
        UnitModel.RocketArtillery, UnitModel.Elephant -> 0.42f
        UnitModel.Helicopter -> 0.52f
        UnitModel.Chariot, UnitModel.Cannon, UnitModel.Artillery -> 0.38f
        UnitModel.Worker -> 0.30f
        else -> if (model.figures == 4) 0.35f else 0.27f
    }

    /** Towards the south, where the camera usually is, but not straight, which shows more of long models */
    private fun getRestAngle(unit: PlacedUnit) = when {
        unit.model.isShip -> 1.05f
        unit.model.isVehicle -> 0.65f
        else -> 0.30f
    }

    private fun upload() {
        isUploaded = true
        for ((model, list) in instances) {
            val count = list.size / FLOATS
            var batch = batches[model]
            if (count > 0 && (batch == null || batch.capacity < count)) {
                batch?.mesh?.dispose()
                batch = createBatch(model, max(count * 2, 16))
                batches[model] = batch
            }
            if (batch == null) continue
            batch.count = count
            if (count > 0) batch.mesh.setInstanceData(list.items, 0, list.size)
        }
    }

    private fun createBatch(model: String, capacity: Int): Batch {
        val geometry = ModelLibrary.get("units", model, 0)!!
        fun floats(count: Int, name: String) = VertexAttribute(Usage.Generic, count, name)
        val mesh = Mesh(true, geometry.vertices.size / 9, geometry.indices.size, floats(3, "a_position"), floats(3, "a_normal"), floats(2, "a_uv"),
            VertexAttribute(Usage.Generic, 4, GL20.GL_UNSIGNED_BYTE, true, "a_color"))
        mesh.setVertices(geometry.vertices)
        mesh.setIndices(geometry.indices)
        mesh.enableInstancedRendering(false, capacity, floats(4, "i_position"), floats(4, "i_look"), floats(4, "i_first"), floats(4, "i_second"), floats(4, "i_action"))
        return Batch(mesh, geometry.indices.size / 3, capacity, UnitMotion.of(model))
    }

    /** With [shader] bound */
    fun draw(shader: ShaderProgram) {
        if (!isUploaded) upload()
        triangles = 0
        shader.setUniformf("u_offset", 0f, 0f, 0f)
        shader.setUniformf("u_idle", idleTime)
        for (batch in batches.values) {
            if (batch.count == 0) continue
            shader.setUniformf("u_pivot", batch.motion.pivot)
            shader.setUniformi("u_attack", batch.motion.attack.ordinal)
            shader.setUniformi("u_body", batch.motion.body.ordinal)
            batch.mesh.render(shader, GL20.GL_TRIANGLES, 0, batch.triangles * 3)
            triangles += batch.triangles.toLong() * batch.count
        }
    }

    override fun dispose() {
        batches.values.forEach { it.mesh.dispose() }
        batches.clear()
    }

    private companion object {
        const val FLOATS = 20
        /** Crew included */
        const val MAX_FIGURES = 9
        /** Index of the second value of i_action */
        const val FALL = 17
        /** Anything faster is not a movement, but a new position */
        const val MAX_STEP = 1.2f
    }
}
