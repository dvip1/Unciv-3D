package com.unciv.renderer3d.units

import com.badlogic.gdx.math.Vector3
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.render.EffectLayer
import com.unciv.renderer3d.render.EffectLayer.Kind
import com.unciv.renderer3d.render.EffectLayer.Particle
import com.unciv.renderer3d.terrain.CityPlan
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Birds and smoke from chimneys, for as long as [update] is called.
 *
 * Both only tell what the player sees anyway: birds stay above explored land, and only cities in sight have smoke.
 */
class Atmosphere(private val effects: EffectLayer) {
    private class Bird(val offsetX: Float, val offsetY: Float, val phase: Float, val size: Float)
    private class Flock(var x: Float, var y: Float, val directionX: Float, val directionY: Float, val height: Float, val isAtSea: Boolean, val birds: List<Bird>) {
        var age = 0f
        /** Fades in and out */
        var presence = 0f
        var isLeaving = false
    }

    private val random = Random(11)
    private val flocks = ArrayList<Flock>()
    private var nextFlock = 2f
    private var nextPuff = 0f

    val flockCount get() = flocks.size

    /** @param x and [y] The middle of the view, at [zoom]
     *  @param heightAt By map plane position */
    fun update(delta: Float, map: RenderMap, x: Float, y: Float, zoom: Float, heightAt: (Float, Float) -> Float) {
        if (zoom < 0.75f) smoke(delta, map, x, y, zoom, heightAt)
        nextFlock -= delta
        if (nextFlock <= 0 && flocks.size < 2 && zoom < 0.6f) {
            nextFlock = 7f + 12f * random.nextFloat()
            start(map, x, y, zoom)
        }
        for (flock in flocks) {
            flock.age += delta
            flock.x += flock.directionX * SPEED * delta
            flock.y += flock.directionY * SPEED * delta
            // Turns back into nothing before it could get to what is unknown
            val aheadX = flock.x + flock.directionX * 1.6f
            val aheadY = flock.y + flock.directionY * 1.6f
            if (tileAt(map, aheadX, aheadY) == null || tileAt(map, flock.x, flock.y) == null || flock.age > 40 || zoom > 0.7f || abs(flock.x - x) + abs(flock.y - y) > 26) flock.isLeaving = true
            flock.presence = (flock.presence + if (flock.isLeaving) -delta else delta * 0.7f).coerceIn(0f, 1f)
        }
        flocks.removeAll { it.isLeaving && it.presence <= 0 }
        effects.passing = flocks.flatMap { wings(it) }
    }

    /** Nothing of this without movement */
    fun clear() {
        flocks.clear()
        effects.clearAmbient()
    }

    private fun tileAt(map: RenderMap, x: Float, y: Float): RenderTile? = HexGeometry.nearest(x, y).let { map.get(it.x, it.y) }

    private fun start(map: RenderMap, x: Float, y: Float, zoom: Float) {
        repeat(6) {
            val angle = random.nextFloat() * 2 * PI.toFloat()
            val reach = 3f + 5f * zoom
            // Passes near the middle of the view, somewhat to the side
            val aside = (random.nextFloat() - 0.5f) * reach
            val startX = x - cos(angle) * reach - sin(angle) * aside
            val startY = y - sin(angle) * reach + cos(angle) * aside
            val tile = tileAt(map, startX, startY) ?: return@repeat
            if (tileAt(map, startX + cos(angle) * 1.6f, startY + sin(angle) * 1.6f) == null) return@repeat
            val atSea = tile.biome.isWater
            val count = if (atSea) 3 + random.nextInt(3) else 5 + random.nextInt(5)
            val birds = (0 until count).map { i ->
                // Gulls anyhow, others in a loose wedge
                val side = if (i % 2 == 0) 1 else -1
                val back = (i + 1) / 2
                val jitter = if (atSea) 0.30f else 0.05f
                Bird(-back * 0.15f + (random.nextFloat() - 0.5f) * jitter, side * back * 0.13f + (random.nextFloat() - 0.5f) * jitter, random.nextFloat() * 6.28f, 0.062f + 0.012f * random.nextFloat())
            }
            val height = if (tile.relief == Relief.Flat) 1.15f else 1.35f
            flocks += Flock(startX, startY, cos(angle), sin(angle), height + 0.2f * random.nextFloat(), atSea, birds)
            return
        }
    }

