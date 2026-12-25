@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.unciv.renderer3d.dev

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.unciv.UncivGame
import com.unciv.renderer3d.dev.GameHarness.capture
import com.unciv.renderer3d.dev.GameHarness.check
import com.unciv.renderer3d.dev.GameHarness.closePopups
import com.unciv.renderer3d.dev.GameHarness.nextTurn
import com.unciv.renderer3d.dev.GameHarness.onGL
import com.unciv.renderer3d.dev.GameHarness.world
import com.unciv.ui.screens.diplomacyscreen.DiplomacyScreen
import com.unciv.ui.screens.pickerscreens.ImprovementPickerScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.hud3d.ContextualDrawer
import com.unciv.ui.screens.worldscreen.status.NextTurnMenu
import com.unciv.ui.screens.worldscreen.unit.actions.UiOnlyUnitActions

/** Everything that wants attention during an ordinary turn: news, decisions, pickers beside the map, a deal. Part of [GameHarness]. */
internal object TurnCheck {
    private val stage get() = UncivGame.Current.screen!!.stage

    fun play() {
        val civ = world.viewingCiv
        onGL {
            val settler = civ.units.getCivUnits().first { it.name == "Settler" }
            val tile = settler.getTile()
            settler.destroy()
            civ.addCity(tile.position)
            for (tech in listOf("Agriculture", "Pottery", "Animal Husbandry", "Mining", "Archery", "Bronze Working"))
                if (!civ.tech.isResearched(tech)) civ.tech.addTechnology(tech, false)
            for (other in civ.gameInfo.civilizations) if (other !== civ && !other.isBarbarian && !other.isSpectator && !civ.knows(other))
                civ.diplomacyFunctions.makeCivilizationsMeet(other)
            civ.addGold(500)
            civ.tech.techsToResearch.clear()
            civ.tech.techsToResearch.add("Writing")
            civ.tech.addScience(1000)
            for (city in civ.gameInfo.civilizations.flatMap { it.cities }) city.population.setPopulation(6)
            civ.units.placeUnitNearTile(tile.position, "Worker")
            civ.units.placeUnitNearTile(tile.position, "Archer")!!.promotions.XP = 40
            world.shouldUpdate = true
        }
        Thread.sleep(1200)
        nextTurn(closePopups = false)
        Thread.sleep(1200)
        capture("news")
        closePopups()
        onGL { world.shouldUpdate = true }
        Thread.sleep(700)
        capture("turn-start")

        onGL { NextTurnMenu(world.stage, world.nextTurnButton, world) }
        Thread.sleep(700)
        capture("decisions")
        // It crashed the game, and only when there was something to decide
        check("a right click on the next turn lists what is left to decide",
            onGL { find(stage.root) { it is Label && it.text.toString() == "Pending decisions" }.any() })
        closePopups()

        val view = onGL { world.selectedGameView }
        for ((unitName, action) in listOf("Worker" to "Construct improvement", "Archer" to "Promote")) {
            onGL {
                val unit = world.viewingCiv.units.getCivUnits().first { it.name == unitName }
                if (unitName == "Worker") // Where it has something to do
                    unit.getTile().getTilesInDistance(3).firstOrNull { it.getOwner() == world.viewingCiv && it.isLand && !it.isCityCenter() && !it.isImpassible() && it.civilianUnit == null }
                        ?.let { unit.removeFromTile(); unit.putInTile(it) }
                world.mapHolder.setCenterPosition(unit.getTile().position, immediately = true, selectUnit = false)
                world.bottomUnitTable.selectUnit(view.getMapUnitView(unit))
                world.shouldUpdate = true
            }
            Thread.sleep(1000)
            // The buttons only have an icon
            onGL { UiOnlyUnitActions.getUnitActions(world.bottomUnitTable.selectedUnit!!).firstOrNull { it.title.startsWith(action) }?.action?.invoke() }
            val isBesideMap = onGL { ContextualDrawer.isSupported(world) }
            check("$unitName can: $action, with the map in view: $isBesideMap",
                onGL { if (isBesideMap) world.activeContextualDrawer != null else UncivGame.Current.screen !is WorldScreen })
            Thread.sleep(700)
            capture(action.lowercase().replace(' ', '-'))
            if (unitName == "Worker") pressKeyOfAnImprovement()
            onGL { if (UncivGame.Current.screen !is WorldScreen) UncivGame.Current.popScreen() }
            onGL { world.closeContextualDrawer(); world.bottomUnitTable.selectUnit(); world.shouldUpdate = true }
        }

        onGL {
            val units = world.viewingCiv.units.getCivUnits().filter { it.isMilitary() }.toList()
            for ((index, unit) in units.withIndex()) world.bottomUnitTable.selectUnit(view.getMapUnitView(unit), append = index > 0)
            world.shouldUpdate = true
        }
        Thread.sleep(700)
        capture("group")
        onGL { world.bottomUnitTable.selectUnit(); world.shouldUpdate = true }

        val civView = view.civView
        val other = onGL { civView.getKnownCivs().first { !it.isCityState } }
        onGL {
            val screen = DiplomacyScreen(civView, other, showTrade = true)
            UncivGame.Current.pushScreen { screen }
        }
        Thread.sleep(900)
        capture("trade-empty")
        check("the AI can be asked for a fair deal", onGL { find(stage.root) { it is Button && textOf(it) == "Suggest fair deal" }.any() })
        onGL { UncivGame.Current.popScreen() }
    }

    /** Letters mean improvements while these can be picked. Otherwise "M" sends the worker off by itself instead of building a mine. */
    private fun pressKeyOfAnImprovement() {
        val worker = onGL { world.bottomUnitTable.selectedUnit!! }
        val tile = onGL { worker.getTile() }
        val (improvement, key) = onGL {
            tile.getRuleset().tileImprovements.values
                .filter { worker.canBuildImprovement(it) && it.turnsToBuild != -1 && it.name != tile.improvement && tile.getImprovementBuildingProblems(it, worker).isEmpty() }
                .firstNotNullOfOrNull { improvement -> ImprovementPickerScreen.getShortcutKey(improvement, tile, worker)?.let { improvement.name to it } }
        } ?: return check("the worker has something to build with a key", false)
        val code = Input.Keys.valueOf(key.uppercase())
        onGL { Gdx.input.inputProcessor.keyDown(code); Gdx.input.inputProcessor.keyTyped(key.lowercaseChar()); Gdx.input.inputProcessor.keyUp(code) }
        Thread.sleep(400)
        check("$key builds: $improvement", onGL { tile.improvementInProgress == improvement && world.activeContextualDrawer == null })
    }

    private fun find(root: Actor, matches: (Actor) -> Boolean): Sequence<Actor> = sequence {
        if (!root.isVisible) return@sequence
        if (matches(root)) yield(root)
        if (root is Group) for (child in root.children.toList()) yieldAll(find(child, matches))
    }

    private fun textOf(actor: Actor) = find(actor) { it is Label }.joinToString(" ") { (it as Label).text.toString() }
}
