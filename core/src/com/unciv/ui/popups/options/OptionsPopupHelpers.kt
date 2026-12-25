package com.unciv.ui.popups.options

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Cell
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Array
import com.unciv.GUI
import com.unciv.UncivGame
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.input.onChange
import com.unciv.ui.components.widgets.TranslatedSelectBox
import com.unciv.ui.components.widgets.UncivSlider
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.activePopup
import com.unciv.ui.popups.hasOpenPopups
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.basescreen.RecreateOnResize
import com.unciv.ui.screens.mainmenuscreen.MainMenuScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread
import com.unciv.utils.toGdxArray
import com.unciv.utils.withGLContext
import kotlin.reflect.KMutableProperty0
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/**
 *  Helper library for [OptionsPopup] and its tabs.
 *
 *  Interface used as namespace and to share variables, included in [OptionsPopupTab].
 *
 *  Content Helpers: [addHeader], [addCheckbox], [addSelectBox], [addSlider], [addControl], [addWrapped]
 *  Variants: [addTranslatedSelectBox], [addAsyncSelectBox]
 *  Reload helpers: [reloadWorldAndOptions], [reopenOptions]
 *
 *  All that add an option create an [OptionRow] and share these parameters:
 *  - `explanation` What the option does, in a sentence or two. Shown beside or below the options, and searched too.
 *  - `default` Enables marking the option as changed and resetting it. Leave it out where a reset would do harm.
 *  - `note` What else happens, like a reload
 *  - `blocked` A function returning why the option has no effect at the moment, or `null` if it does
 */
internal interface OptionsPopupHelpers {
    /** Width for the right-hand side of all rows.
     *  Calculated by [OptionsPopup] constructor from stage size.
     */
    val rightWidgetMinWidth: Float

    /** Whether the rows have to show their explanations themselves */
    val explanationsInRows: Boolean

    /** Access the active page of the TabbedPager in [OptionsPopup] */
    val activePage: OptionsPopupPages


    /** For options that rebuild the screen */
    val RELOADS get() = "Reloads the screen."

    /** Adds the title of a section with a line below. */
    fun Table.addHeader(text: String) {
        val isFirst = !hasChildren()
        val header = Table()
        header.add(text.tr().uppercase().toLabel(Hud3D.gold, 15)).left().padRight(10f)
        header.add(ImageGetter.getDot(Hud3D.line)).height(1f).growX()
        add(header).colspan(2).growX().pad(if (isFirst) 2f else 16f, 6f, 4f, 8f).row()
    }

    /** Adds a row with any kind of [control] */
    fun Table.addControl(
        text: String, control: Actor, explanation: String = "", note: String? = null, blocked: (() -> String?)? = null
    ): OptionRow {
        val row = OptionRow(text, explanation, note, control, rightWidgetMinWidth, explanationsInRows, blocked)
        add(row).colspan(2).growX().pad(0f).row()
        return row
    }

    /**
     *  Adds a [CheckBox].
     *
     *  It's your responsibility to provide the inital value and to write it back in [action].
     *  There's an overload using a reference instead (recommended).
     *
     *  @param updateWorld If `true` and the active screen is a [WorldScreen], the [WorldScreen.shouldUpdate] flag is set when the value changes.
     *  @param action Mandatory - you'll need to write back the new value here.
     */
    fun Table.addCheckbox(
        text: String, initialState: Boolean,
        explanation: String = "", default: Boolean? = null, updateWorld: Boolean = false,
        note: String? = null, blocked: (() -> String?)? = null,
        action: (Boolean) -> Unit
    ): CheckBox {
        val checkbox = CheckBox("", BaseScreen.skin)
        checkbox.isChecked = initialState
        checkbox.onChange {
            action(checkbox.isChecked)
            if (updateWorld) GUI.getWorldScreenIfActive()?.shouldUpdate = true
        }
        val row = addControl(text, checkbox, explanation, note, blocked)
        row.onNameClicked = { checkbox.toggle() }
        if (default != null) row.default = OptionRow.Default(
            { checkbox.isChecked != default }, if (default) "On" else "Off", { checkbox.isChecked = default }
        )
        return checkbox
    }

    /**
     *  Adds a [CheckBox] (using a reference).
     *
     *  Retrieving the value and writing it back is handled for you.
     *  There's an overload using manual value passing instead.
     *
     *  @param settingsProperty A `::` reference to a class field (references to local variables aren't yet supported)
     *  @param updateWorld If `true` and the active screen is a [WorldScreen], the [WorldScreen.shouldUpdate] flag is set when the value changes.
     *  @param action Optional if you need to take further action when the value is set.
     */
    fun Table.addCheckbox(
        text: String, settingsProperty: KMutableProperty0<Boolean>,
        explanation: String = "", default: Boolean? = null, updateWorld: Boolean = false,
        note: String? = null, blocked: (() -> String?)? = null,
        action: (Boolean) -> Unit = {}
    ) = addCheckbox(text, settingsProperty.get(), explanation, default, updateWorld, note, blocked) {
        settingsProperty.set(it)
        action(it)
    }

