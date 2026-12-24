package com.unciv.renderer3d.render

import com.badlogic.gdx.utils.Json
import com.badlogic.gdx.utils.JsonWriter

/** Every tunable of the look, serialized as JSON by the look-dev drawer. There is deliberately no bloom. */
class LookPreset {
    var sunAzimuth = 318f
    var sunElevation = 47f
    var sunRed = 1f
    var sunGreen = 0.93f
    var sunBlue = 0.81f
    var sunStrength = 1.85f
    var ambientStrength = 0.85f
    var exposure = 1f
    var saturation = 0.86f
    var hazeStart = 16f
    var hazeDensity = 0.004f
    var hazeRed = 0.60f
    var hazeGreen = 0.62f
    var hazeBlue = 0.62f
    var waterRed = 0.060f
    var waterGreen = 0.185f
    var waterBlue = 0.205f
    var waterDepthDarkening = 0.7f
    var foam = 0.8f
    var waves = 0.5f
    /** How deep one can see */
    var waterClarity = 0.35f
    var waterReflection = 1f
    var waterSpeed = 1f
    var wind = 1f
    /** Never below 0.78 for natural ground, see [groundRoughness] */
    var roughness = 0.9f
    var shadowBias = 0.0008f
    var shadowStrength = 0.88f
    var gridOpacity = 0.4f
    var cloudShadows = 0.30f

    val groundRoughness get() = roughness.coerceIn(0.78f, 0.95f)

    fun toJson(): String = Json(JsonWriter.OutputType.json).apply { setUsePrototypes(false) }.prettyPrint(this)

    companion object {
        fun fromJson(text: String): LookPreset = Json().apply { ignoreUnknownFields = true }.fromJson(LookPreset::class.java, text)
    }
}
