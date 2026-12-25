package com.unciv.ui.popups.options

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onChange
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.UncivTextField
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.popups.Popup

internal class GameplayTab(
    optionsPopup: OptionsPopup
) : OptionsPopupTab(optionsPopup) {
    override fun lateInitialize() {
        addHeader("Turns")
        addCheckbox("Check for idle units", settings::checkForDueUnits,
            "Units that still need orders are pointed out before the turn can end.",
            defaultSettings.checkForDueUnits, updateWorld = true)
        addCheckbox("'Next unit' button cycles idle units", settings::checkForDueUnitsCycles,
            "Skipping to the next unit keeps the current one waiting for orders. When off, it counts as done for this turn.",
            defaultSettings.checkForDueUnitsCycles, updateWorld = true)
        addCheckbox("Auto Unit Cycle", settings::autoUnitCycle,
            "Selects the next idle unit as soon as the current one has nothing left to do.",
            defaultSettings.autoUnitCycle, updateWorld = true)
        addCheckbox("Cycle idle units by distance", settings::alternateUnitCycleOrder,
            "The next unit is the closest one, so the view moves around less.",
            defaultSettings.alternateUnitCycleOrder, updateWorld = true)
        addCheckbox("Ask for confirmation when pressing next turn", settings::confirmNextTurn,
            "Prevents ending a turn by accident.", defaultSettings.confirmNextTurn)

        addHeader("Units")
        val hasMouse = Gdx.app.type == Application.ApplicationType.Desktop
        addCheckbox(if (hasMouse) "Move units with a single click" else "Move units with a single tap", settings::singleTapMove,
            "A selected unit moves at once when you choose a tile it can reach this turn. When off, you confirm the move with a button.",
            defaultSettings.singleTapMove)
        addCheckbox(if (hasMouse) "Move units by holding the mouse button" else "Move units with a long tap", settings::longTapMove,
            "Holding the mouse button or a finger on a tile sends the selected unit there.", defaultSettings.longTapMove)
        addCheckbox("Show unit movement arrows", settings::showUnitMovements,
            "Arrows show where units have moved and where they are going.", defaultSettings.showUnitMovements, updateWorld = true)
        addCheckbox("Use circles to indicate movable tiles", settings::useCirclesToIndicateMovableTiles,
            "Marks the tiles a unit can reach with circles instead of coloring them.",
            defaultSettings.useCirclesToIndicateMovableTiles, updateWorld = true)
        addCheckbox("Show suggested city locations for units that can found cities", settings::showSettlersSuggestedCityLocations,
            "Marks good places for a city while a Settler is selected.",
            defaultSettings.showSettlersSuggestedCityLocations, updateWorld = true)

        addHeader("Help")
        addCheckbox("Show tutorials", settings::showTutorials,
            "Explains things when they come up for the first time, and lists tasks to try.", defaultSettings.showTutorials, updateWorld = true)
        addResetTutorials()

        addHeader("Trade")
        addCheckbox("Order trade offers by amount", settings::orderTradeOffersByAmount,
            "Lists what there is most of first. When off, offers are sorted by name.", defaultSettings.orderTradeOffersByAmount)

        addHeader("Saving")
        addSelectBox("Turns between autosaves", settings::turnsBetweenAutosaves, listOf(1, 2, 5, 10, 20, 50, 100, 1000),
            "How often the game is saved by itself.", defaultSettings.turnsBetweenAutosaves)
        addAutosaveField()

        super.lateInitialize()
    }

    private fun addResetTutorials() {
        val resetTutorialsButton = "Reset tutorials".toTextButton()
        resetTutorialsButton.onClick {
            ConfirmPopup(
                optionsPopup.stageToShowOn,
                "Do you want to reset completed tutorials?",
                "Reset"
            ) {
                settings.tutorialsShown.clear()
                settings.tutorialTasksCompleted.clear()
                resetTutorialsButton.setText("Done!".tr())
                resetTutorialsButton.clearListeners()
            }.open(true)
        }
        addControl("Completed tutorials", resetTutorialsButton, "Shows all tutorials and tasks again, as if this was your first game.")
    }

    private fun addAutosaveField() {
        val field = UncivTextField.Numeric("Number", settings.maxAutosavesStored, integerOnly = true)
        field.onChange {
            val number = field.value?.toInt()
            field.color = if (number == null || number <= 0) Color.SCARLET else Color.WHITE
            if (number != null && number > 0) settings.maxAutosavesStored = number
        }
        val row = addControl("Number of autosave files stored", field,
            "Older ones are deleted. More than 200 may take a lot of space on your device.")
        val default = defaultSettings.maxAutosavesStored
        row.default = OptionRow.Default({ settings.maxAutosavesStored != default }, default.tr()) {
            field.value = default
            field.color = Color.WHITE
            settings.maxAutosavesStored = default
        }
    }
}
