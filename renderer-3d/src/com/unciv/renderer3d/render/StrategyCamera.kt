package com.unciv.renderer3d.render

import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.math.collision.Ray
import com.unciv.renderer3d.terrain.TerrainField
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Fixed zoom curve: low and close to steep and far. Call [update] once per frame. */
class StrategyCamera : PerspectiveCamera() {
    /** Point looked at, in the map plane */
    var targetX = 0f
    var targetY = 0f
    /** 0 = close-up, 1 = strategic overview */
    var targetZoom = NORMAL_ZOOM
        set(value) { field = value.coerceIn(0f, 1f) }
    var targetYaw = 0f

    var zoom = targetZoom
        private set
    private var x = 0f
    private var y = 0f
    private var yaw = 0f

    init {
        fieldOfView = 34f
    }

    fun jump(x: Float, y: Float, zoom: Float, yaw: Float = 0f) {
        targetX = x; targetY = y; targetZoom = zoom; targetYaw = yaw
        this.x = x; this.y = y; this.zoom = targetZoom; this.yaw = yaw
    }

    /** Drags the ground by screen pixels */
    fun pan(dx: Float, dy: Float) {
        val unitsPerPixel = 2 * distance(zoom) * TAN_HALF_FOV / viewportHeight
        val sideways = -dx * unitsPerPixel
        val forward = dy * unitsPerPixel / sin(pitch(zoom))
        targetX += sideways * cos(yaw) - forward * sin(yaw)
        targetY += sideways * sin(yaw) + forward * cos(yaw)
    }

    fun update(delta: Float) {
        val blend = 1 - exp(-delta * 12)
        x += (targetX - x) * blend
        y += (targetY - y) * blend
        zoom += (targetZoom - zoom) * blend
        yaw += (targetYaw - yaw) * blend
        place()
    }

    private fun place() {
        val pitch = pitch(zoom)
        val distance = distance(zoom)
        val forwardX = -sin(yaw)
        val forwardZ = -cos(yaw)
        direction.set(forwardX * cos(pitch), -sin(pitch), forwardZ * cos(pitch))
        position.set(x, 0f, -y).mulAdd(direction, -distance)
        up.set(forwardX * sin(pitch), cos(pitch), forwardZ * sin(pitch))
        near = 0.1f
        far = 1000f
        super.update()
        // Hug the slab containing all terrain, for the benefit of depth precision and shadow resolution
        var nearest = Float.MAX_VALUE
        var farthest = 0f
        for (i in 0 until 4) {
            val rayDirection = TMP.set(frustum.planePoints[i + 4]).sub(frustum.planePoints[i]).nor()
            val depthPerHeight = rayDirection.dot(direction) / max(0.05f, -rayDirection.y)
            nearest = minOf(nearest, (position.y - HIGHEST) * depthPerHeight)
            farthest = max(farthest, (position.y - LOWEST) * depthPerHeight)
        }
        near = max(0.2f, nearest)
        far = max(near + 1, farthest)
        super.update()
    }

    /** @return map plane position where [ray] hits the terrain, or `null` */
    fun pick(ray: Ray, field: TerrainField): Pair<Float, Float>? {
        if (ray.direction.y >= -1e-3f) return null
        fun heightAbove(t: Float): Float {
            val px = ray.origin.x + ray.direction.x * t
            val pz = ray.origin.z + ray.direction.z * t
            return ray.origin.y + ray.direction.y * t - max(field.height(px, -pz), TerrainField.WATER_LEVEL)
        }
        var t = max(0f, (ray.origin.y - HIGHEST) / -ray.direction.y)
        val end = (ray.origin.y - LOWEST) / -ray.direction.y
        while (t < end) {
            if (heightAbove(t) <= 0) {
                var low = t - PICK_STEP
                var high = t
                repeat(12) {
                    val middle = (low + high) / 2
                    if (heightAbove(middle) > 0) low = middle else high = middle
                }
                return ray.origin.x + ray.direction.x * high to -(ray.origin.z + ray.direction.z * high)
            }
            t += PICK_STEP
        }
        return null
    }

    companion object {
        const val NORMAL_ZOOM = 0.5f
        private const val HIGHEST = 2.6f
        private const val LOWEST = -0.85f
        private const val PICK_STEP = 0.02f
        private val TMP = Vector3()
        private val TAN_HALF_FOV = kotlin.math.tan(Math.toRadians(17.0)).toFloat()

        fun distance(zoom: Float) = exp(ln(6.5f) + (ln(36f) - ln(6.5f)) * zoom)
        /** 38 degrees close up, 52 in normal play, 62 in the overview */
        fun pitch(zoom: Float) = Math.toRadians(38.0 + 24 * (1 - (1 - zoom).toDouble().pow(1.26))).toFloat()
            .also { check(abs(it) < 1.5f) }
    }
}
