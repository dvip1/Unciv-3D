@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.unciv.renderer3d.dev

import com.unciv.UncivGame
import com.unciv.logic.GameStarter
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.civilization.managers.TurnManager
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.map.MapShape
import com.unciv.logic.map.MapSize
import com.unciv.models.metadata.GameParameters
import com.unciv.models.metadata.GameSetupInfo
import com.unciv.models.metadata.Player
import com.unciv.renderer3d.dev.GameHarness.capture
import com.unciv.renderer3d.dev.GameHarness.check
import com.unciv.renderer3d.dev.GameHarness.closePopups
import com.unciv.renderer3d.dev.GameHarness.load
import com.unciv.renderer3d.dev.GameHarness.onGL
import com.unciv.renderer3d.dev.GameHarness.waitFor
import com.unciv.renderer3d.dev.GameHarness.world
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.cityscreen.CityScreen
import com.unciv.ui.screens.diplomacyscreen.DiplomacyScreen
import com.unciv.ui.screens.overviewscreen.EmpireOverviewCategories
import com.unciv.ui.screens.overviewscreen.EmpireOverviewScreen
import com.unciv.ui.screens.pickerscreens.PolicyPickerScreen
import com.unciv.ui.screens.pickerscreens.TechPickerScreen
import com.unciv.ui.screens.victoryscreen.VictoryScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import java.io.File

/**
 * A quick game from the first settler to the last era. The computer makes the decisions, but every turn is shown like to a player,
 * with all the popups that come up. To find what breaks only later in a game. Goes on from a file with `--save=`, or begins later with `--era=Modern`. Part of [GameHarness].
 */
internal object WholeGame {
    private val nations = listOf("Rome", "Greece", "Egypt", "China")
    private val popupsSeen = HashSet<String>()

    fun play(options: Map<String, String>) {
        val save = options["save"]
        load(if (save != null) UncivFiles.gameInfoFromString(File(save).readText()) else GameStarter.startNewGame(GameSetupInfo(GameParameters().apply {
            players = ArrayList(nations.mapIndexed { i, nation -> Player(nation, if (i == 0) PlayerType.Human else PlayerType.AI) })
            numberOfCityStates = 4
            speed = "Quick"
            difficulty = "Settler" // The computer doesn't play like a human, and shouldn't be conquered before the last era
            victoryTypes = arrayListOf("Cultural", "Diplomatic", "Domination", "Scientific", "Time")
            options["era"]?.let { startingEra = "$it era" }
            espionageEnabled = true
        }).apply {
            mapParameters.mapSize = MapSize(options["radius"]?.toInt() ?: 16)
            mapParameters.shape = MapShape.hexagonal
            mapParameters.seed = options["seed"]?.toLong() ?: 7
        }))
        closePopups()

        val turns = options.getValue("whole-game").toIntOrNull() ?: 300
        var era = ""
        val times = ArrayList<Long>()
        while (world.gameInfo.turns < turns) {
            val start = System.nanoTime()
            computerPlaysTurn()
            times.add((System.nanoTime() - start) / 1_000_000)
            if (hasEnded()) {
                println("HARNESS the game ended in turn ${world.gameInfo.turns}, defeated: ${world.viewingCiv.isDefeated()}, won by ${world.gameInfo.victoryData?.winningCiv}")
                capture("end")
                break
            }
            showPopups()
            val turn = world.gameInfo.turns
            val newEra = onGL { world.viewingCiv.getEra().name }
            if (newEra != era || turn % 50 == 0) {
                era = newEra
                val last = times.takeLast(20).sorted()
                println("HARNESS turn $turn, $era: ${world.viewingCiv.cities.size} cities, ${world.gameInfo.civilizations.sumOf { it.units.getCivUnitsSize() }} units, " +
                    "until the next turn could be played ${last[last.size / 2]} ms, at worst ${last.last()} ms")
                showEverything("$turn-${era.substringBefore(' ').lowercase()}")
            }
        }
        check("played until turn ${world.gameInfo.turns}, in the $era", world.gameInfo.turns > 0)
        println("HARNESS popups that came up: ${popupsSeen.sorted()}")
    }

    private fun hasEnded() = UncivGame.Current.screen is VictoryScreen

