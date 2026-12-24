package com.unciv.ui.audio

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.audio.Music
import com.unciv.utils.Log
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 *  Plays quiet loops - wind, birds, the sea - according to what the player is looking at.
 *
 *  Whoever draws the map says how much of each there is, see [setLevels]. Changes are blended in slowly.
 *  Part of [MusicController], whose timer calls [tick]. On the desktop that goes on even while nothing is being drawn.
 *
 *  All methods must be called on the GL thread.
 *
 *  @param load Finds a sound by its name in the `sounds` folder
 */
class WorldAmbience(private val load: (name: String) -> Music = ::loadInternal) {

    private class Layer(val name: String) {
        var target = 0f
        var level = 0f
        var music: Music? = null
        var hasFailed = false

        fun stop() {
            level = 0f
            music?.dispose()
            music = null
        }
    }

    private val layers = LinkedHashMap<String, Layer>()
    private var lastTick = 0L
    private var seconds = 0.0

    var isPaused = false

    /** Whether [tick] has anything to do */
    val isActive get() = layers.isNotEmpty()

    /** @param levels Loudness from 0 to 1 by name of the sound. Whatever is missing fades out. Only the loudest few are played. */
    fun setLevels(levels: Map<String, Float>) {
        for (layer in layers.values) layer.target = 0f
        for ((name, level) in levels.entries.sortedByDescending { it.value }.take(MAX_LAYERS))
            if (level >= SILENT) layers.getOrPut(name) { Layer(name) }.target = min(1f, level)
    }

    /** @param volume As in the settings
     *  @param isMapShown Whether the player sees what [setLevels] was about */
    fun tick(volume: Float, isMapShown: Boolean, now: Long = System.nanoTime()) {
        val delta = min((now - lastTick) / 1e9, 0.1)
        lastTick = now
        seconds += delta
        val isAudible = isMapShown && !isPaused && volume >= 0.01f
        for ((index, layer) in layers.values.withIndex()) update(layer, index, if (isAudible) layer.target else 0f, volume, delta)
    }

    private fun update(layer: Layer, index: Int, target: Float, volume: Float, delta: Double) {
        if (layer.hasFailed) return
        // Making room for another screen is faster than moving across the map
        val duration = if (target == 0f && layer.target > 0f) FADE_SECONDS / 4 else FADE_SECONDS
        layer.level += (target - layer.level) * (1 - exp(-delta / duration)).toFloat()
        if (target == 0f && layer.level < SILENT) return layer.stop()
        try {
            val music = layer.music ?: load(layer.name).also {
                layer.music = it
                it.isLooping = true
                it.volume = 0f
                it.play()
            }
            music.volume = min(1f, layer.level * GAIN) * getDrift(index) * volume
        } catch (ex: Exception) {
            Log.error("Could not play ${layer.name}", ex)
            layer.hasFailed = true
            layer.stop()
        }
    }

    /** Slowly swells and fades, with a different period for each, so the same mixture never comes back */
    private fun getDrift(index: Int) = (0.82 + 0.18 * sin(seconds * 2 * PI / (23.0 + 7.3 * index) + index)).toFloat()

    /** @return Whether [music] was one of these. It won't be tried again. */
    fun onError(music: Music): Boolean {
        val layer = layers.values.firstOrNull { it.music === music } ?: return false
        layer.hasFailed = true
        layer.stop()
        return true
    }

    fun dispose() {
        for (layer in layers.values) layer.stop()
        layers.clear()
    }

    companion object {
        /** Desktop has 16 sources for all sounds and music */
        const val MAX_LAYERS = 4
        /** Time after which about two thirds of a change have happened */
        const val FADE_SECONDS = 1.6
        /** The recordings are quiet, and mostly there is only little of each */
        private const val GAIN = 1.7f
        private const val SILENT = 0.01f

        private fun loadInternal(name: String) = Gdx.audio.newMusic(Gdx.files.internal("sounds/$name.ogg"))
    }
}
