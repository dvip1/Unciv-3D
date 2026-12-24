package com.unciv.renderer3d.game

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.RenderTile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackgroundFieldTest {
    private val jobs = ArrayList<Runnable>()
    private val field = BackgroundField({ jobs += it })
    private fun map(biome: Biome) = MapSnapshot(mapOf(HexCoord.Zero to RenderTile(biome)), 0)

    @Test
    fun `an older result finishing last does not replace the newer one`() {
        val old = map(Biome.Ocean)
        val new = map(Biome.Grass)
        field.request(old)
        field.request(new)
        for (job in jobs.reversed()) job.run()
        val result = field.poll(new)
        assertNotNull(result)
        assertEquals(true, result!!.height(0f, 0f) > 0f)
        assertNull(field.poll(new))
    }

    @Test
    fun `results for previous maps are dropped`() {
        field.request(map(Biome.Ocean))
        jobs.forEach { it.run() }
        assertNull(field.poll(map(Biome.Grass)))
    }
}
