package com.unciv.ui.screens.cityscreen

import com.unciv.models.UncivSound
import com.unciv.models.ruleset.Building
import com.unciv.models.ruleset.IConstruction
import com.unciv.models.ruleset.PerpetualConstruction
import com.unciv.models.ruleset.RejectionReason
import com.unciv.models.ruleset.unit.BaseUnit
import com.unciv.models.stats.Stat
import com.unciv.models.translations.tr
import com.unciv.ui.audio.SoundPlayer
import com.unciv.ui.components.extensions.getTurnsToConstructionString

/** What the [CityScreen] needs of whichever widget shows the queue and what can be built */
internal interface CityConstructionsWidget {
    /** -1 = Nothing, >= 0 queue entry (0 = current construction) */
    var selectedQueueEntry: Int
    var isShown: Boolean
    fun getUpperWidth(): Float
    fun getLowerWidth(): Float
    fun addActorsToStage()
    fun update(selectedConstruction: IConstruction?)
}

internal class ConstructionButtonDTO(
    val construction: IConstruction,
    val buttonText: String,
    val resourcesRequired: HashMap<String, Int>? = null,
    val rejectionReason: RejectionReason? = null)

/** What can be built in a city, and starting to do so */
internal class CityConstructionChoices(private val cityScreen: CityScreen) {
    private val cityView get() = cityScreen.cityView

    /** Heavy enough for a thread of its own */
    fun gather(): ArrayList<ConstructionButtonDTO> {
        val constructionButtonDTOList = ArrayList<ConstructionButtonDTO>()

        val cityConstructions = cityView.constructions
        // Read once: this list is built on a background thread while the queue can still be edited, and every entry is checked against it
        val queue = cityConstructions.constructionQueue

        val constructionsSequence = cityView.getRuleset().units.values.asSequence() +
                cityView.getRuleset().buildings.values.asSequence()

        cityView.updateTileStats() // only once
        for (entry in constructionsSequence.filter { cityConstructions.shouldBeDisplayed(it, queue) }) {

            val useStoredProduction = entry is Building || entry.name !in queue

            // this is susceptible to comodification since ANY change in unique sources - for example a new building -
            //   can cause comodification change
            // This is however rare enough and short enough in duration that a second run will work
            val buttonText = try {
                cityConstructions.getTurnsToConstructionString(entry, useStoredProduction).trim()
            } catch (_: Exception){
                cityConstructions.getTurnsToConstructionString(entry, useStoredProduction).trim()
            }

            val resourcesRequired = cityView.getResourceRequirementsPerTurn(entry)
            val mostImportantRejection =
                    cityConstructions.getRejectionReasons(entry, queue)
                        .filter { it.isImportantRejection() }
                        .minByOrNull { it.getRejectionPrecedence() }

            constructionButtonDTOList.add(
                ConstructionButtonDTO(
                    entry,
                    buttonText,
                    if (resourcesRequired.isEmpty()) null else resourcesRequired,
                    mostImportantRejection
                )
            )
        }

        for (specialConstruction in PerpetualConstruction.perpetualConstructionsMap.values
                .filter { cityConstructions.shouldBeDisplayed(it) }
        ) {
            constructionButtonDTOList.add(
                ConstructionButtonDTO(
                    specialConstruction,
                    "Produce [${specialConstruction.name}]".tr() + " " + cityView.getProductionTooltip(specialConstruction).trim()
                )
            )
        }

        return constructionButtonDTOList
    }

    fun canAddToQueue(construction: IConstruction): Boolean {
        val cityConstructions = cityView.constructions
        val queue = cityConstructions.constructionQueue // Read once for all the checks
        return cityScreen.canChangeState
                && !cityView.isPuppet()
                && cityConstructions.canAddToQueue(construction, queue)
                && !(construction is PerpetualConstruction && construction.name in queue)
    }

    fun addToQueue(construction: IConstruction) {
        // Some evil person decided to double tap real fast - #4977
        if (!canAddToQueue(construction))
            return

        // UniqueType.CreatesOneImprovement support - don't add yet, postpone until target tile for the improvement is selected
        if (construction is Building && construction.hasCreateOneImprovementUnique()) {
            cityScreen.startPickTileForCreatesOneImprovement(construction, Stat.Gold, false)
            return
        }
        cityScreen.stopPickTileForCreatesOneImprovement()

        SoundPlayer.play(getSound(construction))

        cityView.tryAddToQueue(construction.name)
        if (!cityView.constructions.shouldBeDisplayed(construction)) // For buildings - unlike units which can be queued multiple times
            cityScreen.clearSelection()
        if (cityView.constructions.constructionQueue.first() == construction.name)
            cityView.tryReassignPopulation()
        cityScreen.game.settings.addCompletedTutorialTask("Pick construction")
    }

    fun getSound(construction: IConstruction): UncivSound {
        return when(construction) {
            is Building -> UncivSound.Construction
            is BaseUnit -> UncivSound.Promote
            PerpetualConstruction.Gold -> UncivSound.Coin
            PerpetualConstruction.Science -> UncivSound.Paper
            PerpetualConstruction.Culture -> UncivSound.Policy
            PerpetualConstruction.Faith -> UncivSound.Choir
            else -> UncivSound.Click
        }
    }
}
