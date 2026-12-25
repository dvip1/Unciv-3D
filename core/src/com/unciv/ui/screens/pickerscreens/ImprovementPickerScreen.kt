package com.unciv.ui.screens.pickerscreens

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.GUI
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
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.ActivationTypes
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.input.onDoubleClick
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.cityscreen.CityScreen
import com.unciv.view.MapUnitView
import com.unciv.view.TileView
import kotlin.math.roundToInt

class ImprovementPickerScreen(
    private val tile: TileView,
    private val unit: MapUnitView,
    private val onAccept: ()->Unit,
) : PickerScreen() {

    companion object {
        /** Return true if we can report improvements associated with the [problems] (or there are no problems for it at all). */
        fun canReport(problems: Collection<ImprovementBuildingProblem>) = problems.all { it.reportable }

        /** The key to build [improvement], `null` if it has none or if a more advanced one that can be built has the same */
        fun getShortcutKey(improvement: TileImprovement, tile: TileView, unit: MapUnitView): Char? {
            val shortcutKey = improvement.shortcutKey ?: return null
            val ruleset = tile.getRuleset()
            fun getRequiredTechColumn(improvement: TileImprovement) =
                ruleset.technologies[improvement.techRequired]?.column?.columnNumber ?: -1
            val techLevel = getRequiredTechColumn(improvement)
            val isSuperseded = ruleset.tileImprovements.values.asSequence()
                // *other* improvements with same shortcutKey
                .filter { it.shortcutKey == shortcutKey && it != improvement }
                // civ can build it (checks tech researched)
                .filter { tile.getImprovementBuildingProblems(it, unit).isEmpty() }
                // is technologically more advanced, or same tech with alphabetically earlier name (tie-breaking
                // prevents two improvements at the same tech level both registering the same shortcut key,
                // which would trigger accept() twice and cause a spurious "exit game?" dialog)
                .any { getRequiredTechColumn(it) > techLevel
                       || (getRequiredTechColumn(it) == techLevel && it.name < improvement.name) }
            return if (isSuperseded) null else shortcutKey
        }

        /** Whether [improvement] would increase the yield of [tile], but no city is close enough to work it.
         *  @param stats what it would change */
        fun isOutOfWorkRange(improvement: TileImprovement, tile: TileView, stats: Stats) =
            tile.owningCity() != null
                && !improvement.isRoad()
                && stats.max() > 0f
                && !improvement.name.startsWith(Constants.remove)
                && !tile.getExploredTilesInDistance(tile.getRuleset().modOptions.constants.cityWorkRange)
                    .any { it.isCityCenter() && it.getCity()?.isOwnedByViewer() == true }
    }

    private var selectedImprovement: TileImprovement? = null
    private val regularImprovements = Table()
    private val ruleset = tile.getRuleset()
    private val currentPlayerCiv = unit.civ()
    // Support for UniqueType.CreatesOneImprovement
    private val tileMarkedForCreatesOneImprovement = tile.isMarkedForCreatesOneImprovement()
    // Whether removing the top terrain feature is possible at all, so improvements can be checked as if it were removed
    private val lastTerrainName = tile.getAllTerrains().last().name
    private val canRemoveLastTerrain = Constants.remove + lastTerrainName in ruleset.tileImprovements
    private val maxErasForward = ruleset.modOptions.constants.maxImprovementTechErasForward.takeUnless { it < 0 } ?: Int.MAX_VALUE

    private fun accept(improvement: TileImprovement?, secondImprovement: TileImprovement? = null) {
        if (improvement == null || tileMarkedForCreatesOneImprovement) return
        if (improvement.name == Constants.cancelImprovementOrder) {
            unit.tryStopWorkingOnImprovement()
            // no onAccept() - Worker can stay selected
        } else {
            if (improvement.name != tile.improvementInProgress) {
                unit.tryStartWorkingOnImprovement(improvement, secondImprovement)
            }
            unit.tryResetAction() // this is to "wake up" the worker if it's sleeping
            onAccept()
        }
        game.popScreen()
    }

    init {
        setDefaultCloseAction()

        rightSideButton.setText("Pick improvement".tr())
        rightSideButton.onClick {
            accept(selectedImprovement)
        }

        descriptionLabel.onActivation {
            val link = selectedImprovement?.makeLink().orEmpty()
            openCivilopedia(link)
        }
        descriptionLabel.keyShortcuts.add(KeyboardBinding.Civilopedia)

        regularImprovements.defaults().pad(5f)
        fillRegularImprovements()

        val ownerTable = Table()
        if (tile.getOwner() == null) {
            ownerTable.add("Unowned tile".toLabel()).pad(10f)
        } else if (tile.getOwner()!!.isOwnedByViewer()) {
            val button = tile.getCity()!!.name.toTextButton(hideIcons = true)
            button.onClick {
                val cityView = tile.getCity()!!.tryGetCityView() ?: return@onClick
                game.pushScreen { CityScreen(cityView, null, tile) }
            }
            val label = "Tile owned by [${tile.getOwner()!!.civName}] (You)".toLabel()
            label.onClick { openCivilopedia(tile.getOwner()!!.getNation().makeLink()) }
            ownerTable.add(label)
            ownerTable.add(button).padLeft(20f)
            ownerTable.padTop(2.5f) // The button causes the label to have ample padding, just unglue the button from the window border a little
        } else {
            val label = "Tile owned by [${tile.getOwner()!!.civName}] - [${tile.getCity()!!.name}]".toLabel()
            label.onClick { openCivilopedia(tile.getOwner()!!.getNation().makeLink()) }
            ownerTable.add(label).pad(10f)
        }

        topTable.add(ownerTable)
        topTable.row()
        topTable.add(regularImprovements)
    }

    private fun fillRegularImprovements() {
        regularImprovements.clearChildren()
        for (improvement in ruleset.tileImprovements.values) {
            // canBuildImprovement() would allow e.g. great improvements thus we need to exclude them - except cancel
            if (improvement.turnsToBuild == -1 && improvement.name != Constants.cancelImprovementOrder) continue
            if (improvement.name == tile.improvement) continue // also checked by canImprovementBeBuiltHere, but after more expensive tests
            if (!unit.canBuildImprovement(improvement)) continue
            val problemReport = getProblemReport(improvement) ?: continue

            regularImprovements.addImprovementRow(improvement, problemReport)
        }
    }

    private fun Table.addImprovementRow(improvement: TileImprovement, problemReport: ProblemReport) {
        val image = ImageGetter.getImprovementPortrait(improvement.name, 30f)

        var shortcutKey = getShortcutKey(improvement, tile, unit)

        var labelText = improvement.name.tr(true)
        val turnsToBuild = if (tile.improvementInProgress == improvement.name) tile.turnsToImprovement
        else unit.getTurnsToBuild(improvement)

        if (turnsToBuild > 0) labelText += " - $turnsToBuild${Fonts.turn}"
        val tileResource = tile.getViewableResource(currentPlayerCiv)
        val provideResource = tileResource != null && tileResource.isImprovedBy(improvement.name)
        if (provideResource) labelText += "\n" + "Provides [${tileResource.name}]".tr()
        val removeImprovement = (!improvement.isRoad()
            && !improvement.name.startsWith(Constants.remove)
            && improvement.name != Constants.cancelImprovementOrder)
        if (tile.improvement != null && removeImprovement) labelText += "\n" + "Replaces [${tile.improvement}]".tr()

        val statIcons = getStatIconsTable(provideResource, removeImprovement)

        // get benefits of the new improvement
        val stats = tile.getStatDiffForAlternative(setImprovement = improvement)

        // Add per-turn maintenance costs as negative stats.
        stats.add(tile.getImprovementMaintenance(improvement, currentPlayerCiv))

        if (isOutOfWorkRange(improvement, tile, stats))
            labelText += "\n" + "Not in city work range".tr()

        val statsTable = getStatsTable(stats)
        statIcons.add(statsTable).padLeft(13f)

        add(statIcons).align(Align.right)

        val improvementButton = PickerPane.getPickerOptionButton(image, labelText)
        // This is onClick without ActivationTypes.Keystroke equivalence - keys should select *and* close:
        improvementButton.onActivation(type = ActivationTypes.Tap, noEquivalence = true) {
            setDescription(improvement, Color.WHITE)
            pick(improvement.name.tr())
        }

        when {
            improvement.name == tile.improvementInProgress ->
                improvementButton.color = Color.GREEN
            problemReport.isQueueable() ->
                // TODO should be a skin ButtonStyle, this mixes with the style override from disable() below - which is a very wrong approach anyway
                improvementButton.setColor(0.625f, 1f, 0.625f, 1f) // #a0ffa0 - brightened GREEN
        }

        if (!problemReport.isEmpty() || tileMarkedForCreatesOneImprovement) {
            val reason = if (problemReport.isEmpty()) UnitActionProblems.getMarkedTileProblem(tile.improvementInProgress!!)
                else problemReport.proposedSolutions.joinToString("\n") { "{${it.text}}" }
            // The reasons why we can't build this are already in plain sight, except for the marked tile
            if (problemReport.isEmpty()) improvementButton.disable(reason) else improvementButton.disable()
            // Now a little backhanded trick: We want to allow access to information on a disabled improvement
            // isDisabled still prevents the Button class from firing its event, but our own ClickListener bypasses that and is fired from Actor code
            improvementButton.touchable = Touchable.enabled
            improvementButton.addListener(object : ClickListener() {
                override fun clicked(event: InputEvent?, x: Float, y: Float) {
                    setDescription(improvement, Color.LIGHT_GRAY)
                    rightSideButton.disable(reason)
                }
            })
        } else {
            improvementButton.onDoubleClick { accept(improvement) }
            if (shortcutKey != null) {
                // Shortcut keys trigger what onDoubleClick does, not equivalent to single Click:
                improvementButton.keyShortcuts.add(shortcutKey) { accept(improvement) }
                improvementButton.addTooltip(shortcutKey)
                shortcutKey = null // So the explanation actor doesn't bind it again
            }
        }

        add(improvementButton)
        add(getExplanationActor(improvement, problemReport, shortcutKey)).padLeft(10f)
        row()
    }

    /** Sets the PickerPane's description and where in Civilopedia a click on it should go - but not the right side button */
    private fun setDescription(improvement: TileImprovement, color: Color) {
        selectedImprovement = improvement
        descriptionLabel.setText(improvement.getDescription(ruleset))
        descriptionLabel.color = color
    }

    private fun getStatIconsTable(provideResource: Boolean, removeImprovement: Boolean): Table {
        val statIcons = Table()

        // icon for adding the resource by improvement
        if (provideResource) {
            val resourceIcon = ImageGetter.getResourcePortrait(tile.resource!!, 30f) // `!!` is covered by provideResource
            val link = ruleset.tileResources[tile.resource]?.makeLink()
            if (!link.isNullOrEmpty()) resourceIcon.onClick { openCivilopedia(link) }
            statIcons.add(resourceIcon).pad(3f)
        }

        // icon for removing the resource by replacing improvement
        val resource = tile.getViewableResource(currentPlayerCiv)
        if (removeImprovement && tile.improvement != null && resource != null && resource.isImprovedBy(tile.improvement!!)) {
            val resourceIcon = ImageGetter.getResourcePortrait(tile.resource!!, 30f)
            statIcons.add(ImageGetter.getCrossedImage(resourceIcon, 30f))
        }
        return statIcons
    }

    // icons of benefits (food, gold, etc) by improvement
    private fun getStatsTable(stats: Stats): Table {
        val statsTable = Table()
        for ((key, value) in stats) {
            val statValue = (value * 10).roundToInt() * 0.1f
            if (statValue == 0f) continue

            statsTable.add(ImageGetter.getStatIcon(key.name)).size(20f).padRight(3f)

            val valueLabel = statValue.tr().toLabel()
            valueLabel.color = if (statValue < 0) Color.RED else Color.WHITE

            statsTable.add(valueLabel).padRight(13f)
        }
        return statsTable
    }

    /** @property link to Civilopedia
     *  @property tech is missing
     *  @property removal is an improvement that needs to be "built" first, and can be right now */
    private data class ProposedSolution(
        val text: String,
        val link: String? = null,
        val tech: Technology? = null,
        val removal: TileImprovement? = null
    )

    private class ProblemReport {
        var suggestRemoval = false
        var removalImprovement: TileImprovement? = null
        val proposedSolutions = mutableSetOf<ProposedSolution>()
        fun isEmpty() = proposedSolutions.isEmpty()
        fun isQueueable() = removalImprovement != null && proposedSolutions.size == 1
    }

    private fun getProblemReport(improvement: TileImprovement, mayRemoveLastTerrain: Boolean = canRemoveLastTerrain): ProblemReport? {
        val report = ProblemReport()
        var unbuildableBecause = tile.getImprovementBuildingProblems(improvement, unit)
        if (!canReport(unbuildableBecause) && mayRemoveLastTerrain) {
            // Try after pretending to have removed the top terrain layer.
            unbuildableBecause = tile.getImprovementBuildingProblems(improvement, unit, pretendLastTerrainRemoved = true)
            if (!canReport(unbuildableBecause)) return null
            report.suggestRemoval = true
        }
        if (!canReport(unbuildableBecause)) return null

        with(report) {
            if (suggestRemoval) {
                val removalName = Constants.remove + lastTerrainName
                removalImprovement = ruleset.tileImprovements[removalName]
                if (removalImprovement != null) {
                    // Check for removals that need a tech that's not yet researched
                    val cannotRemoveReport = getProblemReport(removalImprovement!!, mayRemoveLastTerrain = false)
                    if (cannotRemoveReport != null) proposedSolutions.addAll(cannotRemoveReport.proposedSolutions)
                    val canRemoveNow = cannotRemoveReport?.isEmpty() == true && unit.canBuildImprovement(removalImprovement!!)
                    proposedSolutions.add(ProposedSolution("${Constants.remove}[${lastTerrainName}] first", removalImprovement!!.makeLink(),
                        removal = removalImprovement.takeIf { canRemoveNow }))
                }
            }

            if (ImprovementBuildingProblem.MissingTech in unbuildableBecause) {
                val maxEraNumber = if (maxErasForward == Int.MAX_VALUE) Int.MAX_VALUE else currentPlayerCiv.getEra().eraNumber
                for (tech in improvement.requiredTechnologies(ruleset)) {
                    val techEra = tech?.era(ruleset) ?: continue
                    if (currentPlayerCiv.isResearched(tech.name)) continue
                    if (techEra.eraNumber > maxEraNumber) return null
                    proposedSolutions.add(ProposedSolution("Research [${tech.name}] first", tech.makeLink(), tech = tech))
                }
            }
            if (ImprovementBuildingProblem.NotJustOutsideBorders in unbuildableBecause)
                proposedSolutions.add(ProposedSolution("Have this tile close to your borders"))
            if (ImprovementBuildingProblem.OutsideBorders in unbuildableBecause)
                proposedSolutions.add(ProposedSolution(UnitActionProblems.insideEmpire))
            if (ImprovementBuildingProblem.MissingResources in unbuildableBecause) {
                fun proposeMissingResource(name: String, amount: Int) {
                    if (currentPlayerCiv.getResourceAmount(name) >= amount) return
                    proposedSolutions.add(ProposedSolution("Acquire more [$name]", ruleset.tileResources[name]?.makeLink()))
                }
                for (unique in improvement.getMatchingUniques(UniqueType.ConsumesResources))
                    proposeMissingResource(unique.params[1], unique.params[0].toInt())
                for ((resourceName, amount) in unit.getStockpiledResourceRequirements(improvement))
                    proposeMissingResource(resourceName, amount)
            }
        }
        return report
    }

    private fun getExplanationActor(improvement: TileImprovement, report: ProblemReport, shortcutKey: Char?): Actor? {
        fun getPickNowButton(action: ()->Unit) = "Pick now!".toTextButton(SmallButtonStyle()).apply {
            onActivation(action)
            if (shortcutKey != null) {
                keyShortcuts.add(shortcutKey)
                addTooltip(shortcutKey)
            }
        }

        if (report.isEmpty()) return when {
            tile.improvementInProgress == improvement.name -> "Current construction".toLabel()
            tileMarkedForCreatesOneImprovement -> null
            else -> getPickNowButton { accept(improvement) }
        }

        return Table().apply {
            defaults().center()
            for (solution in report.proposedSolutions)
                add(getSolutionActor(solution)).padBottom(5f).row()
            if (report.isQueueable())
                add(getPickNowButton { accept(report.removalImprovement, improvement) }).padTop(5f)
        }
    }

    /** Offers to do what is needed if that's possible from here, otherwise just tells it */
    private fun getSolutionActor(solution: ProposedSolution): Actor {
        val tech = solution.tech
        val removal = solution.removal
        if (tech != null && currentPlayerCiv.isPlannedToBeResearched(tech.name)) {
            val label = "Researching [${tech.name}]: [${currentPlayerCiv.turnsToTechWithPrerequisites(tech.name)}] turns".toLabel()
            label.onClick { openCivilopedia(tech.makeLink()) }
            return label
        }
        if (tech != null && GUI.isAllowedChangeState() && currentPlayerCiv.canResearch(tech.name)) {
            // Includes missing prerequisites
            val turns = currentPlayerCiv.turnsToTechWithPrerequisites(tech.name)
            return ("Research [${tech.name}]".tr() + " - $turns${Fonts.turn}").toTextButton(SmallButtonStyle()).apply {
                onActivation(UncivSound.Paper) { research(tech) }
            }
        }
        if (removal != null && GUI.isAllowedChangeState() && !tileMarkedForCreatesOneImprovement && tile.improvementInProgress != removal.name)
            return solution.text.toTextButton(SmallButtonStyle()).apply {
                onActivation { accept(removal) }
            }

        val label = solution.text.toLabel()
        if (!solution.link.isNullOrEmpty()) label.onClick { openCivilopedia(solution.link) }
        return label
    }

    private fun research(tech: Technology) {
        if (!currentPlayerCiv.tryResearch(tech.name)) return
        game.settings.addCompletedTutorialTask("Pick technology")
        GUI.setUpdateWorldOnNextRender()
        fillRegularImprovements()
    }
}
