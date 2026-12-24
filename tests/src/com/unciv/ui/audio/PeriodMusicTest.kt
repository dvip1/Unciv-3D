package com.unciv.ui.audio

import com.badlogic.gdx.Gdx
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class PeriodMusicTest {
    @Test
    fun `all tracks exist`() {
        for (path in PeriodMusic.allPaths) assertTrue(path, Gdx.files.internal(path).exists())
    }

    @Test
    fun `early eras keep the usual music`() {
        for (era in 0..2) for (isAtWar in listOf(false, true)) assertEquals(emptyList<String>(), PeriodMusic.getPaths(era, isAtWar))
    }

    @Test
    fun `later eras have several tracks for peace and for war`() {
        for (era in 3..8) {
            val peace = PeriodMusic.getPaths(era, false)
            val war = PeriodMusic.getPaths(era, true)
            assertTrue(peace.size > 1 && war.size > 1)
            assertTrue(peace.none { it in war })
        }
    }
}
