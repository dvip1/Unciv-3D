// The world screen keeps most of what a player can do internal
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.unciv.renderer3d.dev

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.unciv.UncivGame
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.map.tile.Tile
import com.unciv.renderer3d.dev.GameHarness.capture
import com.unciv.renderer3d.dev.GameHarness.check
import com.unciv.renderer3d.dev.GameHarness.closePopups
import com.unciv.renderer3d.dev.GameHarness.onGL
import com.unciv.renderer3d.dev.GameHarness.settle
import com.unciv.renderer3d.dev.GameHarness.world
import com.unciv.ui.components.input.ActorAttachments
import com.unciv.ui.screens.pickerscreens.ImprovementPickerScreen
import com.unciv.ui.screens.pickerscreens.PolicyPickerScreen

/** Whether disabled buttons tell why, and whether what's missing can be started right there. Part of [GameHarness]. */
internal object ReasonsCheck {
    private val stage get() = UncivGame.Current.screen!!.stage

    fun run() {
        val civ = world.viewingCiv
        val settler = onGL { civ.units.getCivUnits().first { it.name == "Settler" } }
        val cityTile = settler.getTile()
        onGL { civ.addCity(cityTile.position, settler); settler.destroy() }

        val tile = onGL {
            val tiles = cityTile.getTilesInDistance(3).filter { it.isLand && !it.isImpassible() && it.getOwner() == civ && !it.isCityCenter() && it.resource == null }.toList()
            tiles.firstOrNull { it.terrainFeatures.contains("Forest") } ?: tiles.first().apply { setTerrainFeatures(listOf("Forest")) }
        }
        val worker = onGL { civ.units.addUnit("Worker")!!.also { place(it, tile) } }
        checkPicker(worker, tile)
        checkUnitActions(worker, tile, cityTile)

        onGL { UncivGame.Current.pushScreen { PolicyPickerScreen(civ, true) } }
        Thread.sleep(700)
        val policy = onGL { find { it.javaClass.simpleName == "PolicyButton" }.first() }
        click(policy)
        checkReason("policy", onGL { find { it is Button && textOf(it).startsWith("Adopt policy") }.single() })
        onGL { UncivGame.Current.popScreen() }
    }

    private fun checkPicker(worker: MapUnit, tile: Tile) {
        onGL {
            val view = world.selectedGameView
            UncivGame.Current.pushScreen { ImprovementPickerScreen(view.getTile(tile), view.getMapUnitView(worker)) {} }
        }
        Thread.sleep(700)
        capture("improvements")
        val pick = onGL { find { it is Button && textOf(it) == "Pick improvement" }.single() }
        checkReason("nothing-selected", pick)

        val tech = worker.civ.tech
        val button = onGL { find { it is Button && textOf(it).startsWith("Research ") && "Construction" in textOf(it) }.first() }
        val techName = "Construction" // Texts have icons before names
        val missing = onGL { tech.getRequiredTechsToDestination(world.gameInfo.ruleset.technologies[techName]!!).map { it.name } }
        println("HARNESS pressing ${textOf(button)}, needs $missing")
        click(button)
        check("researching $techName with what it needs: ${tech.techsToResearch}", tech.techsToResearch == missing && missing.isNotEmpty())
        check("progress of $techName is shown", onGL { find { it is Label && it.text.startsWith("Researching ") && techName in it.text }.any() })
        capture("researching")

        val disabledRow = onGL { find { it is Button && textOf(it).startsWith("Farm") }.first() }
        click(disabledRow)
        checkReason("not-possible", onGL { find { it is Button && textOf(it) == "Pick improvement" }.single() })
        onGL { UncivGame.Current.popScreen() }

        onGL {
            tech.addTechnology("Mining")
            worker.civ.popupAlerts.clear()
            val view = world.selectedGameView
            UncivGame.Current.pushScreen { ImprovementPickerScreen(view.getTile(tile), view.getMapUnitView(worker)) {} }
        }
        Thread.sleep(700)
        capture("removal-possible")
        click(onGL { find { it is Button && textOf(it).startsWith("Remove") && textOf(it).endsWith("first") }.first() })
        check("removal was started: ${tile.improvementInProgress}", tile.improvementInProgress == "Remove Forest")
        check("picker is closed", UncivGame.Current.screen == world)
        Thread.sleep(500)
    }

