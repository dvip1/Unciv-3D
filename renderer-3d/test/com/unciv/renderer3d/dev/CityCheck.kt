@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.unciv.renderer3d.dev

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.unciv.UncivGame
import com.unciv.logic.city.City
import com.unciv.renderer3d.dev.GameHarness.capture
import com.unciv.renderer3d.dev.GameHarness.check
import com.unciv.renderer3d.dev.GameHarness.click
import com.unciv.renderer3d.dev.GameHarness.closePopups
import com.unciv.renderer3d.dev.GameHarness.onGL
import com.unciv.renderer3d.dev.GameHarness.settle
import com.unciv.renderer3d.dev.GameHarness.waitFor
import com.unciv.renderer3d.dev.GameHarness.world
import com.unciv.ui.components.tilegroups.CityTileGroup
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.cityscreen.CityMapHolder
import com.unciv.ui.screens.cityscreen.CityScreen
import com.unciv.ui.screens.worldscreen.WorldScreen

/** Uses the city screen like a player with a mouse would */
internal object CityCheck {
    private val screen get() = UncivGame.Current.screen as CityScreen
    private lateinit var city: City
    private val queue get() = city.cityConstructions.constructionQueue

    fun play() {
        val civ = world.viewingCiv
        onGL {
            val settler = civ.units.getCivUnits().first { it.name == "Settler" }
            city = civ.addCity(settler.getTile().position, settler)
            settler.destroy()
            val techs = listOf("Agriculture", "Pottery", "Animal Husbandry", "Archery", "Mining", "The Wheel", "Masonry", "Bronze Working", "Writing", "Calendar",
                "Mathematics", "Currency", "Philosophy", "Horseback Riding", "Iron Working", "Drama and Poetry", "Theology", "Civil Service", "Education")
            for (tech in techs) if (!civ.tech.isResearched(tech)) civ.tech.addTechnology(tech, false)
            city.population.addPopulation(5)
            civ.addGold(230)
            for (tile in city.getCenterTile().getTilesInDistance(9)) tile.setExplored(civ, true)
            for (tile in city.getCenterTile().getTilesAtDistance(2).take(5)) city.expansion.takeOwnership(tile)
            val second = city.getCenterTile().getTilesAtDistance(5).first { it.isLand && !it.isImpassible() && it.getOwner() == null }
            civ.addCity(second.position)
            city.cityConstructions.removeAll()
            world.mapHolder.setCenterPosition(city.location.toHexCoord(), immediately = true, selectUnit = false)
            world.shouldUpdate = true
        }
        settle("city founded")
        closePopups()
        val start = System.nanoTime()
        onGL { UncivGame.Current.pushScreen { CityScreen(world.selectedGameView.getCityView(city)) } }
        println("HARNESS opening the city took ${(System.nanoTime() - start) / 1_000_000} ms")
        capture("arriving")
        settle("city screen")
        capture("city")
        if (find("Production") == null) return checkClassic()

        hover("Library")
        capture("hover-library")
        click("Library")
        check("a click queues: $queue", queue.firstOrNull() == "Library")
        click("Monument")
        hover("Walls")
        capture("hover-walls")
        hover("National College")
        capture("hover-blocked")
        // Needs a library and a university, or just an amphitheater and the monument
        click("Amphitheater")
        click("Warrior")
        check("queued: $queue", queue == listOf("Library", "Monument", "Amphitheater", "Warrior"))
        capture("queue")
        drag("Warrior", "Library", 14f)
        check("dragged to the top: $queue", queue == listOf("Warrior", "Library", "Monument", "Amphitheater"))
        capture("dragged")
        drag("Amphitheater", "Library", 10f)
        check("the amphitheater stays behind the monument: $queue", queue.indexOf("Amphitheater") > queue.indexOf("Monument"))
        capture("drag-refused")
        Thread.sleep(2300)
        click("Library")
        capture("queue-entry-selected")
        checkTiles()

        val before = city.id
        onGL { screen.page(1) }
        Thread.sleep(200)
        capture("paging")
        settle("next city")
        capture("next-city")
        check("next city", onGL { screen.cityView.id } != before)
        onGL { screen.exit() }
        waitFor("world screen") { UncivGame.Current.screen is WorldScreen }
        settle("back")
        closePopups()
        capture("back")
    }

