@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.unciv.renderer3d.dev

import com.unciv.UncivGame
import com.unciv.renderer3d.dev.GameHarness.capture
import com.unciv.renderer3d.dev.GameHarness.closePopups
import com.unciv.renderer3d.dev.GameHarness.onGL
import com.unciv.renderer3d.dev.GameHarness.waitFor
import com.unciv.renderer3d.dev.GameHarness.world
import com.unciv.ui.popups.options.OptionsPopup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.diplomacyscreen.DiplomacyScreen
import com.unciv.ui.screens.espionage.EspionageScreen
import com.unciv.ui.screens.mainmenuscreen.MainMenuScreen
import com.unciv.ui.screens.newgamescreen.NewGameScreen
import com.unciv.ui.screens.overviewscreen.EmpireOverviewCategories
import com.unciv.ui.screens.overviewscreen.EmpireOverviewScreen
import com.unciv.ui.screens.pickerscreens.PolicyPickerScreen
import com.unciv.ui.screens.pickerscreens.TechPickerScreen
import com.unciv.ui.screens.savescreens.LoadGameScreen
import com.unciv.ui.screens.victoryscreen.VictoryScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.mainmenu.WorldScreenMenuPopup

/** Pictures of all the screens besides the map, to see whether they look like they belong together */
internal object ScreensCheck {
    fun play() {
        val civ = world.viewingCiv
        onGL {
            for (tech in listOf("Agriculture", "Pottery", "Animal Husbandry", "Mining")) if (!civ.tech.isResearched(tech)) civ.tech.addTechnology(tech, false)
            civ.units.getCivUnits().firstOrNull { it.name == "Settler" }?.let { if (civ.cities.isEmpty()) civ.addCity(it.getTile().position, it) }
            civ.policies.addCulture(200)
            for (other in civ.gameInfo.civilizations) if (other !== civ && !other.isBarbarian && !other.isSpectator && !civ.knows(other))
                civ.diplomacyFunctions.makeCivilizationsMeet(other)
            world.shouldUpdate = true
        }
        Thread.sleep(1500)
        closePopups()
        val view = onGL { world.selectedGameView.civView }
        show("tech") { TechPickerScreen(civ) }
        show("policies") { PolicyPickerScreen(civ, true) }
        for (category in EmpireOverviewCategories.entries) if (category.name in setOf("Cities", "Stats", "Units", "Resources", "Politics"))
            show("overview-${category.name}") { EmpireOverviewScreen(view, category) }
        show("diplomacy") { DiplomacyScreen(view) }
        val majorOther = view.getKnownCivs().first { !it.isCityState }
        show("diplomacy-civ") { DiplomacyScreen(view, majorOther) }
        show("diplomacy-trade") { DiplomacyScreen(view, majorOther, showTrade = true) }
        show("espionage") { EspionageScreen(civ, world) }
        show("victory") { VictoryScreen(world) }
        onGL { world.openCivilopedia() }
        Thread.sleep(1200)
        capture("civilopedia")
        onGL { UncivGame.Current.popScreen() }
        waitFor("world screen") { UncivGame.Current.screen is WorldScreen }
        onGL { WorldScreenMenuPopup(world).open(force = true) }
        Thread.sleep(500)
        capture("menu")
        closePopups()
        onGL { OptionsPopup(world).open(force = true) }
        Thread.sleep(500)
        capture("options")
        closePopups()
        show("new-game") { NewGameScreen() }
        show("load-game") { LoadGameScreen() }
        show("main-menu", 4000) { MainMenuScreen() }
    }

    private fun show(name: String, wait: Long = 900, create: () -> BaseScreen) {
        onGL { UncivGame.Current.pushScreen { create() } }
        Thread.sleep(wait)
        capture(name)
        onGL { UncivGame.Current.popScreen() }
        waitFor("world screen") { UncivGame.Current.screen is WorldScreen }
    }
}
