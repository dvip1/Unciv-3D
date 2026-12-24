package com.unciv.renderer3d

import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.Culture
import com.unciv.renderer3d.map.WorldWonder
import com.unciv.renderer3d.render.ModelLibrary
import com.unciv.renderer3d.render.PropGeometry
import com.unciv.renderer3d.terrain.CityPlan
import com.unciv.renderer3d.terrain.PropType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt
import kotlin.random.Random

class CityPlanTest {
    private fun plan(look: CityLook, seed: Int = 0) = CityPlan(look) { check(it in 0 until 10000); Random(seed * 10007 + it).nextFloat() }.buildings
    private val looks = CityStyle.values().flatMap { style -> (1..CityLook.LARGEST).flatMap { listOf(CityLook(it, style, false), CityLook(it, style, true)) } } +
        Culture.values().flatMap { culture -> CityStyle.values().map { CityLook(CityLook.LARGEST, it, culture = culture) } }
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
    fun `wonders have room and do not stand in the way`() {
        val wonders = WorldWonder.values().toList()
        for (look in looks) for (few in listOf(wonders.take(3), wonders.drop(10).take(9), wonders)) {
            val all = plan(look.copy(wonders = few))
            val placed = all.filter { it.type in few.map(PropType::of) }
            assertEquals(minOf(few.size, 14), placed.size)
            for (wonder in placed) for (other in all) {
                if (other === wonder || "Ground" in other.type.name || other.x == 0f && other.y == 0f) continue
                val distance = sqrt((wonder.x - other.x) * (wonder.x - other.x) + (wonder.y - other.y) * (wonder.y - other.y))
                assertTrue("$look: ${other.type} is $distance from ${wonder.type}", distance > if (other in placed) 0.25f else 0.18f)
            }
        }
    }

    @Test
    fun `a new wonder leaves most others where they are`() {
        val wonders = WorldWonder.values().toList().shuffled(Random(3)).take(6)
        for (seed in 0 until 5) for (count in 1 until wonders.size) {
            val before = plan(CityLook(3, wonders = wonders.take(count).sorted()), seed).filter { it.type.file == "world_wonders" }.spots()
            val after = plan(CityLook(3, wonders = wonders.take(count + 1).sorted()), seed).spots().toSet()
            assertTrue(before.count { it !in after } <= 2)
        }
    }

    @Test
    fun `where there is no level ground, wonders move into the city`() {
        val plan = CityPlan(CityLook(4, wonders = listOf(WorldWonder.Eiffel, WorldWonder.BigBen)), { _, _ -> false }) { Random(it).nextFloat() }
        assertEquals(2, plan.buildings.count { it.type.file == "world_wonders" && sqrt(it.x * it.x + it.y * it.y) < 0.4f })
    }

    @Test
    fun `models of wonders fit their places`() {
        for (wonder in WorldWonder.values()) for (lod in 0..1) {
            val type = PropType.of(wonder)
            val vertices = ModelLibrary.get(type.file, type.model, lod)!!.vertices
            val points = (0 until vertices.size / PropGeometry.FLOATS).map { it * PropGeometry.FLOATS }
            val radius = points.maxOf { sqrt(vertices[it] * vertices[it] + vertices[it + 2] * vertices[it + 2]) }
            assertTrue("$wonder reaches out to $radius", radius < 0.19f) // Corners of terraces
            assertTrue("$wonder", points.maxOf { vertices[it + 1] } in 0.02f..0.45f)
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
