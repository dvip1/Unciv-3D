package com.unciv.renderer3d.units

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Mesh
import com.badlogic.gdx.graphics.VertexAttribute
import com.badlogic.gdx.graphics.VertexAttributes.Usage
import com.badlogic.gdx.graphics.glutils.ShaderProgram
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
    val spot: UnitOnMap3D.Spot = UnitOnMap3D.Spot.Center
)

/**
 * Draws all units, whose models may move each frame. Everything is instanced by model, and collected anew whenever something has changed.
 */
class UnitLayer : Disposable {
    /** What has to change smoothly although the game does not */
    private class State(var x: Float, var y: Float, var angle: Float, var dx: Float, var dy: Float) {
        var phase = 0f
        var stride = 0f
        var lastSeen = 0L
    }

    private class Batch(val mesh: Mesh, val triangles: Int, val capacity: Int) { var count = 0 }

    private val states = HashMap<Int, State>()
    private val batches = HashMap<String, Batch>()
    private val instances = HashMap<String, Instances>()
    private var frame = 0L
    private var lastContent = 0

    /** Whether units still turn or walk, so another frame is needed */
    var isAnimating = false
        private set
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

    fun reset() = states.clear()

    /** @param height of the ground at a point of the map plane */
    fun update(units: List<PlacedUnit>, delta: Float, height: (Float, Float) -> Float) {
        frame++
        isAnimating = false
        positions.clear()
        for (list in instances.values) list.size = 0
        for (unit in units) place(unit, delta, height)
        states.values.removeAll { it.lastSeen < frame }

        var content = 0
        for ((model, list) in instances) {
            content = content * 31 + model.hashCode() + list.size
            for (i in 0 until list.size) content = content * 31 + list.items[i].toRawBits()
        }
        hasChanged = content != lastContent
        lastContent = content
        if (hasChanged) upload()
    }

    private fun place(unit: PlacedUnit, delta: Float, height: (Float, Float) -> Float) {
        val model = unit.model
        val spot = unit.spot
        val isNew = unit.id !in states
        val state = states.getOrPut(unit.id) { State(unit.x, unit.y, getRestAngle(unit), spot.x, spot.y) }
        state.lastSeen = frame

        val movedX = unit.x - state.x
        val movedY = unit.y - state.y
        val moved = sqrt(movedX * movedX + movedY * movedY)
        state.x = unit.x
        state.y = unit.y
        val lunge = sqrt(unit.lungeX * unit.lungeX + unit.lungeY * unit.lungeY)
        val isWalking = !isNew && moved > 1e-4f && moved < MAX_STEP
        if (isWalking || lunge > 0.005f) {
            val directionX = if (isWalking) movedX else unit.lungeX
            val directionY = if (isWalking) movedY else unit.lungeY
            var turn = atan2(-directionX, -directionY) - state.angle
            while (turn > PI) turn -= 2 * PI.toFloat()
            while (turn < -PI) turn += 2 * PI.toFloat()
            state.angle += turn * (1 - exp(-delta * 16))
        }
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
        val x = unit.x + state.dx + unit.lungeX
        val y = unit.y + state.dy + unit.lungeY
        if (!model.isShip) { positions += x; positions += y }
        val total = model.figures
        val alive = if (total == 1) 1 else ceil(total * unit.health.coerceIn(1, 100) / 100f).toInt()
        for (i in 0 until alive) add(unit, state, model.model, i, total, x, y, spacing(model) * scale, scale, height)
        if (model.crew != null) for (side in -1..1 step 2) {
            val distance = (if (model.figures > 1) 0.42f else 0.27f) * scale
            val ahead = if (model == UnitModel.Settler) 0.10f else -0.10f
            add(unit, state, model.crew, 7 + side, 0, x, y, 0f, spot.scale, height, side * distance, -ahead * scale)
        }
    }

    private fun add(unit: PlacedUnit, state: State, model: String, i: Int, total: Int, x: Float, y: Float, spacing: Float, scale: Float, height: (Float, Float) -> Float,
                    besideX: Float = 0f, besideY: Float = 0f) {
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
        val px = x + fx * c + fy * s
        val py = y - fx * s + fy * c
        val ground = if (unit.model.isShip) TerrainField.WATER_LEVEL - 0.01f else max(height(px, py), TerrainField.WATER_LEVEL - 0.02f)
        val hover = if (unit.model == UnitModel.Helicopter) 0.12f else 0f
        val angle = state.angle + if (total > 1 || besideX != 0f) (random - 0.5f) * 0.25f else 0f
        instances.getOrPut(model) { Instances() }.run {
            add(px); add(ground + hover); add(-py); add(scale)
            add(cos(angle)); add(sin(angle)); add(state.phase + random * 6.28f); add(state.stride)
            add(linear(unit.first.r)); add(linear(unit.first.g)); add(linear(unit.first.b)); add(unit.flash)
            add(linear(unit.second.r)); add(linear(unit.second.g)); add(linear(unit.second.b)); add(0.88f + 0.24f * (random * 13 % 1))
        }
    }

    /** Very dark or saturated colors would leave nothing of the shape */
    private fun linear(value: Float) = 0.025f + 0.72f * value * value

    private fun spacing(model: UnitModel) = when (model) {
        UnitModel.Tank, UnitModel.ModernArmor, UnitModel.Landship, UnitModel.MechanizedInfantry, UnitModel.AntiAircraftGun, UnitModel.MobileSam,
        UnitModel.RocketArtillery, UnitModel.Elephant -> 0.42f
        UnitModel.Helicopter -> 0.52f
        UnitModel.Chariot, UnitModel.Cannon, UnitModel.Artillery -> 0.38f
        UnitModel.Worker -> 0.30f
        else -> if (model.figures == 4) 0.35f else 0.27f
    }

    /** Towards the camera, but not straight, which shows more of long models */
    private fun getRestAngle(unit: PlacedUnit) = when {
        unit.model.isShip -> 1.05f
        unit.model.isVehicle -> 0.65f
        else -> 0.30f
    }

    private fun upload() {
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
        mesh.enableInstancedRendering(false, capacity, floats(4, "i_position"), floats(4, "i_look"), floats(4, "i_first"), floats(4, "i_second"))
        return Batch(mesh, geometry.indices.size / 3, capacity)
    }

    /** With [shader] bound */
    fun draw(shader: ShaderProgram) {
        triangles = 0
        shader.setUniformf("u_offset", 0f, 0f, 0f)
        for (batch in batches.values) {
            if (batch.count == 0) continue
            batch.mesh.render(shader, GL20.GL_TRIANGLES, 0, batch.triangles * 3)
            triangles += batch.triangles.toLong() * batch.count
        }
    }

    override fun dispose() {
        batches.values.forEach { it.mesh.dispose() }
        batches.clear()
    }

    private companion object {
        const val FLOATS = 16
        /** Anything faster is not a movement, but a new position */
        const val MAX_STEP = 1.2f
    }
}
