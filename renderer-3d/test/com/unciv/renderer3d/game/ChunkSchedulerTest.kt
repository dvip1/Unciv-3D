package com.unciv.renderer3d.game

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.terrain.ChunkData
import com.unciv.renderer3d.terrain.ChunkKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkSchedulerTest {
    private val shown = LinkedHashMap<Any, List<ChunkData>>()
    private var puts = 0
    private val jobs = ArrayDeque<Runnable>()
    private val scheduler = ChunkScheduler(object : ChunkTarget {
        override fun clear(wrapColumns: Int) = shown.clear()
        override fun put(key: Any, parts: List<ChunkData>) { shown[key] = parts; puts++ }
        override fun remove(key: Any) { shown.remove(key) }
    }, { jobs += it }, 2)

    private fun tiles(size: Int = 12) = HashMap<HexCoord, RenderTile>().apply {
        for (x in -size..size) for (y in -size..size) put(HexCoord.of(x, y), RenderTile(Biome.Grass))
    }

    private fun update(budget: Long = Long.MAX_VALUE) = scheduler.update(budget) { (it.x * it.x + it.y * it.y).toFloat() }

    private fun finish() {
        update()
        while (scheduler.isBusy) {
            while (jobs.isNotEmpty()) jobs.removeFirst().run()
            update()
        }
    }

    @Test
    fun `builds everything once, nearest first`() {
        val count = scheduler.setMap(MapSnapshot(tiles(), 0))
        update()
        assertEquals(2, jobs.size)
        while (jobs.isNotEmpty()) jobs.removeFirst().run()
        update()
        assertEquals(listOf(ChunkScheduler.PARCHMENT, ChunkKey(0, 0)), shown.keys.toList())
        finish()
        assertEquals(count, puts)
        assertEquals(count, shown.size)

        // An equal map, as after next turn
        assertEquals(0, scheduler.setMap(MapSnapshot(tiles(), 0)))
        update()
        assertTrue(jobs.isEmpty())
        assertFalse(scheduler.isBusy)
    }

    @Test
    fun `old chunks remain until replaced`() {
        scheduler.setMap(MapSnapshot(tiles(), 0))
        finish()
        val before = HashMap(shown)
        val changed = scheduler.setMap(MapSnapshot(tiles().apply { put(HexCoord.of(0, 0), RenderTile(Biome.Snow)) }, 0))
        assertTrue(changed in 1..4)
        update()
        assertEquals(before, shown)
        finish()
        assertEquals(before.keys, shown.keys)
        assertEquals(changed, shown.count { it.value !== before[it.key] })
        assertSame(before[ChunkScheduler.PARCHMENT], shown[ChunkScheduler.PARCHMENT])
    }

    @Test
    fun `parchment is replaced after the ground below it is ready`() {
        val tiles = tiles()
        val unexplored = tiles.remove(HexCoord.of(0, 0))!!
        scheduler.setMap(MapSnapshot(tiles, 0))
        finish()
        val before = HashMap(shown)
        scheduler.setMap(MapSnapshot(tiles.apply { put(HexCoord.of(0, 0), unexplored) }, 0))
        update()
        while (shown[ChunkScheduler.PARCHMENT] === before[ChunkScheduler.PARCHMENT]) {
            jobs.removeFirst().run()
            update()
        }
        assertNotSame(before[ChunkKey(0, 0)], shown[ChunkKey(0, 0)])
        assertFalse(scheduler.isBusy)
    }

    @Test
    fun `outdated results are dropped`() {
        scheduler.setMap(MapSnapshot(tiles(2), 0))
        update()
        scheduler.setMap(MapSnapshot(tiles(2).mapValuesTo(HashMap()) { it.value.copy(vegetation = Vegetation.Forest) }, 0))
        val outdated = jobs.toList()
        jobs.clear()
        outdated.forEach { it.run() }
        update()
        // Parchment does not depend on vegetation
        assertEquals(setOf(ChunkScheduler.PARCHMENT), shown.keys)
        finish()
        assertTrue(shown.size > 1)
    }

    @Test
    fun `nothing of the previous map appears after clear`() {
        scheduler.setMap(MapSnapshot(tiles(2), 0))
        finish()
        scheduler.setMap(MapSnapshot(tiles(12), 0))
        update()
        scheduler.clear(0)
        assertTrue(shown.isEmpty())
        while (jobs.isNotEmpty()) jobs.removeFirst().run()
        update()
        assertTrue(shown.isEmpty())
        assertFalse(scheduler.isBusy)
    }

    @Test
    fun `chunks are removed when nothing of them is known anymore`() {
        scheduler.setMap(MapSnapshot(tiles(12), 0))
        finish()
        val count = shown.size
        scheduler.setMap(MapSnapshot(tiles(2), 0))
        assertTrue(shown.size < count)
    }

    @Test(expected = IllegalStateException::class)
    fun `failures are reported`() {
        val failing = ChunkScheduler(object : ChunkTarget {
            override fun clear(wrapColumns: Int) {}
            override fun put(key: Any, parts: List<ChunkData>) {}
            override fun remove(key: Any) {}
        }, { it.run() }, 1)
        // No map to build from is a sure way to fail
        failing.setMap(MapSnapshot(tiles(2), 0))
        val field = ChunkScheduler::class.java.getDeclaredField("snapshot").apply { isAccessible = true }
        field.set(failing, null)
        failing.update(0) { 0f }
        failing.update(0) { 0f }
    }
}