    private fun checkTiles() {
        fun groups() = onGL { mapHolder().tileGroupsForHarness().filter { it.layerMisc.workedIcon != null } }
        fun onScreen(group: CityTileGroup) = onGL {
            val icon = group.layerMisc.workedIcon!!
            screen.stage.stageToScreenCoordinates(mapHolder().projection3D!!.toStageCoordinates(group, Vector2(icon.x - group.x + icon.width / 2, icon.y - group.y + icon.height / 2)))
        }
        val worked = groups().first { it.tileView.isWorked() && !it.tileView.isCityCenter() && it.tileView.position() in city.workedTiles.map { tile -> tile.toHexCoord() } && isFree(onScreen(it)) }
        val position = worked.tileView.position()
        onScreen(worked).let { click(it.x, it.y) }
        check("a click on a citizen takes them off", position !in city.workedTiles.map { it.toHexCoord() })
        capture("citizen-removed")
        groups().first { it.tileView.position() == position }.let { onScreen(it) }.let { click(it.x, it.y) }
        check("and another one puts them back", position in city.workedTiles.map { it.toHexCoord() })
        val forSale = groups().first { screen.cityView.canBuyTile(it.tileView) && isFree(onScreen(it)) }
        onScreen(forSale).let { click(it.x, it.y) }
        Thread.sleep(300)
        capture("buy-tile")
        val popup = onGL { screen.stage.actors.filterIsInstance<Popup>().lastOrNull() }
        check("asks whether to buy the tile", popup != null)
        onGL { popup?.close() }
        Thread.sleep(300)
    }

    /** Not covered by a panel */
    private fun isFree(point: Vector2) = point.x > Gdx.graphics.width * 0.32f && point.x < Gdx.graphics.width * 0.68f && point.y > 100 && point.y < Gdx.graphics.height * 0.8f

    private fun checkClassic() {
        capture("classic")
        onGL { screen.exit() }
        waitFor("world screen") { UncivGame.Current.screen is WorldScreen }
    }

    private fun mapHolder() = screen.stage.actors.filterIsInstance<CityMapHolder>().first()
    @Suppress("UNCHECKED_CAST")
    private fun CityMapHolder.tileGroupsForHarness() =
        CityScreen::class.java.getDeclaredField("tileGroups").apply { isAccessible = true }.get(screen) as List<CityTileGroup>

    //region Finding things by what's written on them

    private fun find(text: String, stage: Stage = screen.stage): Actor? {
        fun search(actor: Actor): Actor? {
            if (!actor.isVisible) return null
            if (actor is Label && actor.text.toString().dropWhile { !it.isLetterOrDigit() } == text) return actor
            if (actor is Group) for (child in actor.children) search(child)?.let { return it }
            return null
        }
        return onGL { stage.actors.toList().firstNotNullOfOrNull { search(it) } }
    }

    private fun locate(text: String): Vector2 {
        val actor = find(text) ?: error("$text not found")
        return onGL { screen.stage.stageToScreenCoordinates(actor.localToStageCoordinates(Vector2(20f, actor.height / 2))) }
    }

    private fun hover(text: String) {
        val at = locate(text)
        onGL { Gdx.input.inputProcessor.mouseMoved(at.x.toInt(), at.y.toInt()) }
        Thread.sleep(500)
    }

    private fun click(text: String) {
        locate(text).let { click(it.x, it.y) }
        Thread.sleep(500)
    }

    private fun drag(from: String, to: String, beyond: Float) {
        val start = locate(from)
        val end = locate(to)
        onGL { Gdx.input.inputProcessor.touchDown(start.x.toInt(), start.y.toInt(), 0, 0) }
        for (step in 1..10) {
            onGL { Gdx.input.inputProcessor.touchDragged(start.x.toInt(), (start.y + (end.y - beyond - start.y) * step / 10).toInt(), 0) }
            if (step == 7) capture("dragging-$from")
        }
        onGL { Gdx.input.inputProcessor.touchUp(start.x.toInt(), (end.y - beyond).toInt(), 0, 0) }
        Thread.sleep(500)
    }

    //endregion
}