    private fun computerPlaysTurn() {
        val before = world
        val turn = before.gameInfo.turns
        onGL {
            before.autoPlay.autoPlayTurnInProgress = true // Not the number of turns, or the next screen goes on right away
            TurnManager(before.viewingCiv).automateTurn()
            before.nextTurn()
        }
        try {
            waitFor("turn after $turn", timeoutSeconds = 20) {
                UncivGame.Current.worldScreen.let { it != null && it !== before && it.gameInfo.turns > turn && it.isPlayersTurn && !it.waitingForAutosave }
                    && (UncivGame.Current.screen === UncivGame.Current.worldScreen || hasEnded())
            }
        } catch (ex: IllegalStateException) {
            val screen = UncivGame.Current.screen!!
            println("HARNESS stuck in ${screen.javaClass.simpleName}, same as before: ${world === before}, turn ${world.gameInfo.turns}, player's turn: ${world.isPlayersTurn}, " +
                "saving: ${world.waitingForAutosave}, popups: ${onGL { screen.stage.actors.toList().filterIsInstance<Popup>().map { it.javaClass.simpleName } }}")
            capture("stuck")
            throw ex
        }
        onGL { world.autoPlay.stopAutoPlay(); world.shouldUpdate = true }
    }

    /** One after the other, with a picture of every kind */
    private fun showPopups() {
        closeOpenedScreens()
        for (i in 1..15) {
            val name = onGL {
                UncivGame.Current.render()
                if (UncivGame.Current.screen !is WorldScreen) return@onGL null
                val popup = world.stage.actors.toList().filterIsInstance<Popup>().lastOrNull() ?: return@onGL null
                // Popups for messages are all the same class
                val alert = if (popup.javaClass.simpleName == "AlertPopup") world.viewingCiv.popupAlerts.firstOrNull()?.type?.name else null
                alert ?: popup.javaClass.simpleName
            } ?: return
            if (popupsSeen.add(name)) capture("popup-$name")
            onGL {
                for (popup in world.stage.actors.toList().filterIsInstance<Popup>()) popup.close()
                world.shouldUpdate = true
            }
        }
        closePopups()
        closeOpenedScreens()
    }

    private fun showEverything(name: String) {
        val civ = world.viewingCiv
        val view = onGL { world.selectedGameView.civView }
        val capital = civ.getCapital()
        if (capital != null) {
            onGL { world.mapHolder.setCenterPosition(capital.location, immediately = true, selectUnit = false) }
            Thread.sleep(600)
        }
        capture("$name-map")
        val city = onGL { view.cities().firstOrNull() }
        if (city != null) show("$name-city") { CityScreen(city) }
        show("$name-tech") { TechPickerScreen(civ) }
        show(null) { PolicyPickerScreen(civ, true) }
        for (category in EmpireOverviewCategories.entries)
            show(if (category == EmpireOverviewCategories.Cities) "$name-cities" else null) { EmpireOverviewScreen(view, category) }
        show(null) { DiplomacyScreen(view) }
        show(null) { VictoryScreen(world) }
    }

    /** @param picture `null` for just opening it */
    private fun show(picture: String?, create: () -> BaseScreen) {
        onGL { UncivGame.Current.pushScreen { create() } }
        Thread.sleep(if (picture == null) 100 else 500)
        if (picture == null) onGL { UncivGame.Current.render() } else capture(picture)
        onGL { UncivGame.Current.popScreen() }
        closeOpenedScreens()
        closePopups()
    }

    /** Some decisions open a whole screen by themselves, like that for a free great person */
    private fun closeOpenedScreens() {
        for (i in 1..5) {
            Thread.sleep(100)
            val name = onGL { UncivGame.Current.render(); UncivGame.Current.screen!!.javaClass.simpleName }
            if (name == "WorldScreen") return
            if (popupsSeen.add(name)) capture("opened-$name")
            onGL {
                world.viewingCiv.greatPeople.freeGreatPeople = 0 // Nobody picks one, and that would come before everything else in each turn
                if (UncivGame.Current.screen !is WorldScreen) UncivGame.Current.popScreen()
            }
        }
        val name = onGL { UncivGame.Current.screen!!.javaClass.simpleName }
        check("$name can be closed", name == "WorldScreen")
    }
}
