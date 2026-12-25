package com.unciv.ui.screens.worldscreen.worldmap

import com.badlogic.gdx.math.Rectangle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

class MapLabelsTest {
    @Test
    fun `flags with enough room stay where they are`() {
        val flags = listOf(MapLabels.Flag(0f, 0f, 10f), MapLabels.Flag(30f, 0f, 10f), MapLabels.Flag(0f, 40f, 10f))
        MapLabels.spread(flags, listOf(Rectangle(100f, 100f, 80f, 20f)))
        assertEquals(listOf(0f, 0f, 30f, 0f, 0f, 40f), flags.flatMap { listOf(it.x, it.y) })
    }

    @Test
    fun `two flags in the same place end up beside each other`() {
        val flags = listOf(MapLabels.Flag(50f, 50f, 10f), MapLabels.Flag(50f, 50f, 10f))
        MapLabels.spread(flags, emptyList())
        assertTrue(abs(flags[0].x - flags[1].x) >= 20f)
    }

    @Test
    fun `flags get out from under a label by the shortest way`() {
        val label = Rectangle(0f, 0f, 200f, 20f)
        val flags = listOf(MapLabels.Flag(100f, 4f, 10f), MapLabels.Flag(60f, 16f, 10f), MapLabels.Flag(198f, 10f, 10f))
        MapLabels.spread(flags, listOf(label))
        assertEquals(-10f, flags[0].y, 0.01f)
        assertEquals(30f, flags[1].y, 0.01f)
        assertEquals(210f, flags[2].x, 0.01f)
    }

    @Test
    fun `nothing gets far away in a crowd`() {
        val random = Random(1)
        val flags = List(200) { MapLabels.Flag(random.nextFloat() * 400, random.nextFloat() * 300, 12f) }
        val before = flags.map { it.x to it.y }
        fun overlaps() = flags.indices.sumOf { i -> (0 until i).count { k -> hypot(flags[i].x - flags[k].x, flags[i].y - flags[k].y) < 16f } }
        val overlapsBefore = overlaps()
        MapLabels.spread(flags, List(8) { Rectangle(random.nextFloat() * 400, random.nextFloat() * 300, 100f, 24f) })
        for ((flag, old) in flags.zip(before)) assertTrue(abs(flag.x - old.first) <= 12f * MapLabels.MAX_SHIFT + 0.01f && abs(flag.y - old.second) <= 12f * MapLabels.MAX_SHIFT + 0.01f)
        assertTrue("$overlapsBefore, then ${overlaps()}", overlaps() < overlapsBefore)
    }
}
