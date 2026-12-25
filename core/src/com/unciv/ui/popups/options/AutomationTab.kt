package com.unciv.ui.popups.options

import com.unciv.GUI
import com.unciv.models.metadata.GameSettings

internal class AutomationTab(
    optionsPopup: OptionsPopup
): OptionsPopupTab(optionsPopup) {
    override fun lateInitialize() {
        val defaults = defaultSettings
        addHeader("Cities")
        addCheckbox("Auto-assign city production", settings::autoAssignCityProduction,
            "Cities choose what to build next when they have nothing left to do.", defaults.autoAssignCityProduction, updateWorld = true) {
            allCitiesChooseNextConstruction(it)
        }
        addCheckbox("Auto-assign specialists in new cities", settings::autoAssignSpecialistsInNewCities,
            "New cities decide by themselves which citizens work as specialists.", defaults.autoAssignSpecialistsInNewCities)
        addCheckbox("Cities auto-bombard at end of turn", settings::citiesAutoBombardAtEndOfTurn,
            "Cities that have not attacked shoot at an enemy in range.", defaults.citiesAutoBombardAtEndOfTurn)

        addHeader("Workers")
        addCheckbox("Auto-build roads", settings::autoBuildingRoads,
            "Automated workers connect your cities. When off, they only build roads you order.", defaults.autoBuildingRoads)
        addCheckbox("Automated workers replace improvements", settings::automatedWorkersReplaceImprovements,
            "Automated workers may tear down an improvement to build a better one.", defaults.automatedWorkersReplaceImprovements)
        addCheckbox("Stop automated workers from removing vegetation terrain", settings::stopAutomatedWorkersRemoveVegetation,
            "Keeps forests, jungles and marshes.", defaults.stopAutomatedWorkersRemoveVegetation)

        addHeader("Units")
        addCheckbox("Automated units move on turn start", settings::automatedUnitsMoveOnTurnStart,
            "They move before you do. When off, they move when you end your turn.", defaults.automatedUnitsMoveOnTurnStart, updateWorld = true)
        addCheckbox("Automated units can upgrade", settings::automatedUnitsCanUpgrade,
            "They spend your gold on upgrades.", defaults.automatedUnitsCanUpgrade)
        addSelectBox("Automatically choose promotions", settings::automaticPromotions, GameSettings.AutomaticPromotions.entries,
            "Which units pick their promotions without asking you.", defaults.automaticPromotions)

        addHeader("AutoPlay")
        addCheckbox("Show AutoPlay button", settings.autoPlay::showAutoPlayButton,
            "Adds a button beside 'Next turn' that lets the computer play for you.", defaults.autoPlay.showAutoPlayButton, updateWorld = true) {
            GUI.getWorldScreenIfActive()?.autoPlay?.stopAutoPlay()
        }
        addCheckbox("AutoPlay until victory", settings.autoPlay::autoPlayUntilEnd,
            "The computer plays on until someone has won or you stop it.", defaults.autoPlay.autoPlayUntilEnd)
        addSlider("Multi-turn AutoPlay amount", settings.autoPlay.autoPlayMaxTurns, 1, 200, 1,
            "How many turns the computer plays before it is your turn again.", defaults.autoPlay.autoPlayMaxTurns,
            blocked = { if (settings.autoPlay.autoPlayUntilEnd) "Not used while AutoPlay goes on until victory." else null }
        ) { value, _ ->
            settings.autoPlay.autoPlayMaxTurns = value.toInt()
        }

        super.lateInitialize()
    }

    private fun allCitiesChooseNextConstruction(shouldAutoAssignCityProduction: Boolean) {
        if (!shouldAutoAssignCityProduction) return
        val worldScreen = GUI.getWorldScreenIfActive() ?: return
        if (!worldScreen.selectedGameView.civView.isCurrentPlayer() || !worldScreen.selectedGameView.civView.isHuman()) return
        for (city in worldScreen.gameInfo.getCurrentPlayerCivilization().cities) {
            city.cityConstructions.chooseNextConstruction()
        }
    }
}
