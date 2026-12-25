package com.unciv.ui.popups.options

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.GUI
import com.unciv.models.metadata.GameSettings
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.ActivationTypes
import com.unciv.ui.components.input.ActorAttachments
import com.unciv.ui.components.input.KeyCharAndCode
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.ExpanderTab
import com.unciv.ui.components.widgets.KeyCapturingButton
import com.unciv.ui.popups.ConfirmPopup

internal class ControlsTab(
    optionsPopup: OptionsPopup
): OptionsPopupTab(optionsPopup) {
    private val keyBindings = settings.keyBindings

    private lateinit var keyButtons: LinkedHashMap<KeyboardBinding.Category, LinkedHashMap<KeyboardBinding, KeyCapturingButton>>
    /** Created together with their buttons, as those in closed sections can't be found otherwise */
    private val keyRows = ArrayList<OptionRow>()

    override fun lateInitialize() {
        addMouseControls()
        addPressTiming()
        if (GUI.keyboardAvailable) addKeys()
        super.lateInitialize()
    }

    override fun getOptionRows(): List<OptionRow> = (super.getOptionRows() + keyRows).distinct()

    private fun addMouseControls() {
        addHeader("Map")
        if (Gdx.app.type == Application.ApplicationType.Desktop) {
            addCheckbox("Map mouse auto-scroll", settings::mapAutoScroll,
                "The map moves when the mouse touches the edge of the screen.", defaultSettings.mapAutoScroll, updateWorld = true) {
                if (GUI.isWorldLoaded())
                    GUI.getMap().isAutoScrollEnabled = it
            }
            addSlider("Map panning speed", settings::mapPanningSpeed, 0.2f, 25f, 0.2f,
                "How fast keys and the edges of the screen move the map.", defaultSettings.mapPanningSpeed) {
                if (GUI.isWorldLoaded())
                    GUI.getMap().mapPanningSpeed = settings.mapPanningSpeed
            }
        }
        addSlider("Max zoom out", settings::maxWorldZoomOut, 2f, 6f, 1f,
            "How much of the world can be seen at once. Far out, large maps need a fast computer.", defaultSettings.maxWorldZoomOut) {
            if (GUI.isWorldLoaded())
                GUI.getMap().reloadMaxZoom()
        }
    }

    private fun addPressTiming() {
        addHeader("Clicks")
        val testButton = "Test area".toTextButton()
        fun reloadSettings() = ActorAttachments.get(testButton).reloadSettings()

        addSlider("Long press delay", settings::longPressDelay, 0.2f, 4f, 0.1f,
            "After how many seconds holding counts as a long press.", defaultSettings.longPressDelay) { reloadSettings() }
        addSlider("Double tap interval", settings::multiTapInterval, 0.15f, 1f, 0.05f,
            "Two clicks within this many seconds are a double click.", defaultSettings.multiTapInterval) { reloadSettings() }

        fun onActivation(type: ActivationTypes, text: String) = testButton.run {
            onActivation(type, noEquivalence = true) {
                clearActions()
                setText(text.tr())
                addAction(Actions.sequence(
                    Actions.delay(3f),
                    Actions.run { setText("Test area".tr()) }
                ))
            }
        }
        onActivation(ActivationTypes.Tap, "Single tap")
        onActivation(ActivationTypes.RightClick, "Right-click")
        onActivation(ActivationTypes.Doubletap, "Double-click")
        onActivation(ActivationTypes.Longpress, "Long press")
        addControl("Try it", testButton, "Shows what your clicks here count as.")
        addCheckbox("Show long-press indicators", settings.showLongPressIndicators.toBoolean(),
            "Marks buttons that do something else when held or right-clicked.", defaultSettings.showLongPressIndicators.toBoolean()) {
            settings.showLongPressIndicators = GameSettings.LongPressIndicatorSetting.of(it)
        }
    }

    private fun addKeys() {
        addHeader("Keys")
        val hint = "Point at a key with the mouse and press the new one. Double-click its icon to get the default back.".toLabel(Color.LIGHT_GRAY, 15)
        hint.wrap = true
        add(hint).colspan(2).growX().pad(4f, 20f, 8f, 8f).row()

        keyButtons = createKeyButtons()
        for ((category, bindings) in keyButtons) {
            val rows = Table()
            for ((binding, button) in bindings) {
                button.current = keyBindings[binding]
                val row = rows.addControl(binding.label, button)
                // No default for the row, as resetting a page should not lose these
                keyRows += row
            }
            add(ExpanderTab(
                category.label,
                startsOutOpened = false,
                defaultPad = 0f,
                headerPad = 5f,
                persistenceID = "KeyBindings." + category.name
            ) {
                it.add(rows).growX()
            }).colspan(2).growX().pad(2f, 6f, 4f, 0f).row()
        }
        markConflicts()

        val resetButton = "Reset all keys".toTextButton()
        resetButton.onClick {
            ConfirmPopup(optionsPopup.stageToShowOn, "Do you want to set all keys back to their defaults?", "Reset") {
                for ((binding, button) in keyButtons.values.flatMap { it.entries }) {
                    button.current = binding.defaultKey
                    keyBindings[binding] = binding.defaultKey
                }
                markConflicts()
            }.open(true)
        }
        keyRows += addControl("All keys", resetButton, "Sets all keys back to their defaults.")
    }

    private fun createKeyButtons(): LinkedHashMap<KeyboardBinding.Category, LinkedHashMap<KeyboardBinding, KeyCapturingButton>> {
        // We want: For each category, sorted by their translated label,
        //     a sorted (by translated label) collection of all visible bindings in that category,
        //     associated with the actual UI widget (a KeyCapturingButton),
        //     and we want to easily index that by binding, so it should be a order-preserving map.
        val collator = settings.getCollatorFromLocale()
        return KeyboardBinding.entries.asSequence()
            .filterNot { it.hidden }
            .groupBy { it.category }  // Materializes a Map<Category,List<KeyboardBinding>>
            .asSequence()
            .map { (category, bindings) ->
                category to bindings.asSequence()
                    .sortedWith(compareBy(collator) { it.label.tr() })  // sort bindings within each category
                    .map { it to createKeyButton(it) }  // associate would materialize a map
                    .toMap(LinkedHashMap())  // Stuff into a map that preserves our sorted order
            }
            .sortedWith(compareBy(collator) { it.first.label.tr() })  // sort the categories
            .toMap(LinkedHashMap())
    }

    private fun createKeyButton(binding: KeyboardBinding) = KeyCapturingButton(binding.defaultKey) {
        keyBindings[binding] = it
        markConflicts()
    }

    private fun markConflicts() {
        for ((category, bindings) in keyButtons) {
            val scope = category.checkConflictsIn()
            if (scope.none()) continue

            val usedKeys = mutableSetOf<KeyCharAndCode>()
            val conflictingKeys = mutableSetOf<KeyCharAndCode>()
            val widgetsInScope = scope
                .mapNotNull { keyButtons[it] }
                .flatMap { scopeMap -> scopeMap.map { it.key.category to it.value } }

            for ((scopeCategory ,widget) in widgetsInScope) {
                val key = widget.current
                // We shall not use any key of a different category in scope,
                // nor use a key within this category twice - if this category _is_ in scope.
                if (key in usedKeys || scopeCategory != category)
                    conflictingKeys += key
                else
                    usedKeys += key
            }

            for (widget in bindings.values) {
                widget.markConflict = widget.current in conflictingKeys
            }
        }
    }
}
