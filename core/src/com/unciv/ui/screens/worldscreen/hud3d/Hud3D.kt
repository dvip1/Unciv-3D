package com.unciv.ui.screens.worldscreen.hud3d

import com.unciv.models.skins.SkinConfig
import com.unciv.models.skins.SkinCache
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle
import com.badlogic.gdx.scenes.scene2d.ui.SplitPane.SplitPaneStyle
import com.badlogic.gdx.scenes.scene2d.ui.Slider.SliderStyle
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxStyle
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox.CheckBoxStyle
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.graphics.g2d.Batch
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
    /** Text on [PanelShape.Paper] */
    val ink: Color = Color.valueOf("#2e2618")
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

    /** Like coloring it, but tints can only make things darker, which on dark buttons can hardly be seen */
    fun markSelected(button: Button, isSelected: Boolean, color: Color = Color.BLUE) {
        if (isActive) button.style = if (isSelected) ButtonStyle(PanelShape.ButtonSelected.create(), PanelShape.ButtonSelected.create(), null) else BaseScreen.skin.get(ButtonStyle::class.java)
        else button.color = if (isSelected) color else Color.WHITE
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
        for (style in skin.getAll(TextButtonStyle::class.java).values()) {
            // Was meant for a bright green
            if (style.overFontColor != null) style.overFontColor = brightGold
        }
        skin.get("disabled", TextButtonStyle::class.java).apply {
            fontColor = Color.valueOf("#a5a59c")
            overFontColor = fontColor
            downFontColor = fontColor
        }
        skin.get(TextFieldStyle::class.java).background = PanelShape.Inset.create(8f)
        skin.getColor("color").set(Color.valueOf("#55677a"))

        fun dot(color: String, width: Float, height: Float) = ImageGetter.getWhiteDotDrawable().tint(Color.valueOf(color)).apply { setMinSize(width, height) }
        fun checkBox(shape: PanelShape, mark: String?) = MarkedBox(shape.create(), "OtherIcons/Checkmark".takeIf { mark != null }, Color.valueOf(mark ?: "#000000"), 22f)
        skin.get(CheckBoxStyle::class.java).apply {
            checkboxOn = checkBox(PanelShape.Button, "#f0d48c")
            checkboxOff = checkBox(PanelShape.CheckBox, null)
            checkboxOver = checkBox(PanelShape.ButtonHover, null)
            checkboxOnOver = checkBox(PanelShape.ButtonHover, "#f0d48c")
            checkboxOnDisabled = checkBox(PanelShape.ButtonDisabled, "#8c8a80")
            checkboxOffDisabled = checkBox(PanelShape.ButtonDisabled, null)
        }
        skin.get(SelectBoxStyle::class.java).apply {
            fun box(shape: PanelShape) = MarkedBox(shape.create(10f, 3f, 1.5f), "OtherIcons/BackArrow", gold, 28f, isDropDown = true)
            background = box(PanelShape.Button)
            backgroundOver = box(PanelShape.ButtonHover)
            backgroundOpen = box(PanelShape.ButtonPressed)
            backgroundDisabled = box(PanelShape.ButtonDisabled)
            listStyle.background = PanelShape.Popup.create()
            listStyle.selection = dot("#3a5b7a", 1f, 1f).apply { setPadding(3f, 8f, 3f, 8f) }
            scrollStyle.background = PanelShape.Popup.create()
        }
        for (style in skin.getAll(SliderStyle::class.java).values()) {
            style.background = PanelShape.Inset.create().apply { setMinSize(8f, 8f) }
            style.knobBefore = dot("#a88b55", 4f, 4f)
            style.knob = ImageGetter.getCircleDrawable().tint(gold).apply { setMinSize(18f, 18f) }
            style.knobOver = ImageGetter.getCircleDrawable().tint(brightGold).apply { setMinSize(18f, 18f) }
            style.knobDown = style.knobOver
        }
        for (style in skin.getAll(SplitPaneStyle::class.java).values()) {
            val before = style.handle
            style.handle = dot("#a88b5570", before.minWidth, before.minHeight)
        }
        for (style in skin.getAll(ScrollPaneStyle::class.java).values()) {
            if (style.hScrollKnob != null) style.hScrollKnob = dot("#a88b5590", 7f, 7f)
            if (style.vScrollKnob != null) style.vScrollKnob = dot("#a88b5590", 7f, 7f)
        }
    }
}

