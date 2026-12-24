package com.unciv.renderer3d

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.render.EffectLayer
import com.unciv.renderer3d.units.Atmosphere
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AtmosphereTest {
    private class TestMap(val tiles: Map<HexCoord, RenderTile>) : RenderMap {
        override fun get(hexX: Int, hexY: Int) = tiles[HexCoord.of(hexX, hexY)]
        override val explored get() = tiles.keys
        override val wrapColumns = 0
    }

    private fun island(radius: Int, center: RenderTile = RenderTile(Biome.Grass)) = TestMap((-radius..radius).flatMap { x -> (-radius..radius).map { y -> HexCoord.of(x, y) } }
        .filter { kotlin.math.abs(it.x - it.y) <= radius }.associateWith { if (it == HexCoord.Zero) center else RenderTile(Biome.Grass) })

    private fun Atmosphere.run(map: RenderMap, seconds: Int, check: () -> Unit = {}) = repeat(seconds * 20) {
        update(0.05f, map, 0f, 0f, 0.3f) { _, _ -> 0.14f }
        check()
    }

    @Test
    fun `birds stay above explored land`() {
        val effects = EffectLayer()
        val atmosphere = Atmosphere(effects)
        val map = island(6)
        var seen = 0
        atmosphere.run(map, 600) {
            for (wing in effects.passing) if (wing.opacity > 0.01f) {
                seen++
                val hex = HexGeometry.nearest(wing.position.x, -wing.position.z)
                assertNotNull("Bird above unknown $hex", map.get(hex.x, hex.y))
            }
            assertTrue(effects.passing.size <= 2 * 2 * 9)
        }
        assertTrue(seen > 1000)
        assertEquals("Nothing else to be seen", 0, effects.count)
        assertFalse("Must not keep the GPU busy", effects.isActive)
        atmosphere.clear()
        assertFalse(effects.isVisible)
    }

    @Test
    fun `only cities in sight have smoke`() {
        fun smoke(visible: Boolean, style: CityStyle): Int {
            val effects = EffectLayer()
            Atmosphere(effects).run(island(4, RenderTile(Biome.Grass, visible = visible, city = CityLook(3, style))), 10)
            return effects.count
        }
        assertTrue(smoke(true, CityStyle.Medieval) > 10)
        assertTrue(smoke(true, CityStyle.Industrial) > smoke(true, CityStyle.Modern))
        assertEquals(0, smoke(true, CityStyle.Future))
        assertEquals(0, smoke(false, CityStyle.Medieval))
    }
}
