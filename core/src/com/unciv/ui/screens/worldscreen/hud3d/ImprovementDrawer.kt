package com.unciv.ui.screens.worldscreen.hud3d

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.logic.map.mapunit.actions.UnitActionProblems
import com.unciv.logic.map.tile.ImprovementBuildingProblem
import com.unciv.models.UncivSound
import com.unciv.models.ruleset.tech.Technology
import com.unciv.models.ruleset.tile.TileImprovement
import com.unciv.models.ruleset.unique.UniqueType
import com.unciv.models.stats.Stats
import com.unciv.models.translations.tr
import com.unciv.ui.components.SmallButtonStyle
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.setFontSize
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.KeyCharAndCode
import com.unciv.ui.components.input.KeyShortcutDispatcher
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.pickerscreens.ImprovementPickerScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.view.MapUnitView
import com.unciv.view.TileView
import com.unciv.view.hasMovement
import kotlin.math.roundToInt

/**
 * Contextual side drawer for constructing tile improvements right beside the 3D map.
 * Reuses [ImprovementPickerScreen.canReport] and prominently surfaces one-click clear-and-build
 * alongside live tile yield diffs, maintenance, and research shortcuts.
 */
class ImprovementDrawer(
    worldScreen: WorldScreen,
    private val tile: TileView,
    private val unit: MapUnitView,
    private val onAccept: () -> Unit
) : ContextualDrawer(worldScreen, "Construct improvement", preferredWidth = 420f) {

    private val ruleset = tile.getRuleset()
    private val civ = unit.civ()
    private val lastTerrainName = tile.getAllTerrains().last().name
    private val canRemoveLastTerrain = (Constants.remove + lastTerrainName) in ruleset.tileImprovements
    private val maxErasForward = ruleset.modOptions.constants.maxImprovementTechErasForward.takeUnless { it < 0 } ?: Int.MAX_VALUE

    init {
        rebuild()
        val fullPickerBtn = "Full picker".toTextButton(SmallButtonStyle()).apply {
            onClick {
                closeDrawer()
                worldScreen.game.pushScreen { ImprovementPickerScreen(tile, unit, onAccept) }
            }
        }
        setFooterButtons(left = listOf(fullPickerBtn))
    }

    override fun isStillValid(): Boolean =
        worldScreen.canChangeState &&
            !unit.hasDisappeared() &&
            unit.civ() == worldScreen.selectedGameView.civView &&
            unit.getTile() == tile &&
            unit.hasMovement() &&
            !tile.isMarkedForCreatesOneImprovement()

    private fun accept(improvement: TileImprovement?, secondImprovement: TileImprovement? = null) {
        if (improvement == null || !isStillValid()) {
            closeDrawer()
            return
        }
        if (improvement.name == Constants.cancelImprovementOrder) {
            unit.tryStopWorkingOnImprovement()
        } else {
            // Always call tryStartWorkingOnImprovement when queueing a secondImprovement even if the first is in progress
            if (secondImprovement != null || improvement.name != tile.improvementInProgress) {
                unit.tryStartWorkingOnImprovement(improvement, secondImprovement)
            }
            unit.tryResetAction()
            onAccept()
        }
        closeDrawer()
    }

    private fun research(tech: Technology) {
        if (!worldScreen.canChangeState || !civ.tryResearch(tech.name)) return
        worldScreen.game.settings.addCompletedTutorialTask("Pick technology")
        worldScreen.shouldUpdate = true
        rebuild()
    }

    private fun plainLabel(alreadyTranslated: String, color: Color, fontSize: Int): Label =
        Label(alreadyTranslated, BaseScreen.skin).apply {
            this.color = color
            setFontSize(fontSize)
        }

    private fun rebuild() {
        bodyTable.clearChildren()

        // Current tile header & live yields
        val currentStats = tile.getShownTileStats(civ)
        val tileSummary = Table()
        val terrainText = tile.getAllTerrains().joinToString(" / ") { it.name.tr() }
        tileSummary.add(plainLabel(terrainText, Hud3D.ivory, 14)).left().expandX()
        tileSummary.add(buildStatsTable(currentStats)).right()
        bodyTable.add(tileSummary).growX().padBottom(6f).row()
        bodyTable.addSeparator(Hud3D.line, height = 1f).padBottom(6f)

        val candidates = ArrayList<Pair<TileImprovement, DrawerProblemReport>>()
        for (improvement in ruleset.tileImprovements.values) {
            if (improvement.turnsToBuild == -1 && improvement.name != Constants.cancelImprovementOrder) continue
            if (improvement.name == tile.improvement) continue
            if (!unit.canBuildImprovement(improvement)) continue
            val report = analyzeProblems(improvement) ?: continue
            candidates.add(improvement to report)
        }

        // Whatever needs several more technologies doesn't matter now, the full picker has it all
        fun isFarAway(report: DrawerProblemReport): Boolean {
            val tech = report.researchableTech?.name ?: return false
            return !civ.isPlannedToBeResearched(tech) && civ.getPathToTech(tech).size > 1
        }
        if (candidates.any { !isFarAway(it.second) })
            candidates.removeAll { isFarAway(it.second) }

        // Order: directly buildable first, then one-click clear-and-build, then researchable/blocked
        candidates.sortBy { (_, report) ->
            when {
                report.isEmpty() -> 0
                report.isQueueable() -> 1
                else -> 2
            }
        }

        for ((improvement, report) in candidates) {
            addImprovementRow(improvement, report)
        }
    }

    private fun addImprovementRow(improvement: TileImprovement, report: DrawerProblemReport) {
        val rowTable = Table().apply { pad(4f, 2f, 4f, 2f) }
        rowTable.add(ImageGetter.getImprovementPortrait(improvement.name, 28f)).size(28f).padRight(8f).top()

        val infoTable = Table().apply { left() }
        val baseTurns = if (tile.improvementInProgress == improvement.name) tile.turnsToImprovement
        else unit.getTurnsToBuild(improvement)
        val totalTurns = if (report.isQueueable()) {
            val removal = report.removalImprovement!!
            val removalTurns = if (tile.improvementInProgress == removal.name) tile.turnsToImprovement
            else unit.getTurnsToBuild(removal)
            removalTurns + baseTurns
        } else baseTurns

        val titleText = buildString {
            append(improvement.name.tr(true))
            if (totalTurns > 0) append(" - $totalTurns${Fonts.turn}")
        }
        infoTable.add(plainLabel(
            titleText,
            if (tile.improvementInProgress == improvement.name) Color.GREEN else Hud3D.ivory,
            15
        )).left().row()

        val diffStats = tile.getStatDiffForAlternative(setImprovement = improvement)
        diffStats.add(tile.getImprovementMaintenance(improvement, civ))
        val subLine = Table().apply { left() }
        subLine.add(buildStatsTable(diffStats)).left()
        val resource = tile.getViewableResource(civ)
        if (resource != null && resource.isImprovedBy(improvement.name)) {
            subLine.add("Provides [${resource.name}]".toLabel(Hud3D.gold, 12)).padLeft(6f)
        }
        infoTable.add(subLine).left().row()

        fun addHint(alreadyTranslated: String) {
            infoTable.add(plainLabel(alreadyTranslated, MenuFrame.secondaryText, 12).apply {
                wrap = true
                setAlignment(Align.left)
            }).growX().left().row()
        }
        val currentImprovement = tile.improvement
        if (currentImprovement != null && !improvement.isRoad() && !improvement.name.startsWith(Constants.remove)
                && improvement.name != Constants.cancelImprovementOrder)
            addHint("Replaces [$currentImprovement]".tr())
        if (ImprovementPickerScreen.isOutOfWorkRange(improvement, tile, diffStats))
            addHint("Not in city work range".tr())

        val researchableTech = report.researchableTech
        val offersResearch = researchableTech != null && worldScreen.canChangeState && !tile.isMarkedForCreatesOneImprovement()
            && (civ.isPlannedToBeResearched(researchableTech.name) || civ.canResearch(researchableTech.name))

        if (report.isQueueable()) {
            infoTable.add("${Constants.remove}[${lastTerrainName}] first".toLabel(MenuFrame.secondaryText, 12)).left().row()
        } else if (!report.isEmpty()) {
            // The button below says so already
            val reasons = if (offersResearch) report.reasons - "Research [${researchableTech!!.name}] first" else report.reasons
            if (reasons.isNotEmpty()) addHint(reasons.joinToString(", ") { it.tr() })
        }

        // Action bar placed neatly inside the info column so narrow 1000x600 drawers never clip right-hand buttons
        val actionBar = Table().apply { left() }
        val tileMarkedNow = tile.isMarkedForCreatesOneImprovement()
        val canAct = isStillValid()
        when {
            tile.improvementInProgress == improvement.name -> {
                actionBar.add("Current construction".toLabel(Color.GREEN, 12)).left()
            }
            tileMarkedNow -> Unit
            report.isEmpty() && canAct -> {
                val buildBtn = "Pick now!".toTextButton(SmallButtonStyle()).apply {
                    onActivation { accept(improvement) }
                    val shortcutKey = ImprovementPickerScreen.getShortcutKey(improvement, tile, unit)
                    if (shortcutKey != null) {
                        // Before the unit's own actions, or "M" would automate the worker instead of building a mine
                        keyShortcuts.add(KeyShortcutDispatcher.KeyShortcut(KeyboardBinding.None, KeyCharAndCode(shortcutKey), priority = 2))
                        addTooltip(KeyCharAndCode(shortcutKey))
                    }
                }
                actionBar.add(buildBtn).left()
            }
            report.isQueueable() && canAct -> {
                val removal = report.removalImprovement!!
                val clearAndBuildBtn = "Clear & build".toTextButton(SmallButtonStyle()).apply {
                    color = Color(0.75f, 1f, 0.75f, 1f)
                    onActivation { accept(removal, improvement) }
                }
                actionBar.add(clearAndBuildBtn).left()
            }
            report.researchableTech != null -> {
                val tech = report.researchableTech!!
                if (civ.isPlannedToBeResearched(tech.name)) {
                    val turns = civ.turnsToTechWithPrerequisites(tech.name)
                    actionBar.add("Researching [${tech.name}]: [$turns] turns".toLabel(Hud3D.gold, 12)).left()
                } else if (worldScreen.canChangeState && civ.canResearch(tech.name)) {
                    val techTurns = civ.turnsToTechWithPrerequisites(tech.name)
                    val techBtn = plainTextButton("Research [${tech.name}]".tr() + " - $techTurns${Fonts.turn}").apply {
                        onActivation(UncivSound.Paper) { research(tech) }
                    }
                    actionBar.add(techBtn).left()
                }
            }
        }
        if (actionBar.hasChildren()) infoTable.add(actionBar).left().padTop(4f).row()

        rowTable.add(infoTable).expandX().fillX().left()
        bodyTable.add(rowTable).growX().row()
        bodyTable.addSeparator(Hud3D.line, height = 1f).pad(2f, 0f, 2f, 0f)
    }

    private fun plainTextButton(alreadyTranslated: String): com.badlogic.gdx.scenes.scene2d.ui.TextButton =
        com.badlogic.gdx.scenes.scene2d.ui.TextButton(alreadyTranslated, SmallButtonStyle())

    private fun buildStatsTable(stats: Stats): Table {
        val t = Table()
        for ((key, value) in stats) {
            val rounded = (value * 10).roundToInt() * 0.1f
            if (rounded == 0f) continue
            t.add(ImageGetter.getStatIcon(key.name)).size(16f).padRight(2f)
            val prefix = if (rounded > 0) "+" else ""
            val lbl = plainLabel("$prefix${rounded.tr()}", if (rounded < 0) Color.CORAL else Color.WHITE, 13)
            t.add(lbl).padRight(6f)
        }
        return t
    }

    private class DrawerProblemReport {
        var removalImprovement: TileImprovement? = null
        var canRemoveNow: Boolean = false
        var researchableTech: Technology? = null
        val reasons = ArrayList<String>()
        fun isEmpty() = reasons.isEmpty() && removalImprovement == null
        fun isQueueable() = removalImprovement != null && canRemoveNow && reasons.isEmpty()
    }

    private fun analyzeProblems(improvement: TileImprovement, mayRemoveLastTerrain: Boolean = canRemoveLastTerrain): DrawerProblemReport? {
        val report = DrawerProblemReport()
        var problems = tile.getImprovementBuildingProblems(improvement, unit)
        var suggestRemoval = false
        if (!ImprovementPickerScreen.canReport(problems) && mayRemoveLastTerrain) {
            problems = tile.getImprovementBuildingProblems(improvement, unit, pretendLastTerrainRemoved = true)
            if (!ImprovementPickerScreen.canReport(problems)) return null
            suggestRemoval = true
        }
        if (!ImprovementPickerScreen.canReport(problems)) return null

        if (suggestRemoval) {
            val removalName = Constants.remove + lastTerrainName
            val removal = ruleset.tileImprovements[removalName]
            if (removal != null) {
                report.removalImprovement = removal
                val removalProblems = analyzeProblems(removal, mayRemoveLastTerrain = false)
                report.canRemoveNow = removalProblems?.isEmpty() == true && unit.canBuildImprovement(removal)
                if (!report.canRemoveNow) {
                    if (removalProblems != null && removalProblems.reasons.isNotEmpty()) {
                        report.reasons.addAll(removalProblems.reasons)
                        if (report.researchableTech == null) report.researchableTech = removalProblems.researchableTech
                    } else {
                        report.reasons.add("${Constants.remove}[${lastTerrainName}] first")
                    }
                }
            }
        }

        if (ImprovementBuildingProblem.MissingTech in problems) {
            val maxEraNumber = if (maxErasForward == Int.MAX_VALUE) Int.MAX_VALUE else civ.getEra().eraNumber
            for (tech in improvement.requiredTechnologies(ruleset)) {
                val techEra = tech?.era(ruleset) ?: continue
                if (civ.isResearched(tech.name)) continue
                if (techEra.eraNumber > maxEraNumber) return null
                report.reasons.add("Research [${tech.name}] first")
                if (report.researchableTech == null) report.researchableTech = tech
            }
        }
        if (ImprovementBuildingProblem.OutsideBorders in problems)
            report.reasons.add(UnitActionProblems.insideEmpire)
        if (ImprovementBuildingProblem.NotJustOutsideBorders in problems)
            report.reasons.add("Have this tile close to your borders")
        if (ImprovementBuildingProblem.MissingResources in problems) {
            for (unique in improvement.getMatchingUniques(UniqueType.ConsumesResources)) {
                val res = unique.params[1]
                if (civ.getResourceAmount(res) < unique.params[0].toInt())
                    report.reasons.add("Acquire more [$res]")
            }
            for ((res, amount) in unit.getStockpiledResourceRequirements(improvement)) {
                if (civ.getResourceAmount(res) < amount)
                    report.reasons.add("Acquire more [$res]")
            }
        }

        return report
    }
}
