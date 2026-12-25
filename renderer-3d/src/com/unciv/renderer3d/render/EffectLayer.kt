package com.unciv.renderer3d.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Camera
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Mesh
import com.badlogic.gdx.graphics.VertexAttribute
import com.badlogic.gdx.graphics.VertexAttributes.Usage
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.Disposable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Smoke, dust, splashes and whatever flies through the air. All in one draw call, and none if there is nothing. Coordinates are those of 3D. */
class EffectLayer : Disposable {
    /** In the order of the numbers in effect.vert and effect.frag */
    enum class Kind { Cloud, Ball, Streak, Foam, Fire,
        /** Half a bird, its size being that of the wing. The velocity holds the direction in the map plane, how far up the wing is, and with a sign of its own ±10 for the side. */
        Wing,
        /** A glowing [Streak] */
        Spark }

    /**
     * @param color Linear, matte
     * @param life Seconds
     * @param size At the beginning and at the end
     * @param fall Acceleration downwards
     * @param drag Share of its speed that is left after a second
     * @param delay Seconds until it appears
     * @param length Of streaks, along the direction they move
     * @param heat From 0 to 1, for clouds that burn at first
     */
    class Particle(
        val kind: Kind, val position: Vector3, val velocity: Vector3, val color: Vector3, val opacity: Float, val life: Float, val size: Float, val endSize: Float,
        val fall: Float = 0f, val drag: Float = 1f, delay: Float = 0f, val length: Float = 0f, val fadeIn: Float = 0.08f, val heat: Float = 0f
    ) {
        var age = -delay
        val turn = (position.x * 37 + position.z * 91 + delay * 53 + size * 710) % 6.28f
    }

    private val particles = ArrayList<Particle>()
    /** Drawn as well, but moved by somebody else and never worth a new frame */
    var passing: List<Particle> = emptyList()
    private var items = FloatArray(0)
    private var mesh: Mesh? = null
    private var capacity = 0

    /** Like [particles], but never worth a new frame */
    private val ambient = ArrayList<Particle>()

    val isActive get() = particles.isNotEmpty()
    val count get() = particles.size + ambient.size
    val isVisible get() = isActive || ambient.isNotEmpty() || passing.isNotEmpty()

    fun add(particle: Particle) { if (particles.size < MAX_PARTICLES) particles += particle }
    /** For smoke that is there all the time */
    fun addAmbient(particle: Particle) { if (ambient.size < MAX_AMBIENT) ambient += particle }
    fun clearAmbient() { ambient.clear(); passing = emptyList() }
    fun clear() { particles.clear(); clearAmbient() }

    /** @param idleDelta For what was added by [addAmbient] */
    fun update(delta: Float, idleDelta: Float = delta) {
        move(particles, delta)
        move(ambient, idleDelta)
    }

    private fun move(particles: ArrayList<Particle>, delta: Float) {
        if (particles.isEmpty()) return
        for (particle in particles) {
            particle.age += delta
            if (particle.age <= 0) continue
            val step = min(delta, particle.age)
            particle.position.mulAdd(particle.velocity, step)
            particle.position.y -= particle.fall * step * step / 2
            particle.velocity.y -= particle.fall * step
            if (particle.drag < 1f) particle.velocity.scl(particle.drag.pow(step))
        }
        particles.removeAll { it.age >= it.life }
    }

    /** With [shader] bound, into a premultiplied target */
    fun draw(shader: ShaderProgram, camera: Camera) {
        val visible = particles.filter { it.age > 0 } + ambient.filter { it.age > 0 } + passing
        if (visible.isEmpty()) return
        // Those behind first
        val forward = camera.direction
        val sorted = visible.sortedByDescending { it.position.dot(forward) }
        if (items.size < sorted.size * FLOATS) items = FloatArray(sorted.size * 2 * FLOATS)
        var i = 0
        for (particle in sorted) {
            val t = particle.age / particle.life
            val size = particle.size + (particle.endSize - particle.size) * (1 - (1 - t) * (1 - t))
            val alpha = if (particle.kind == Kind.Wing) particle.opacity else particle.opacity * min(1f, particle.age / max(particle.fadeIn, 1e-3f)) * if (particle.kind == Kind.Ball || particle.kind == Kind.Streak) 1f else (1 - t) * (1 + t * 0.5f)
            val p = particle.position
            val c = particle.color
            for (value in floatArrayOf(p.x, p.y, p.z, size, c.x, c.y, c.z, alpha)) items[i++] = value
            if (particle.kind == Kind.Streak || particle.kind == Kind.Spark) {
                val scale = particle.length / max(particle.velocity.len(), 1e-3f)
                items[i++] = particle.velocity.x * scale; items[i++] = particle.velocity.y * scale; items[i++] = particle.velocity.z * scale
            } else if (particle.kind == Kind.Wing) { items[i++] = particle.velocity.x; items[i++] = particle.velocity.y; items[i++] = particle.velocity.z
            } else { items[i++] = particle.turn; items[i++] = t; items[i++] = particle.heat }
            items[i++] = particle.kind.ordinal.toFloat()
        }
        if (capacity < sorted.size) {
            mesh?.dispose()
            capacity = sorted.size * 2
            mesh = Mesh(true, 4, 6, VertexAttribute(Usage.Generic, 2, "a_position")).apply {
                setVertices(floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f))
                setIndices(shortArrayOf(0, 1, 2, 0, 2, 3))
                enableInstancedRendering(false, capacity, VertexAttribute(Usage.Generic, 4, "i_place"), VertexAttribute(Usage.Generic, 4, "i_color"), VertexAttribute(Usage.Generic, 4, "i_shape"))
            }
        }
        mesh!!.setInstanceData(items, 0, i)
        val right = Vector3(forward).crs(camera.up).nor()
        val up = Vector3(right).crs(forward).nor()
        shader.setUniformf("u_right", right)
        shader.setUniformf("u_up", up)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA)
        mesh!!.render(shader, GL20.GL_TRIANGLES, 0, 6)
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    override fun dispose() { mesh?.dispose() }

    private companion object {
        const val FLOATS = 12
        const val MAX_PARTICLES = 1500
        const val MAX_AMBIENT = 700
    }
}