    /**
     *  Adds a [SelectBox].
     *
     *  **Entries will only be translated when the item class provides a toString() doing so.**
     *
     *  @param action Optional callback, after the value is set, arguments are the new value and the old value
     *  @see addTranslatedSelectBox
     */
    fun <T> Table.addSelectBox(
        text: String, property: KMutableProperty0<T>, items: Iterable<T>,
        explanation: String = "", default: T? = null, note: String? = null, blocked: (() -> String?)? = null,
        action: ((T, T) -> Unit)? = null
    ): SelectBox<T> {
        val select = createSelectBox<T>()
        select.setItems(items.toGdxArray())
        select.selected = property.get()

        select.onChange {
            val oldValue = property.get()
            val newValue = select.selected
            property.set(newValue)
            action?.invoke(newValue, oldValue)
        }
        val row = addControl(text, select, explanation, note, blocked)
        if (default != null && default in select.items) row.default = OptionRow.Default(
            { select.selected != default }, default.toString(), { select.selected = default }
        )
        return select
    }

    private fun <T> createSelectBox() = SelectBox<T>(BaseScreen.skin).apply {
        setMaxListCount(12)
        setAlignment(Align.left)
    }

    /**
     *  Adds a [SelectBox].
     *
     *  **Entries will be translated for you.**
     *
     *  @param action Optional callback, after the value is set, argument is the new value
     *  @see addSelectBox
     */
    fun Table.addTranslatedSelectBox(
        text: String, property: KMutableProperty0<String>, items: Collection<String>,
        explanation: String = "", default: String? = null, note: String? = null, blocked: (() -> String?)? = null,
        action: ((String) -> Unit)? = null
    ) {
        val select = TranslatedSelectBox(items, property.get())
        select.onChange {
            val newValue = select.selected.value
            property.set(newValue)
            action?.invoke(newValue)
        }
        val row = addControl(text, select, explanation, note, blocked)
        if (default != null) row.default = OptionRow.Default(
            { select.selected.value != default }, default, { select.setSelected(default) }
        )
    }

    /**
     *  Adds a [SelectBox], filling the items **asynchronously**.
     *
     *  It will be disabled until the items arrive.
     *  **Entries will only be translated when the item class provides a toString() doing so.**
     *
     *  @param action Optional callback, after the value is set, argument is the new value
     *  @see addSelectBox
     */
    fun <T> Table.addAsyncSelectBox(
        text: String,
        property: KMutableProperty0<T>,
        provider: suspend () -> Flow<T>,
        explanation: String = "",
        default: T? = null,
        note: String? = null,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        action: ((T) -> Unit)? = null
    ) {
        val select = createSelectBox<T>()
        var isLoading = true
        val row = addControl(text, select, explanation, note) { if (isLoading) "Loading..." else null }

        Concurrency.run("Async SelectBox", CoroutineScope(dispatcher)) {
            val items = Array<T>(false, 20)
            provider().collect { items.add(it) }
            launchOnGLThread {
                select.setItems(items)
                val toSelect = property.get()
                // make sure the instance we pass to select is actually contained in the items array, because Gdx' Selection.set uses identity comparisons
                select.selected = items.firstOrNull { it == toSelect } // will default to first entry if `null` is passed
                isLoading = false
                select.onChange {
                    val value = select.selected
                    property.set(value)
                    action?.invoke(value)
                }
                val defaultItem = if (default == null) null else items.firstOrNull { it == default }
                if (defaultItem != null) row.default = OptionRow.Default(
                    { select.selected != defaultItem }, defaultItem.toString(), { select.selected = defaultItem }
                )
                select.invalidateHierarchy()
            }
        }
    }

