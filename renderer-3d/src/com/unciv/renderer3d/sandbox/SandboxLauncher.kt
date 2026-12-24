package com.unciv.renderer3d.sandbox

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import java.io.File

class SandboxOptions(args: Array<String>) {
    private val values = args.associate { it.removePrefix("--").substringBefore('=') to it.substringAfter('=', "true") }
    private fun int(name: String, default: Int) = values[name]?.toInt() ?: default

    val width = int("width", 1600)
    val height = int("height", 900)
    /** Directory for screenshots; renders the standard views, measures, and exits */
    val capture = values["capture"]?.let { File(it) }
    val seconds = int("seconds", 4)
    val columns = int("columns", 20)
    val rows = int("rows", 20)
    val wrap = values["wrap"] == "true"
    /** Start with the look-dev drawer open */
    val drawer = values["drawer"] == "true"
    val multisampling = int("msaa", 4)
    val shadowMapSize = int("shadows", 2048)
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
