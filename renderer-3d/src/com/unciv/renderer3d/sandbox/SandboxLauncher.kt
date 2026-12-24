package com.unciv.renderer3d.sandbox

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.unciv.renderer3d.render.QualitySettings
import java.io.File

class SandboxOptions(args: Array<String>) {
    private val values = args.associate { it.removePrefix("--").substringBefore('=') to it.substringAfter('=', "true") }
    private fun int(name: String, default: Int) = values[name]?.toInt() ?: default

    val width = int("width", 1600)
    val height = int("height", 900)
    /** Directory for screenshots; renders the standard views, measures, and exits */
    val capture = values["capture"]?.let { File(it) }
    /** Part of the names of views to capture */
    val views = values["views"] ?: ""
    val seconds = int("seconds", 4)
    val columns = int("columns", 20)
    val rows = int("rows", 20)
    val wrap = values["wrap"] == "true"
    /** All improvements, features and natural wonders instead of a landscape */
    val showcase = values["showcase"] == "true"
    /** In the showcase: captures units moving and attacking instead, as rows of pictures */
    val battle = values["battle"] == "true"
    /** Lets some time pass before each picture, so there are birds and smoke */
    val atmosphere = values["atmosphere"] == "true"
    /** Borders, highlights and arrows */
    val overlays = values["overlays"] == "true"
    /** Start with the look-dev drawer open */
    val drawer = values["drawer"] == "true"
    /** low, medium, high or ultra; the other two options override parts of it */
    private val preset3D = QualitySettings.presets.getValue(values["quality"] ?: "high")
    val quality = QualitySettings(int("shadows", preset3D.shadowMapSize), int("msaa", preset3D.multisampling))
    val preset = File(values["preset"] ?: "../../renderer-3d/look-presets/custom.json")
}

object SandboxLauncher {
    @JvmStatic
    fun main(args: Array<String>) {
        val options = SandboxOptions(args)
        val config = Lwjgl3ApplicationConfiguration()
        config.setTitle("Unciv 3D sandbox")
        // Asking for 3.0 yields the newest *compatibility* context, on which Unciv's GLSL 1.x batches keep working.
        // From 3.2 on, Mesa returns a core profile instead.
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 0)
        config.setWindowedMode(options.width, options.height)
        config.useVsync(options.capture == null)
        if (options.capture != null) {
            config.setInitialVisible(false)
            config.setForegroundFPS(0)
        }
        config.disableAudio(true)
        Lwjgl3Application(Sandbox(options), config)
    }
}
