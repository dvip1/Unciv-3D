package com.unciv.ui.popups.options

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.unciv.GUI
import com.unciv.UncivGame
import com.unciv.models.metadata.GameSettings
import com.unciv.models.metadata.GameSettings.ScreenSize
import com.unciv.models.skins.SkinCache
import com.unciv.ui.components.fonts.FontFamilyData
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.widgets.UncivSlider
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.worldscreen.NotificationsScroll
import com.unciv.ui.screens.worldscreen.WorldScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

internal class InterfaceTab(
    optionsPopup: OptionsPopup
): OptionsPopupTab(optionsPopup) {
    override fun lateInitialize() {
        addHeader("Size and text")
        addSelectBox("UI Scale", settings::screenSize, ScreenSize.entries,
            "How much fits on the screen. A larger one makes everything smaller.", note = RELOADS) { _, _ ->
            reloadWorldAndOptions()
        }
        addSkinSelectBox()
        addFontFamilySelect()
        addSlider("Font size multiplier", settings::fontSizeMultiplier, 0.7f, 1.5f, 0.05f,
            "Makes only the text larger or smaller.", defaultSettings.fontSizeMultiplier, RELOADS, getTipText = UncivSlider::formatPercent) {
            reloadWorldAndOptions()
        }

        addHeader("Map information")
        addCheckbox("Show tile yields", settings::showTileYields,
            "Shows the food, production and gold of each tile.", defaultSettings.showTileYields, updateWorld = true)
        addCheckbox("Show worked tiles", settings::showWorkedTiles,
            "Marks tiles your citizens work on.", defaultSettings.showWorkedTiles, updateWorld = true)
        addCheckbox("Show resources and improvements", settings::showResourcesAndImprovements,
            "Shows icons for them.", defaultSettings.showResourcesAndImprovements, updateWorld = true)
        addSlider("Unit icon opacity", settings::unitIconOpacity, 0f, 1f, 0.1f,
            "Lower it to see more of the map behind the icons of units.", defaultSettings.unitIconOpacity, getTipText = UncivSlider::formatPercent) {
            GUI.setUpdateWorldOnNextRender()
        }
        addCheckbox("Show minimap", settings::showMinimap,
            "The small map in the corner. Drag its corner to resize it.", defaultSettings.showMinimap, updateWorld = true)
        addSelectBox("Tile info pane position", settings::tileInfoPosition, GameSettings.WidgetPosition.entries,
            "You can also drag the Tile info pane between its two positions.", defaultSettings.tileInfoPosition) { _, _ ->
            // This is much lighter than `reloadWorldAndOptions()` but won't recalculate the notifications scroll bottom padding right away
            (UncivGame.Current.screen as? WorldScreen)?.run {
                bottomTileInfoTable.setPosition()
            }
        }

        addHeader("Notifications")
        addTranslatedSelectBox("Notifications on world screen", settings::notificationScroll, NotificationsScroll.UserSetting.entries.map { it.name },
            "Hidden and visible ones can be swiped or clicked in and out, the others stay as they are.", defaultSettings.notificationScroll) {
            GUI.setUpdateWorldOnNextRender()
        }
        addSlider("Notifications log max turns", settings.notificationsLogMaxTurns, 3, 15, 1,
            "For how many turns the overview keeps them.", defaultSettings.notificationsLogMaxTurns) { value, _ ->
            settings.notificationsLogMaxTurns = value.toInt()
        }
        addCheckbox("Enlarge selected notifications", settings::enlargeSelectedNotification,
            "Makes the one you clicked last easier to find again.", defaultSettings.enlargeSelectedNotification)

        addHeader("Buttons and popups")
        addCheckbox("Show Small Skip/Cycle Unit Button", settings::smallUnitButton,
            "A small button beside 'Next unit' to skip a unit or go to the next one.", defaultSettings.smallUnitButton, updateWorld = true)
        addCheckbox("Show zoom buttons in world screen", settings::showZoomButtons,
            "For playing without a mouse wheel.", defaultSettings.showZoomButtons, updateWorld = true)
        addCheckbox("Never close popups by clicking outside", settings::forbidPopupClickBehindToClose,
            "They only close with their buttons or a key.", defaultSettings.forbidPopupClickBehindToClose)
        addCheckbox("Animate Unit movement button", settings::unitMovementButtonAnimation,
            "The button to confirm a move unfolds.", defaultSettings.unitMovementButtonAnimation)
        addCheckbox("Animate Unit actions menu", settings::unitActionsTableAnimation,
            "The buttons for what a unit can do slide in.", defaultSettings.unitActionsTableAnimation)
        addSlider("Size of Unitset art in Civilopedia", settings::pediaUnitArtSize, 0f, 360f,
            explanation = "Shows pictures of units in the Civilopedia. 0 leaves them out.", default = defaultSettings.pediaUnitArtSize)
            .setSnapToValues(60f, 0f, 32f, 48f, 64f, 96f, 120f, 180f, 240f, 360f,
                editLabel = "{Size of Unitset art in Civilopedia}:")

        super.lateInitialize()
    }

    private fun addSkinSelectBox() {
        addSelectBox("UI Skin", settings::skin, ImageGetter.getAvailableSkins().asIterable(),
            "The style of buttons and panels. Any other than the default also replaces the look made for the 3D map.", defaultSettings.skin, note = RELOADS) { _, _ ->
            // ImageGetter ruleset should be correct no matter what screen we're on
            SkinCache.assembleSkinConfigs(ImageGetter.ruleset.mods)
            reloadWorldAndOptions()
        }
    }

    private fun addFontFamilySelect() {
        /** Build provider for [addAsyncSelectBox]: default, mods, system */
        @Suppress("NewApi")
        fun loadFonts() = flow {
            // Add default font
            emit(FontFamilyData.default)
            // List mod fonts
            if (Gdx.app.type != Application.ApplicationType.Android || Gdx.app.version >= 26)
                emitAll(Fonts.fontImplementation.getModFonts(UncivGame.Current.files.getModsFolder()))
            // Add system fonts
            for (font in Fonts.getSystemFonts())
                emit(font)
        }.flowOn(Dispatchers.IO)

        addAsyncSelectBox("Font family", settings::fontFamilyData, ::loadFonts,
            "The typeface of all texts.", defaultSettings.fontFamilyData, RELOADS) { reloadWorldAndOptions() }
    }
}
