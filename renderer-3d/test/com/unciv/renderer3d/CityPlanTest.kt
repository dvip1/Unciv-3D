package com.unciv.renderer3d

import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.render.ModelLibrary
import com.unciv.renderer3d.terrain.CityPlan
import com.unciv.renderer3d.terrain.PropType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt
import kotlin.random.Random

class CityPlanTest {
    private fun plan(look: CityLook, seed: Int = 0) = CityPlan(look) { check(it in 0 until 10000); Random(seed * 10007 + it).nextFloat() }.buildings
    private val looks = CityStyle.values().flatMap { style -> (1..CityLook.LARGEST).flatMap { listOf(CityLook(it, style, false), CityLook(it, style, true)) } }
    private fun List<CityPlan.Building>.spots() = map { listOf(it.type, it.x, it.y, it.angle, it.scale) }

    @Test
    fun `the same city always looks the same`() {
        for (look in looks) assertEquals(plan(look).spots(), plan(look).spots())
        assertTrue(plan(looks[0], 1).spots() != plan(looks[0], 2).spots())
    }

    @Test
    fun `cities get larger`() {
        for (style in CityStyle.values()) {
            val counts = (1..CityLook.LARGEST).map { plan(CityLook(it, style)).size }
            assertTrue("$style: $counts", counts.zipWithNext().all { (a, b) -> b > a * 1.2 })
            assertTrue("$style: $counts", counts.last() < 200)
        }
    }

    @Test
    fun `houses stay where they are when a town grows`() {
        for (style in CityStyle.values().filter { it < CityStyle.Industrial }) for (size in 1 until CityLook.LARGEST) {
            val before = plan(CityLook(size, style)).filter { "Ground" !in it.type.name }.spots()
            val after = plan(CityLook(size + 1, style)).spots().toSet()
            val kept = before.count { it in after }
            assertTrue("$style $size: $kept of ${before.size}", kept >= before.size * 0.7) // Some make room for something larger
        }
    }

    @Test
    fun `everything stays on the tile, and nothing stands in the gate`() {
        for (look in looks) for (building in plan(look)) {
            assertTrue(sqrt(building.x * building.x + building.y * building.y) < 0.86f)
            if (building.x == 0f && building.y == 0f) continue
            assertTrue("$look ${building.type}", kotlin.math.abs(building.x) > 0.025f || building.y > -0.2f)
        }
    }

    @Test
    fun `cities stay cheap to draw`() {
        for (look in looks) {
            val triangles = plan(look).sumOf { ModelLibrary.get(it.type.file, it.type.model, 0)!!.indices.size / 3 }
            println("$look: $triangles triangles")
            assertTrue("$look: $triangles", triangles < 48000)
            val simple = plan(look).sumOf { (ModelLibrary.get(it.type.file, it.type.model, 1) ?: ModelLibrary.get(it.type.file, it.type.model, 0))!!.indices.size / 3 }
            assertTrue("$look from afar: $simple", simple < 16000)
        }
    }
}
