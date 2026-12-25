package com.unciv.ui.screens.worldscreen.hud3d

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.getCloseButton
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.widgets.UncivSlider
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.options.OptionRow
import com.unciv.ui.screens.basescreen.BaseScreen

/**
 *  What all menus have in common: a title and a button to close at the top, the content,
 *  and a line of buttons with the main one at the right.
 */
internal object MenuFrame {
    const val TITLE_HEIGHT = 65f
    private const val BUTTON_HEIGHT = 36f
    private const val BUTTON_WIDTH = 160f
    private const val SETUP_CONTROL_WIDTH = 225f

    /** Whether whole screens should be arranged this way. Small and upright ones keep theirs. */
    fun isFor(screen: BaseScreen) = Hud3D.isActive && !screen.isPortrait() && screen.stage.width >= 1000f && screen.stage.height >= 600f

    /** Whether the columns to set up a game are wide enough for [rows][addRow]. All parts of that screen need to agree. */
    fun isForNewGame(screen: BaseScreen) = isFor(screen) && screen.stage.width >= 1200f && !screen.isNarrowerThan4to3()

    /** @param extra Something between title and close button */
    fun addTitle(table: Table, title: String, extra: Actor? = null, onClose: () -> Unit) {
        val band = Table()
        band.add(title.toLabel(Hud3D.brightGold, 24)).expandX().left().padLeft(10f)
        if (extra != null) band.add(extra).width(260f).padRight(16f)
        band.add(getCloseButton(action = onClose))
        table.add(band).growX().pad(8f, 14f, 6f, 10f).row()
        table.addSeparator(Hud3D.line, height = 1f).pad(0f)
    }

    fun addButtons(table: Table, left: List<Actor>, right: List<Actor>) {
        table.addSeparator(Hud3D.line, height = 1f).pad(0f)
        val buttons = Table()
        buttons.defaults().height(BUTTON_HEIGHT).minWidth(BUTTON_WIDTH)
        for (button in left) buttons.add(button).padRight(10f)
        buttons.add().minWidth(0f).growX()
        for (button in right) buttons.add(button).padLeft(10f)
        table.add(buttons).growX().pad(8f, 14f, 10f, 14f).row()
    }

    /** A panel in front of an otherwise empty screen */
    fun createPanel() = Table(BaseScreen.skin).apply { background = PanelShape.Panel.create() }

    /** For the one button that goes on */
    fun getMainButtonStyle() = TextButtonStyle(BaseScreen.skin.get(TextButtonStyle::class.java)).apply {
        up = PanelShape.Prominent.create(14f, 4f, 1.5f)
        over = PanelShape.ProminentHover.create(14f, 4f, 1.5f)
        down = PanelShape.ButtonPressed.create(14f, 4f, 1.5f)
        disabled = PanelShape.ProminentDisabled.create(14f, 4f, 1.5f)
    }

    fun getSelectedStyle(button: TextButton) = TextButtonStyle(button.style).apply {
        up = PanelShape.ButtonSelected.create()
        over = up
        down = up
        overFontColor = Hud3D.brightGold
    }

    /** The title of a section with a line below. */
    fun addHeader(table: Table, text: String) {
        val isFirst = !table.hasChildren()
        val header = Table()
        header.add(text.tr().uppercase().toLabel(Hud3D.gold, 15)).left().padRight(10f)
        header.add(ImageGetter.getDot(Hud3D.line)).height(1f).growX()
        table.add(header).colspan(2).growX().pad(if (isFirst) 2f else 16f, 6f, 4f, 8f).row()
    }

    /** A row like those of the options. A [CheckBox] should come without a text of its own. */
    fun addRow(table: Table, text: String, control: Actor) {
        val row = OptionRow(text.removeSuffix(":"), "", null, control, SETUP_CONTROL_WIDTH, false, null)
        if (control is CheckBox) row.onNameClicked = { if (!control.isDisabled) control.toggle() }
        table.add(row).colspan(2).growX().pad(0f).row()
    }

    /** For sliders in [rows][addRow], which show the value beside */
    val sliderTipType get() = if (Hud3D.isActive) UncivSlider.TipType.None else UncivSlider.TipType.Permanent

    val secondaryText: Color = Color.valueOf("#b9c3cc")

    /**
     * Wraps a [PickerScreen][com.unciv.ui.screens.pickerscreens.PickerScreen]'s [pickerPane] inside a
     * standard [MenuFrame] panel with title bar, optional search/header widget [extra], and prominent main button.
     * Removes the duplicate bottom Close button and clears its `BACK` shortcut so `ESC` pops once.
     */
    fun wrapPickerScreen(
        screen: com.unciv.ui.screens.pickerscreens.PickerScreen,
        title: String,
        extra: Actor? = null,
        keepBottomCloseButton: Boolean = false,
        onClose: () -> Unit = { screen.game.popScreen() }
    ) {
        if (!isFor(screen)) return
        // Always clear bottom close button's BACK shortcut so ESC doesn't fire both title X and bottom Close
        screen.closeButton.keyShortcuts.clear()
        if (!keepBottomCloseButton) {
            screen.closeButton.isVisible = false
            screen.closeButton.remove()
        }
        screen.pickerPane.remove()
        screen.pickerPane.setFillParent(false)
        val panel = createPanel()
        panel.setFillParent(true)
        addTitle(panel, title, extra, onClose)
        panel.add(screen.pickerPane).grow().minSize(0f)
        screen.rightSideButton.style = getMainButtonStyle()
        screen.stage.addActor(panel)
        panel.validate()
    }
}
