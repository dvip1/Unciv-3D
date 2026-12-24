package com.unciv.renderer3d

import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.math.collision.Ray
import com.badlogic.gdx.utils.GdxNativesLoader
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.render.StrategyCamera
import com.unciv.renderer3d.sandbox.FixtureMap
import com.unciv.renderer3d.terrain.TerrainField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

class StrategyCameraTest {
    init {
        GdxNativesLoader.load() // Matrix4 is partly native
    }

    private val map = FixtureMap()
    private val field = TerrainField(map)

    private fun camera(x: Float, y: Float, zoom: Float, yaw: Float) = StrategyCamera().apply {
        viewportWidth = 1600f
        viewportHeight = 900f
        jump(x, y, zoom, yaw)
        update(0f)
    }

    @Test
    fun `picking returns the tile that is visible under the cursor`() {
        var direct = 0
        for (zoom in listOf(0f, 0.5f, 1f)) for (yaw in listOf(0f, 0.7f)) for (hex in map.explored) {
            val x = HexGeometry.centerX(hex)
            val y = HexGeometry.centerY(hex)
            val camera = camera(x + 0.8f, y - 0.6f, zoom, yaw)
            // Slightly inside, as a ray at the exact surface of a crest may legitimately graze past it
            val target = Vector3(x, max(field.height(x, y), 0f) - 0.03f, -y)
            val hit = camera.pick(Ray(camera.position.cpy(), target.cpy().sub(camera.position).nor()), field)
            assertNotNull(hit)
            // Either the tile itself or terrain in front of it - never something behind
            val point = Vector3(hit!!.first, max(field.height(hit.first, hit.second), 0f), -hit.second)
            val behind = point.dst(camera.position) - target.dst(camera.position)
            assertTrue("$hex ${map.get(hex.x, hex.y)} zoom $zoom yaw $yaw: hit $behind behind the target", behind <= 0.05f)
            if (HexGeometry.nearest(hit.first, hit.second) == hex) direct++
        }
        assertTrue("Only $direct hit directly", direct > map.explored.size * 6 * 0.93)
    }

    @Test
    fun `zoom curve steepens from close-up to overview`() {
        assertEquals(38.0, Math.toDegrees(StrategyCamera.pitch(0f).toDouble()), 0.5)
        assertEquals(52.0, Math.toDegrees(StrategyCamera.pitch(0.5f).toDouble()), 0.5)
        assertEquals(62.0, Math.toDegrees(StrategyCamera.pitch(1f).toDouble()), 0.5)
    }

    @Test
    fun `terrain in view lies between the clipping planes`() {
        for (zoom in listOf(0f, 0.5f, 1f)) {
            val camera = camera(0f, 0f, zoom, 0.3f)
            for (hex in map.explored) {
                val x = HexGeometry.centerX(hex)
                val y = HexGeometry.centerY(hex)
                val projected = Vector3(x, field.height(x, y), -y).prj(camera.combined)
                if (projected.x in -1f..1f && projected.y in -1f..1f) assertTrue(projected.z in -1f..1f)
            }
        }
    }
}
