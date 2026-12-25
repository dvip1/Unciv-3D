package com.unciv.renderer3d.game

import com.badlogic.gdx.audio.Music
import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.units.UnitModel
import com.unciv.ui.audio.WorldAmbience
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

class SoundscapeTest {
    private class Map(val tileAt: (Int, Int) -> RenderTile?) : RenderMap {
        override fun get(hexX: Int, hexY: Int) = tileAt(hexX, hexY)
        override val explored = emptyList<HexCoord>()
        override val wrapColumns = 0
    }

    private fun hear(zoom: Float = 0.3f, tileAt: (Int, Int) -> RenderTile?) =
        Soundscape.of(Map(tileAt), 0f, 0f, zoom).filterValues { it > 0.01f }

    @Test
    fun `unexplored land gives nothing away`() {
        assertEquals(setOf(Soundscape.WIND), hear { _, _ -> null }.keys)
        // Neither does a city that is not observed right now, even if it is known
        val city = RenderTile(Biome.Desert, city = CityLook(4, CityStyle.Modern), visible = false)
        assertEquals(setOf(Soundscape.WIND), hear { _, _ -> city }.keys)
    }

    @Test
    fun `sounds follow the landscape and the distance`() {
        val sea = hear { _, _ -> RenderTile(Biome.Ocean) }
        assertTrue(sea.getValue(Soundscape.SEA) > 0.5f)
        assertFalse(Soundscape.FOREST in sea)
        assertTrue(Soundscape.FOREST in hear { _, _ -> RenderTile(Biome.Plains, vegetation = Vegetation.Forest) })
        assertTrue(Soundscape.JUNGLE in hear { _, _ -> RenderTile(Biome.Plains, vegetation = Vegetation.Jungle) })
        assertTrue(Soundscape.RIVER in hear { _, _ -> RenderTile(Biome.Plains, hasBottomRiver = true) })
        assertFalse(Soundscape.SEA in hear(0f) { x, y -> RenderTile(if (x + y > 12) Biome.Ocean else Biome.Desert) })
        val far = hear(1f) { _, _ -> RenderTile(Biome.Ocean) }
        assertTrue(far.getValue(Soundscape.SEA) < sea.getValue(Soundscape.SEA))
        assertTrue(far.getValue(Soundscape.WIND) > sea.getValue(Soundscape.WIND))
    }

    @Test
    fun `cities sound like their era and only from nearby`() {
        fun city(style: CityStyle, zoom: Float = 0f) = hear(zoom) { x, y ->
            RenderTile(Biome.Desert, city = if (x == 0 && y == 0) CityLook(3, style) else null)
        }
        assertTrue(Soundscape.TOWN in city(CityStyle.Medieval) && Soundscape.TRAFFIC !in city(CityStyle.Medieval))
        assertTrue(Soundscape.INDUSTRY in city(CityStyle.Industrial))
        assertTrue(Soundscape.TRAFFIC in city(CityStyle.Modern))
        assertTrue((city(CityStyle.Medieval, 1f)[Soundscape.TOWN] ?: 0f) < city(CityStyle.Medieval).getValue(Soundscape.TOWN) / 4)
    }

    @Test
    fun `all sounds exist`() {
        val names = listOf(Soundscape.WIND, Soundscape.FOREST, Soundscape.JUNGLE, Soundscape.SEA, Soundscape.RIVER, Soundscape.TOWN,
            Soundscape.INDUSTRY, Soundscape.TRAFFIC, "impactArrows", "impactBlast", "impactSplash", "impactFall") +
            UnitModel.values().map { it.movementSound }
        val folder = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "android/assets/sounds") }.first { it.isDirectory }
        for (name in names) {
            val takes = Soundscape.TAKES[name]?.let { count -> (1..count).map { "$name$it" } } ?: listOf(name)
            for (take in takes) assertTrue(take, File(folder, "$take.ogg").isFile)
            if (takes.size > 1) for (last in takes) repeat(20) {
                val next = Soundscape.chooseTake(name, last)
                assertTrue(next in takes && next != last)
            }
        }
    }

    private class FakeMusic {
        var volume = 0f
        var isPlaying = false
        var isDisposed = false
        val music = Proxy.newProxyInstance(Music::class.java.classLoader, arrayOf(Music::class.java)) { proxy, method, args ->
            when (method.name) {
                "setVolume" -> volume = args[0] as Float
                "play" -> isPlaying = true
                "dispose" -> { isDisposed = true; isPlaying = false }
                "equals" -> return@newProxyInstance proxy === args[0]
                "hashCode" -> return@newProxyInstance 0
            }
            null
        } as Music
    }

    @Test
    fun `ambience fades smoothly and frees what is not needed`() {
        val loaded = HashMap<String, FakeMusic>()
        val ambience = WorldAmbience { name -> FakeMusic().also { loaded[name] = it }.music }
        var now = 0L
        fun run(seconds: Float, volume: Float = 0.5f, isMapShown: Boolean = true) {
            var before = loaded.mapValues { it.value.volume }
            repeat((seconds * 60).toInt()) {
                now += 16_666_667
                ambience.tick(volume, isMapShown, now)
                val after = loaded.mapValues { it.value.volume }
                for ((name, value) in after) if (!loaded.getValue(name).isDisposed) assertEquals(before[name] ?: 0f, value, 0.02f)
                before = after
            }
        }
        // Six are wanted, the loudest four are played
        ambience.setLevels((1..6).associate { "$it" to it / 6f })
        run(8f)
        assertEquals(setOf("3", "4", "5", "6"), loaded.keys)
        assertTrue(loaded.getValue("6").volume in 0.3f..0.5f)

        ambience.setLevels(mapOf("6" to 1f))
        run(12f)
        assertEquals(setOf("6"), loaded.filterValues { !it.isDisposed }.keys)

        // Another screen, then back
        run(4f, isMapShown = false)
        assertTrue(loaded.values.all { it.isDisposed })
        run(4f)
        assertTrue(loaded.getValue("6").isPlaying)
        // Nothing may be loaded for someone who has turned it off
        ambience.dispose()
        loaded.clear()
        ambience.setLevels(mapOf("6" to 1f))
        run(1f, volume = 0f)
        assertTrue(loaded.isEmpty())
    }
}
