package com.unciv.ui.popups.options

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.unciv.GUI
import com.unciv.models.metadata.GameSettings
import com.unciv.models.tilesets.TileSetCache
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.ToastPopup
import com.unciv.utils.Display
import com.unciv.utils.PlatformSpecific
import com.unciv.utils.ScreenMode
import com.unciv.utils.ScreenOrientation

internal class GraphicsTab(
    optionsPopup: OptionsPopup
): OptionsPopupTab(optionsPopup) {
    override fun lateInitialize() {
        addMap3DOptions()

        addHeader("Window")
        addScreenModeSelectBox()
        addScreenOrientationSelectBox()
        if (Display.hasCutout())
            addCheckbox("Enable using display cutout areas", settings::androidCutout,
                "Uses the area around the camera too.", defaultSettings.androidCutout) {
                Display.setCutout(it)
                reopenOptions()
                GUI.setUpdateWorldOnNextRender()
            }
        if (Display.hasSystemUiVisibility())
            addCheckbox("Hide system status and navigation bars", settings::androidHideSystemUi,
                "Leaves the whole screen to the game.", defaultSettings.androidHideSystemUi) {
                Display.setSystemUiVisibility(hide = it)
                reopenOptions()
            }

        addHeader("2D art")
        addTileSetSelectBox()
        addUnitSetSelectBox()
        addCheckbox("Show pixel improvements", settings::showPixelImprovements,
            "Draws farms, mines and other improvements on the map. When off, only icons show them.",
            defaultSettings.showPixelImprovements, updateWorld = true)

        addHeader("Performance")
        addCheckbox("Continuous rendering", settings::continuousRendering,
            "Draws new pictures all the time, even while nothing moves. Smoother, but the graphics card works much harder, gets warmer and drains the battery." +
            " When off, some small animations are left out.", defaultSettings.continuousRendering) {
            Gdx.graphics.isContinuousRendering = it
        }
        addCheckbox("Enable alternative rendering", settings.isAlternativeRenderingEnabled(),
            "Another way to draw the interface. On some devices this rendering method is faster.", note = RELOADS) {
            settings.alternativeRendering = it
            reloadWorldAndOptions()
        }
        val fpsLabel = "".toLabel()
        fpsLabel.addAction(Actions.forever(Actions.run { fpsLabel.setText(Gdx.graphics.framesPerSecond.tr()) }))
        addControl("Frames per second", fpsLabel, "How many pictures are drawn each second. While nothing moves this can be very low, unless continuous rendering is on.")
        val rendererLabel = Gdx.graphics.glVersion.rendererString.toLabel(Color.LIGHT_GRAY, 14)
        rendererLabel.wrap = true
        addControl("Graphics card", rendererLabel, "What draws the game. On computers with two graphics cards this shows which one is used.")

        super.lateInitialize()
    }

    private fun addMap3DOptions() {
        // null where this doesn't exist at all, false where it needs a restart
        val canShowWorldMap3D = PlatformSpecific.current.canShowWorldMap3D ?: return
        fun getProblem() = when {
            !settings.worldMap3D -> "Only for the 3D map."
            !canShowWorldMap3D -> "You need to restart the game for this change to take effect."
            else -> null
        }

        addHeader("3D map")
        addCheckbox("Show the world map in 3D", settings.worldMap3D,
            "Shows the world as a landscape with models. When off, it is a flat map made of tiles.",
            note = if (canShowWorldMap3D) RELOADS else "Needs a restart.") {
            settings.worldMap3D = it
            if (canShowWorldMap3D) reloadWorldAndOptions()
            else if (it) ToastPopup("You need to restart the game for this change to take effect.", optionsPopup.stageToShowOn)
        }
        addSelectBox("Quality of the 3D map", settings::worldMap3DQuality, GameSettings.MapQuality3D.entries,
            "Sets the detail of shadows, water, edges and everything that grows. Choose a lower one if the map does not move smoothly.",
            defaultSettings.worldMap3DQuality, blocked = ::getProblem)
        addCheckbox("Animate the 3D map", settings::animateWorldMap3D,
            "Moving water, smoke, birds and units that do not stand still.", defaultSettings.animateWorldMap3D, blocked = ::getProblem)
        addCheckbox("Fast combat animations on the 3D map", settings::fastCombat3D,
            "Shortens attacks, for long wars.", defaultSettings.fastCombat3D, blocked = ::getProblem)
        addCheckbox("Show icons of improvements on the 3D map", settings::showImprovementIcons3D,
            "Also for those that can be seen as models.", defaultSettings.showImprovementIcons3D, updateWorld = true, blocked = ::getProblem)
    }

    private fun addScreenModeSelectBox() {
        val modes = Display.getScreenModes()
        val proxy = object {
            var value: ScreenMode
                get() = modes[settings.screenMode] ?: modes.values.first()
                set(value) { settings.screenMode = value.getId() }
        }
        addSelectBox("Screen Mode", proxy::value, modes.values,
            "Whether the game fills the whole screen or runs in a window.") { mode, _ ->
            settings.refreshWindowSize()
            Display.setScreenMode(mode.getId(), settings)
        }
    }

    private fun addScreenOrientationSelectBox() {
        if (!Display.hasOrientation()) return
        addSelectBox("Screen orientation", settings::displayOrientation, ScreenOrientation.entries,
            "Whether to hold the device upright or sideways.", note = RELOADS) { orientation, _ ->
            Display.setOrientation(orientation)
            reloadWorldAndOptions()
        }
    }

    private fun addTileSetSelectBox() {
        val unitSets = ImageGetter.getAvailableUnitsets()
        addSelectBox("Tileset", settings::tileSet, ImageGetter.getAvailableTilesets().asIterable(),
            "The pictures of the flat map. The 3D map and small tile pictures use some of them too.", defaultSettings.tileSet, note = RELOADS) { newValue, oldValue ->
            // Switch unitSet together with tileSet as long as one with the same name exists and both are selected
            if (oldValue == settings.unitSet && unitSets.contains(newValue)) {
                settings.unitSet = newValue
            }
            // ImageGetter ruleset should be correct no matter what screen we're on
            TileSetCache.assembleTileSetConfigs(ImageGetter.ruleset.mods)
            reloadWorldAndOptions()
        }
    }

    private fun addUnitSetSelectBox() {
        val nullValue = "None".tr()
        val choices = sequenceOf(nullValue) + ImageGetter.getAvailableUnitsets()
        addSelectBox("Unitset", settings::unitSet, choices.asIterable(),
            "The pictures of units on the flat map. Without one, units are only shown as icons.", defaultSettings.unitSet, note = RELOADS) { value, _ ->
            if (value == nullValue) settings.unitSet = null
            // ImageGetter ruleset should be correct no matter what screen we're on
            TileSetCache.assembleTileSetConfigs(ImageGetter.ruleset.mods)
            reloadWorldAndOptions()
        }
    }
}