/** A box with an icon, either as a check mark or pointing down at its right */
private class MarkedBox(private val box: NinePatchDrawable, icon: String?, private val color: Color, size: Float, private val isDropDown: Boolean = false) : BaseDrawable() {
    private val icon = icon?.let { ImageGetter.getDrawable(it) }
    init {
        minWidth = if (isDropDown) size else size + CHECKBOX_GAP
        minHeight = size
        if (isDropDown) setPadding(box.topHeight, box.rightWidth + 18f, box.bottomHeight, box.leftWidth)
    }

    private companion object {
        const val CHECKBOX_GAP = 6f // The text of some follows directly
    }

    override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) = drawBox(batch, x, y, if (isDropDown) width else width - CHECKBOX_GAP, height)

    private fun drawBox(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
        box.draw(batch, x, y, width, height)
        if (icon == null) return
        val before = batch.packedColor
        batch.setColor(color.r, color.g, color.b, color.a * batch.color.a)
        if (isDropDown) {
            val size = 9f
            icon.draw(batch, x + width - size - 9f, y + (height - size) / 2, size / 2, size / 2, size, size, 1f, 1f, 90f)
        } else icon.draw(batch, x + width * 0.2f, y + height * 0.2f, width * 0.6f, height * 0.6f)
        batch.packedColor = before
    }
}

/** Replaces the backgrounds of selected elements, and leaves the others to the default skin */
private class SkinStrings3D : SkinStrings(skinConfig = getConfig()) {
    private companion object {
        /** The default ones are pure, bright blues */
        fun getConfig() = (SkinCache[Constants.defaultSkin] ?: SkinConfig()).clone().apply {
            baseColor = Color.valueOf("#2d4660e0")
            clearColor = Color.valueOf("#0f1924ff")
        }

        /** Where a color means something it stays recognizable, but calm enough for a whole screen of it */
        val colors = mapOf(
            "TechPickerScreen/CurrentTechColor" to "#3a7f9e",
            "TechPickerScreen/ResearchedTechColor" to "#7d6632",
            "TechPickerScreen/ResearchedTextColor" to "#f0e2bd",
            "TechPickerScreen/ResearchableTechColor" to "#35714b",
            "TechPickerScreen/QueuedTechColor" to "#2a5560",
            "TechPickerScreen/ResearchedFutureTechColor" to "#7a4526",
            "PolicyScreen/Colors/ButtonBGPickable" to "#2f4c69",
            "PolicyScreen/Colors/ButtonBGPickableSelected" to "#35714b",
            "PolicyScreen/Colors/ButtonBGNotPickable" to "#18222d",
            "PolicyScreen/Colors/ButtonBGNotPickableSelected" to "#26333f",
            "PolicyScreen/Colors/ButtonBGAdopted" to "#4d4326",
            "PolicyScreen/Colors/ButtonBGAdoptedSelected" to "#685a31",
            "PolicyScreen/Colors/ButtonIconAdopted" to "#f0d48c",
            "PolicyScreen/Colors/ButtonIconAdoptedSelected" to "#f0d48c",
            "PolicyScreen/Colors/BranchBGCompleted" to "#c5a566",
            "PolicyScreen/Colors/BranchBGNotAdopted" to "#1b2b3b",
            "PolicyScreen/Colors/BranchBGAdopted" to "#33301f",
            "PolicyScreen/Colors/BranchHeaderBG" to "#2f4860",
            "PolicyScreen/Colors/BranchLabelAdopted" to "#f0d48c",
        ).mapValues { Color.valueOf(it.value) }
    }

    override fun getUIColor(path: String, default: Color?): Color = colors[path]?.cpy() ?: super.getUIColor(path, default)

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
        "MainMenuScreen/MenuButton" -> PanelShape.Panel.create()
        "MainMenuScreen/Version" -> PanelShape.Note.create(12f, 5f)
        "CivilopediaScreen/EntryButton" -> PanelShape.Header.create()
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
