package com.unciv.ui.screens.victoryscreen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.logic.civilization.Civilization
import com.unciv.models.ruleset.Milestone
import com.unciv.models.ruleset.MilestoneType
import com.unciv.models.ruleset.Victory
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.equalizeColumns
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.TabbedPager
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.cityscreen.CityScreen
import com.unciv.ui.screens.overviewscreen.EmpireOverviewCategories
import com.unciv.ui.screens.pickerscreens.PolicyPickerScreen
import com.unciv.ui.screens.pickerscreens.TechPickerScreen
import com.unciv.ui.screens.worldscreen.WorldScreen

class VictoryScreenOurVictory(
    private val worldScreen: WorldScreen
) : Table(BaseScreen.skin), TabbedPager.IPageExtensions {
    private val header = Table()
    private val stageWidth = worldScreen.stage.width

    init {
        align(Align.top)

        val civView = worldScreen.selectedGameView.civView
        val victoriesToShow = civView.getVictoriesShownInVictoryScreen()

        defaults().pad(10f)
        for (victory in victoriesToShow) {
            header.add("[${victory.name}] Victory".toLabel()).pad(10f)
            add(getColumn(victory, civView.getCiv())).top()
        }

        row()
        for (victory in victoriesToShow) {
            val victoryScreenHeaderLabel = victory.victoryScreenHeader.toLabel()
            victoryScreenHeaderLabel.wrap = true
            add(victoryScreenHeaderLabel).width(stageWidth / 5)
        }

        header.addSeparator(Color.GRAY)
    }

    private fun getColumn(victory: Victory, playerCiv: Civilization): Table {
        val table = Table()
        table.defaults().space(10f)
        var firstIncomplete = true
        for (milestone in victory.milestoneObjects) {
            val completionStatus = when {
                milestone.hasBeenCompletedBy(playerCiv) -> Victory.CompletionStatus.Completed
                firstIncomplete -> {
                    firstIncomplete = false
                    Victory.CompletionStatus.Partially
                }
                else -> Victory.CompletionStatus.Incomplete
            }
            val buttons = milestone.getVictoryScreenButtons(completionStatus, playerCiv)
            // Compute exact untranslated spaceship part keys in matching button order (header + completed + incomplete)
            val partKeys: List<String?> = if (milestone.type == MilestoneType.AddedSSPartsInCapital &&
                completionStatus == Victory.CompletionStatus.Partially
            ) {
                buildList {
                    add(null) // header button
                    for ((part, count) in playerCiv.victoryManager.currentsSpaceshipParts) repeat(count) { add(part) }
                    for ((part, count) in milestone.getIncompleteSpaceshipParts(playerCiv)) repeat(count) { add(part) }
                }
            } else emptyList()

            for ((index, button) in buttons.withIndex()) {
                val isCompletedButton = completionStatus == Victory.CompletionStatus.Completed || button.color == Color.GREEN
                if (!isCompletedButton) {
                    val partKey = partKeys.getOrNull(index)
                    val action = getMilestoneAction(milestone, playerCiv, partKey)
                    if (action != null) {
                        button.onClick(action)
                        button.addTooltip("Open related screen")
                    }
                }
                table.add(button).row()
            }
        }
        return table
    }

    private fun getMilestoneAction(milestone: Milestone, playerCiv: Civilization, spaceshipPartKey: String?): (() -> Unit)? {
        val type = milestone.type ?: return null
        val ruleset = playerCiv.gameInfo.ruleset
        val isSpectator = worldScreen.viewingCiv.isSpectator
        val nonPuppetCapital = playerCiv.cities.firstOrNull { !it.isPuppet && it.isCapital() }
            ?: playerCiv.cities.firstOrNull { !it.isPuppet }

        return when (type) {
            MilestoneType.CompletePolicyBranches -> {
                { worldScreen.game.pushScreen { PolicyPickerScreen(worldScreen.selectedCiv, worldScreen.canChangeState) } }
            }
            MilestoneType.BuiltBuilding, MilestoneType.BuildingBuiltGlobally -> {
                val buildingName = milestone.params.firstOrNull()
                val building = buildingName?.let { ruleset.buildings[it] }
                val requiredTech = building?.requiredTech?.let { ruleset.technologies[it] }
                when {
                    isSpectator && building != null -> {
                        { worldScreen.openCivilopedia(building.makeLink()) }
                    }
                    isSpectator -> {
                        { worldScreen.openEmpireOverview(EmpireOverviewCategories.Cities) }
                    }
                    requiredTech != null && !playerCiv.tech.isResearched(requiredTech.name) -> {
                        { worldScreen.game.pushScreen { TechPickerScreen(worldScreen.selectedCiv, requiredTech) } }
                    }
                    nonPuppetCapital != null && building != null -> {
                        val cityView = worldScreen.selectedGameView.getCityView(nonPuppetCapital);
                        { worldScreen.game.pushScreen { CityScreen(cityView) } }
                    }
                    building != null -> {
                        { worldScreen.openCivilopedia(building.makeLink()) }
                    }
                    else -> {
                        { worldScreen.openEmpireOverview(EmpireOverviewCategories.Cities) }
                    }
                }
            }
            MilestoneType.AddedSSPartsInCapital -> {
                val partUnit = spaceshipPartKey?.let { ruleset.units[it] }
                val requiredTech = partUnit?.requiredTech?.let { ruleset.technologies[it] }
                when {
                    isSpectator && partUnit != null -> {
                        { worldScreen.openCivilopedia(partUnit.makeLink()) }
                    }
                    isSpectator -> {
                        { worldScreen.openEmpireOverview(EmpireOverviewCategories.Stats) }
                    }
                    requiredTech != null && !playerCiv.tech.isResearched(requiredTech.name) -> {
                        { worldScreen.game.pushScreen { TechPickerScreen(worldScreen.selectedCiv, requiredTech) } }
                    }
                    partUnit != null && nonPuppetCapital != null -> {
                        val cityView = worldScreen.selectedGameView.getCityView(nonPuppetCapital);
                        { worldScreen.game.pushScreen { CityScreen(cityView) } }
                    }
                    else -> {
                        { worldScreen.game.pushScreen { TechPickerScreen(worldScreen.selectedCiv) } }
                    }
                }
            }
            MilestoneType.CaptureAllCapitals,
            MilestoneType.DestroyAllPlayers,
            MilestoneType.WinDiplomaticVote -> {
                { worldScreen.openEmpireOverview(EmpireOverviewCategories.Politics) }
            }
            MilestoneType.WorldReligion -> {
                { worldScreen.openEmpireOverview(EmpireOverviewCategories.Religion) }
            }
            MilestoneType.ScoreAfterTimeOut,
            MilestoneType.HaveCountable,
            MilestoneType.MoreCountableThanEachPlayer -> {
                { worldScreen.openEmpireOverview(EmpireOverviewCategories.Stats) }
            }
        }
    }

    override fun activated(index: Int, caption: String, pager: TabbedPager) {
        equalizeColumns(header, this)
    }

    override fun getFixedContent() = header
}
