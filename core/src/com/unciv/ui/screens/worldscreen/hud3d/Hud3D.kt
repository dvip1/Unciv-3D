package com.unciv.ui.screens.worldscreen.hud3d

import com.unciv.ui.screens.pickerscreens.TechButton
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Button.ButtonStyle
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldStyle
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.models.skins.SkinStrings
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapRenderer3D

/**
 *  The look of the user interface while the world map is shown in 3D: slate panels with thin golden edges.
 *
 *  - [SkinStrings3D] replaces what UI elements get as their background, [applyTo] does the same for buttons.
 *  - [HudLayout3D] arranges the widgets of the [WorldScreen][com.unciv.ui.screens.worldscreen.WorldScreen].
 *  - A few of those widgets ask [isActive] to choose a more compact layout of their own.
 *
 *  Never active on the 2D map or when the user has chosen another UI skin.
 */
object Hud3D {
    /** Only ever changes together with the [skin][BaseScreen.setSkin], so all widgets of a screen agree */
    var isActive = false
        private set

    val gold: Color = Color.valueOf("#c5a566")
    val brightGold: Color = Color.valueOf("#f0d48c")
    val ivory: Color = Color.valueOf("#ece5d3")

    const val nextTurnButtonWidth = 210f
    const val nextTurnButtonHeight = 72f

    internal fun getNextTurnButtonStyle() = ButtonStyle(PanelShape.Prominent.create(), PanelShape.ButtonPressed.create(), null).apply {
        over = PanelShape.ProminentHover.create()
        disabled = PanelShape.ProminentDisabled.create()
    }

    internal fun getSelectedButtonStyle() = ButtonStyle(PanelShape.ButtonPressed.create(), PanelShape.ButtonPressed.create(), null).apply {
        over = PanelShape.ButtonHover.create()
    }

    /** For buttons within lists and rows, only as large as their text needs */
    internal fun getCompactButtonStyle() = TextButtonStyle(BaseScreen.skin.get(TextButtonStyle::class.java)).apply {
        up = PanelShape.Button.create(COMPACT_PAD_X, COMPACT_PAD_Y)
        over = PanelShape.ButtonHover.create(COMPACT_PAD_X, COMPACT_PAD_Y)
        down = PanelShape.ButtonPressed.create(COMPACT_PAD_X, COMPACT_PAD_Y)
    }
    private const val COMPACT_PAD_X = 8f
    private const val COMPACT_PAD_Y = 3f

    /** The one showing current research. In the technology tree its colors have a meaning, so there it stays as it is. */
    internal fun restyle(button: TechButton) {
        button.setButtonColor(Color.CLEAR)
        button.background = PanelShape.Button.create()
    }

    /** For separators within panels */
    val line: Color = Color.valueOf("#a88b5570")

    /** Text colors meant for a darker background */
    internal fun soften(color: Color): Color = color.cpy().lerp(ivory, 0.35f)

    private fun shouldBeActive() = UncivGame.Current.settings.skin == Constants.defaultSkin && WorldMapRenderer3D.isExpected()

    /** To be called before building a [WorldScreen][com.unciv.ui.screens.worldscreen.WorldScreen] */
    fun refresh() {
        WorldMapRenderer3D.getIfEnabled() // To know whether it works
        if (isActive != shouldBeActive()) BaseScreen.setSkin()
    }

    internal fun createSkinStrings(): SkinStrings {
        isActive = shouldBeActive()
        return if (isActive) SkinStrings3D() else SkinStrings()
    }

    /** Skin.json only knows tints of one shape, which would give edges the color of the inside */
    internal fun applyTo(skin: Skin) {
        if (!isActive) return
        val replacements = mapOf(
            "button-c" to PanelShape.Button, "button-h" to PanelShape.ButtonHover, "button-p" to PanelShape.ButtonPressed,
            "button-disabled" to PanelShape.ButtonDisabled, "button-positive" to PanelShape.ButtonPositive,
            "button-negative" to PanelShape.ButtonNegative, "button-negative-hover" to PanelShape.ButtonNegativeHover,
            "button-negative-pressed" to PanelShape.ButtonNegative,
        ).entries.associate { (name, shape) -> skin.getDrawable(name) to shape.create(textShift = 1.5f) }
        fun replace(drawable: Drawable?): Drawable? = replacements[drawable] ?: drawable
        val styles = listOf(ButtonStyle::class.java, TextButtonStyle::class.java)
            .flatMap { skin.getAll(it)?.values()?.toList().orEmpty() }
        for (style in styles) {
            style.up = replace(style.up)
            style.over = replace(style.over)
            style.down = replace(style.down)
            style.disabled = replace(style.disabled)
        }
        skin.get(TextFieldStyle::class.java).background = PanelShape.Inset.create(8f)
    }
}

/** Replaces the backgrounds of selected elements, and leaves the others to the default skin */
private class SkinStrings3D : SkinStrings() {
    override fun getUiBackground(path: String, default: String?, tintColor: Color?): NinePatchDrawable = when (path) {
        "WorldScreen/TopBar/StatsTable", "WorldScreen/TopBar/ResourceTable" -> PanelShape.Bar.create()
        "WorldScreen/TopBar/LeftAttachment", "WorldScreen/TopBar/RightAttachment", "WorldScreen/UnitTable", "WorldScreen/BattleTable",
        "WorldScreen/TutorialTaskTable", "WorldScreen/TileInfoTableBorder", "WorldScreen/Minimap/Border" -> PanelShape.Panel.create()
        "General/AnimatedMenu", "General/Popup/InnerTable" -> PanelShape.Popup.create()
        "WorldScreen/TileInfoTable" -> ImageGetter.getNinePatch(null, Color.CLEAR)
        "WorldScreen/Minimap/Background" -> ImageGetter.getNinePatch(null, Color.valueOf("#0b121b"))
        // The tint is that of notifications which are shown once more
        "WorldScreen/Notification" -> (if (tintColor == null) PanelShape.Note else PanelShape.ButtonHover).create(16f, 8f, 3f)
        "WorldScreen/PickTechButton" -> PanelShape.Button.create()
        // These get tinted when drawn
        "WorldScreen/CityButton/IconTable" -> PanelShape.Banner.create(5f, 0f)
        "WorldScreen/CityButton/IconTableBorder" -> PanelShape.BannerEdge.create()
        "General/ExpanderTab" -> PanelShape.Header.create()
        "General/Tooltip" -> PanelShape.Paper.create()
        else -> if (path.startsWith("CityScreen/")) getCityBackground(path, default, tintColor) else super.getUiBackground(path, default, tintColor)
    }

    private fun getCityBackground(path: String, default: String?, tintColor: Color?): NinePatchDrawable = when (path.removePrefix("CityScreen/")) {
        "CityPickerTable" -> PanelShape.Banner.create(5f, 0f).tint(tintColor)
        "CityStatsTable/Background", "ConstructionInfoTable/Background", "CityScreenTileTable/Background" -> PanelShape.Panel.create()
        "CityStatsTable/InnerTable", "ConstructionInfoTable/SelectedConstructionTable", "CityScreenTileTable/InnerTable" -> ImageGetter.getNinePatch(null, Color.CLEAR)
        "CitizenManagementTable/ResetCell", "CitizenManagementTable/AvoidCell", "CitizenManagementTable/FocusCell" ->
            (if (tintColor == BaseScreen.skin.getColor("selection")) PanelShape.ButtonPressed else PanelShape.Button).create()
        else -> super.getUiBackground(path, default, tintColor)
    }
}