    private fun checkUnitActions(worker: MapUnit, tile: Tile, cityTile: Tile) {
        val civ = worker.civ
        onGL { worker.currentMovement = 0f; select(worker) }
        settle("worker")
        closePopups()
        checkReason("no-movement", onGL { disabledAction("Construct improvement") })

        val settler = onGL { civ.units.addUnit("Settler")!!.also {
            worker.destroy()
            place(it, tile)
            select(it)
        } }
        settle("settler")
        closePopups()
        val button = onGL { disabledAction("Found city") }
        checkReason("too-close", button)
        check("the city is named", reasonOf(button)?.contains(cityTile.getCity()!!.name) == true)
        onGL { settler.destroy(); world.shouldUpdate = true }
        Thread.sleep(500)
    }

    private fun place(unit: MapUnit, tile: Tile) {
        tile.civilianUnit?.takeIf { it != unit }?.destroy()
        unit.removeFromTile()
        unit.putInTile(tile)
        unit.currentMovement = unit.getMaxMovement().toFloat()
    }

    private fun select(unit: MapUnit) {
        world.bottomUnitTable.selectUnit(world.selectedGameView.getMapUnitView(unit))
        world.mapHolder.setCenterPosition(unit.getTile().position, immediately = true, selectUnit = false)
        world.shouldUpdate = true
    }

    private fun reasonOf(actor: Actor) = ActorAttachments.getOrNull(actor)?.blockedReason
    /** Only icons in 3D, so there the reason includes the name */
    private fun disabledAction(name: String) = find { reasonOf(it)?.startsWith(name) == true || reasonOf(it) != null && textOf(it).startsWith(name) }.first()

    private fun find(root: Actor = stage.root, matches: (Actor) -> Boolean): Sequence<Actor> = sequence {
        if (!root.isVisible) return@sequence
        if (matches(root)) yield(root)
        if (root is Group) for (child in root.children.toList()) yieldAll(find(child, matches))
    }

    private fun textOf(actor: Actor) = find(actor) { it is Label }.joinToString(" ") { (it as Label).text.toString() }

    private fun screenPosition(actor: Actor) =
        stage.stageToScreenCoordinates(actor.localToStageCoordinates(Vector2(actor.width / 2, actor.height / 2)))

    private fun click(actor: Actor) {
        val position = onGL { screenPosition(actor) }
        onGL { Gdx.input.inputProcessor.touchDown(position.x.toInt(), position.y.toInt(), 0, 0) }
        Thread.sleep(40)
        onGL { Gdx.input.inputProcessor.touchUp(position.x.toInt(), position.y.toInt(), 0, 0) }
        Thread.sleep(400)
    }

    /** Rests the pointer on a disabled button */
    private fun checkReason(name: String, button: Actor) {
        val reason = reasonOf(button)
        println("HARNESS $name: ${reason?.replace("\n", " / ")}")
        check("$name has a reason", reason != null)
        val position = onGL { screenPosition(button) }
        onGL { Gdx.input.inputProcessor.mouseMoved(1, 1) }
        Thread.sleep(200)
        onGL { Gdx.input.inputProcessor.mouseMoved(position.x.toInt(), position.y.toInt()) }
        Thread.sleep(500)
        val isShown = onGL { button.listeners.any { it.javaClass.simpleName == "ReasonTooltip" && (it as com.unciv.ui.components.UncivTooltip<*>).state.name == "Shown" } }
        check("$name tells it", isShown)
        capture(name)
    }
}
