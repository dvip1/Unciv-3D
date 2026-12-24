package com.unciv.renderer3d

import com.unciv.renderer3d.render.LookPreset
import org.junit.Assert.assertEquals
import org.junit.Test

class LookPresetTest {
    @Test
    fun `presets survive saving and loading`() {
        val preset = LookPreset().apply { sunAzimuth = 12.5f; foam = 0f; gridOpacity = 1f }
        val loaded = LookPreset.fromJson(preset.toJson())
        assertEquals(12.5f, loaded.sunAzimuth, 0f)
        assertEquals(0f, loaded.foam, 0f)
        assertEquals(preset.toJson(), loaded.toJson())
    }

    @Test
    fun `ground can not be made glossy`() {
        assertEquals(0.78f, LookPreset().apply { roughness = 0.1f }.groundRoughness, 0f)
    }
}