    /**
     *  Adds a [UncivSlider], generic version. The value is shown beside it.
     *
     *  Requires the caller to retrieve and write back the value.
     *
     *  @param initial Setting value as its original type, will be converted to Float
     *  @param min, [max], [step] - passed to UncivSlider as Float
     *  @param action Callback where you should convert and write back the value, and optionally take further action.
     *         Arguments are the value and the state of isDragging - don't do heavy lifting while it is true.
     */
    fun <T: Number> Table.addSlider(
        text: String, initial: T, min: T, max: T, step: T,
        explanation: String = "", default: T? = null, note: String? = null, blocked: (() -> String?)? = null,
        getTipText: ((Float) -> String)? = null,
        action: (Float, Boolean) -> Unit
    ): UncivSlider {
        // lateinit, otherwise the callback can't capture it, and by the time the callback fires this will be initialized
        lateinit var slider: UncivSlider
        slider = UncivSlider(
            min.toFloat(), max.toFloat(), step.toFloat(),
            initial = initial.toFloat(),
            tipType = UncivSlider.TipType.None,
            getTipText = getTipText
        ) {
            action(it, slider.isDragging)
        }
        val row = addControl(text, slider, explanation, note, blocked)
        if (default != null) {
            // Both as rounded by the slider
            val current = slider.value
            slider.value = default.toFloat()
            val defaultValue = slider.value
            val defaultText = slider.getValueText()
            slider.value = current
            row.default = OptionRow.Default({ slider.value != defaultValue }, defaultText) {
                slider.value = defaultValue
                action(defaultValue, false)
            }
        }
        return slider
    }

    /**
     *  Adds a [UncivSlider], Float property.
     *
     *  Handles value retrieval and writeback for you.
     *
     *  @param property A reference to a Float field to link to the slider value
     *  @param min, [max], [step] - passed to UncivSlider
     *  @param action Callback only called when not dragging, optional (the value will be written automatically)
     */
    fun Table.addSlider(
        text: String, property: KMutableProperty0<Float>,
        min: Float, max: Float, step: Float = 1f,
        explanation: String = "", default: Float? = null, note: String? = null, blocked: (() -> String?)? = null,
        getTipText: ((Float) -> String)? = null,
        action: (Float) -> Unit = {}
    ) = addSlider(text, property.get(), min, max, step, explanation, default, note, blocked, getTipText) { value, dragging ->
        property.set(value)
        if (!dragging) action(value)
    }

    /** Wrap something in a [Table] and add it to the receiver as single-cell row.
     *
     *  @receiver Destination [Table]
     *  @param newRow If set, the new Cell will get `.fillX().colspan(2).row()`
     *  @param block Has the wrapper table as receiver, so you simply build with add(*) or any of the [OptionsPopupHelpers] methods.
     *  @return The new [Cell] containing the wrapped result
     */
    fun Table.addWrapped(newRow: Boolean = true, block: Table.() -> Unit): Cell<Table> {
        val cell = add(Table().apply {
            block()
        })
        if (newRow) cell.fillX().colspan(2).row()
        return cell
    }

    /** Reload the [OptionsPopup] after major changes (resolution, tileset, language, font) */
    fun reloadWorldAndOptions() {
        val popup = UncivGame.Current.screen?.stage?.actors?.filterIsInstance<OptionsPopup>()?.lastOrNull()
        if (popup != null && popup.isResetting) {
            popup.needsReload = true
            return
        }
        popup?.rememberPosition()
        Concurrency.run("Reload from options") {
            withGLContext {
                // We have to run setSkin before the screen is rebuild else changing skins
                // would only load the new SkinConfig after the next rebuild
                BaseScreen.setSkin()
            }
            // Rendering type may have changed - screens rebuilt below pick up the new shared batch.
            // The old batch is deliberately not disposed: the outgoing screen's stage may still draw with it
            // until it is replaced, and disposing it makes that draw crash with "No buffer allocated!"
            // Example: In main menu resume; Go back to main menu, change language; Resume again.
            withGLContext { BaseScreen.recreateBatch() }
            val screen = UncivGame.Current.screen
            if (screen is WorldScreen) {
                UncivGame.Current.reloadWorldscreen()
            } else if (screen is MainMenuScreen) {
                withGLContext {
                    UncivGame.Current.replaceCurrentScreen{ MainMenuScreen() }
                }
            }
            withGLContext {
                UncivGame.Current.screen?.openOptionsPopup(activePage, withDebug = popup?.withDebug == true)
            }
        }
    }

    /** Reload the [OptionsPopup] after changes that require a fresh layout.
     *
     *  If [force] is `true`, it will always close and reopen the OptionsPopup.
     *  If [force]`false`, it does nothing if any Popup (which can only be this one) is still open after a short delay and context yield.
     *  Reason: A resize _might_ relaunch the parent screen ([MainMenuScreen] is [RecreateOnResize]) and thus close this Popup - or not.
     */
    fun reopenOptions(force: Boolean = false) {
        Concurrency.run("Reload from options") {
            delay((if (force) 0 else 100).milliseconds)
            withGLContext {
                val screen = UncivGame.Current.screen ?: return@withGLContext
                val page = activePage // Must be fetched before force-closing the current OptionsPopup
                if (force) (screen.activePopup as? OptionsPopup)?.close()
                if (screen.hasOpenPopups()) return@withGLContext // e.g. Orientation auto to fixed while auto is already the new orientation
                screen.openOptionsPopup(page)
            }
        }
    }
}
