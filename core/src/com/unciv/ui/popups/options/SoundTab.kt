package com.unciv.ui.popups.options

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.ui.audio.MusicTrackChooserFlags
import com.unciv.ui.components.extensions.MusicControls
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.UncivSlider
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread

internal class SoundTab(
    optionsPopup: OptionsPopup
) : OptionsPopupTab(optionsPopup), MusicControls {
    override fun lateInitialize() {
        val music = game.musicController

        addHeader("Volume")
        addSoundEffectsVolumeSlider(settings)
        addCitySoundsVolumeSlider(settings)

        if (music.isVoicesAvailable())
            addVoicesVolumeSlider(settings, music)

        if (music.isMusicAvailable()) {
            addHeader("Music")
            addMusicControls(settings, music)
        }

        if (!music.isDefaultFileAvailable())
            addDownloadMusic()

        super.lateInitialize()
    }

    override val sliderTipType get() = UncivSlider.TipType.None

    override fun Table.addSliderRow(text: String, slider: UncivSlider, default: Float, onChange: (Float) -> Unit) {
        val row = addControl(text, slider, explanations[text].orEmpty())
        val defaultText = slider.value.let { current ->
            slider.value = default
            slider.getValueText().also { slider.value = current }
        }
        row.default = OptionRow.Default({ slider.value != default }, defaultText) {
            slider.value = default
            onChange(default)
        }
    }

    private companion object {
        val explanations = mapOf(
            "Sound effects volume" to "Clicks, movement and fights.",
            "City ambient sound volume" to "What can be heard while looking at a city.",
            "Leader voices volume" to "What leaders say when you meet them. Needs a mod with voices.",
            "Music volume" to "At 0, no music is played.",
            "Pause between tracks" to "Seconds of silence after each piece of music.",
        )
    }

    private fun addDownloadMusic() {
        val downloadMusicButton = "Download music".toTextButton()
        add(downloadMusicButton).colspan(2).padTop(20f).row()
        val errorTable = Table()
        add(errorTable).colspan(2).row()

        downloadMusicButton.onClick {
            downloadMusicButton.disable()
            errorTable.clear()
            errorTable.add("Downloading...".toLabel())

            // So the whole game doesn't get stuck while downloading the file
            Concurrency.run("MusicDownload") {
                try {
                    game.musicController.downloadDefaultFile()
                    launchOnGLThread {
                        optionsPopup.refreshPage(OptionsPopupPages.Sound)
                        game.musicController.chooseTrack(flags = MusicTrackChooserFlags.setPlayDefault)
                    }
                } catch (_: Exception) {
                    launchOnGLThread {
                        errorTable.clear()
                        errorTable.add("Could not download music!".toLabel(Color.RED))
                    }
                }
            }
        }
    }
}