    /** Every wing is a particle of its own, as each needs a hinge */
    private fun wings(flock: Flock) = flock.birds.flatMap { bird ->
        val x = flock.x + bird.offsetX * flock.directionX - bird.offsetY * flock.directionY
        val y = flock.y + bird.offsetX * flock.directionY + bird.offsetY * flock.directionX
        val time = flock.age * (if (flock.isAtSea) 5.5f else 8f) + bird.phase
        // Glides now and then
        val effort = (0.5f + 1.5f * sin(flock.age * 0.8f + bird.phase)).coerceIn(0.12f, 1f)
        val flap = 0.18f + 0.62f * effort * sin(time)
        val height = flock.height + 0.03f * sin(flock.age * 1.3f + bird.phase * 2)
        (-1..1 step 2).map { side ->
            Particle(Kind.Wing, Vector3(x, height, -y), Vector3(flock.directionX, flap, side.toFloat() * 10 + flock.directionY), if (flock.isAtSea) GULL else CROW, flock.presence, 1f, bird.size, bird.size, fadeIn = 0f)
        }
    }

    private fun smoke(delta: Float, map: RenderMap, x: Float, y: Float, zoom: Float, heightAt: (Float, Float) -> Float) {
        nextPuff -= delta
        if (nextPuff > 0) return
        nextPuff = 0.22f
        val center = HexGeometry.nearest(x, y)
        val reach = (3 + zoom * 7).toInt()
        for (dx in -reach..reach) for (dy in max(-reach, dx - reach)..minOf(reach, dx + reach)) {
            val tile = map.get(center.x + dx, center.y + dy) ?: continue
            val city = tile.city ?: continue
            if (!tile.visible || city.style > CityStyle.Modern) continue
            val cityX = HexGeometry.centerX(center.x + dx, center.y + dy)
            val cityY = HexGeometry.centerY(center.x + dx, center.y + dy)
            // Wonders take the place of factories
            if (city.style >= CityStyle.Industrial) {
                val modern = city.style == CityStyle.Modern
                if (city.size >= (if (modern) 3 else 2) && city.wonders.isEmpty()) {
                    // As in CityPlan and make_cities.py
                    val stackX = cityX + CityPlan.specialX(if (modern) 1 else 0) - 0.082f
                    val stackY = cityY + CityPlan.specialY(if (modern) 1 else 0) + 0.022f
                    puff(Vector3(stackX, heightAt(cityX, cityY) + 0.225f, -stackY), 0.020f, 0.13f, if (modern) 0.22f else 0.34f, SOOT)
                }
                if (modern) continue
            }
            if (random.nextFloat() < 0.55f) {
                // The same few hearths all the time
                val hearth = random.nextInt(3 + city.size)
                val angle = hearth * 2.4f + (center.x + dx) * 0.7f + 0.4f
                val distance = if (hearth % 2 == 0 || city.size == 1) 0.22f else 0.31f
                puff(Vector3(cityX + distance * cos(angle), heightAt(cityX, cityY) + 0.085f, -cityY - distance * sin(angle)), 0.010f, 0.055f, 0.26f, HEARTH)
            }
        }
    }

    private fun puff(at: Vector3, size: Float, endSize: Float, opacity: Float, color: Vector3) {
        // All smoke in the world drifts the same way as the clouds
        val lift = 0.075f + 0.02f * random.nextFloat()
        effects.addAmbient(Particle(Kind.Cloud, at, Vector3(0.050f + 0.012f * random.nextFloat(), lift, -0.030f), color, opacity, 2.6f + random.nextFloat(), size, endSize * (0.8f + 0.4f * random.nextFloat()), drag = 0.85f, fadeIn = 0.35f))
    }

    companion object {
        private const val SPEED = 0.55f
        private val GULL = Vector3(0.62f, 0.62f, 0.60f)
        private val CROW = Vector3(0.050f, 0.046f, 0.042f)
        private val SOOT = Vector3(0.20f, 0.19f, 0.18f)
        private val HEARTH = Vector3(0.42f, 0.41f, 0.40f)
    }
}
