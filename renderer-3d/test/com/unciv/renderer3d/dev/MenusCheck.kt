@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.unciv.renderer3d.dev

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.unciv.UncivGame
import com.unciv.renderer3d.dev.GameHarness.capture
import com.unciv.renderer3d.dev.GameHarness.check
import com.unciv.renderer3d.dev.GameHarness.closePopups
import com.unciv.renderer3d.dev.GameHarness.onGL
import com.unciv.renderer3d.dev.GameHarness.waitFor
import com.unciv.renderer3d.dev.GameHarness.world
import com.unciv.models.translations.tr
import com.unciv.ui.components.widgets.ExpanderTab
import com.unciv.ui.crashhandling.CrashScreen
import com.unciv.ui.popups.closeAllPopups
import com.unciv.ui.popups.hasOpenPopups
import com.unciv.ui.popups.options.OptionRow
import com.unciv.ui.popups.options.OptionsPopup
import com.unciv.ui.popups.options.OptionsPopupPages
import com.unciv.ui.popups.options.collectOptionRows
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.mainmenuscreen.MainMenuScreen
import com.unciv.ui.screens.newgamescreen.NewGameScreen
import com.unciv.ui.screens.pickerscreens.PickerScreen
import com.unciv.ui.screens.savescreens.LoadGameScreen
import com.unciv.ui.screens.savescreens.SaveGameScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.mainmenu.WorldScreenMenuPopup

/** Pictures of all menus, and whether the options do what they say */
internal object MenusCheck {
    /** All there were before they got sorted anew, on a desktop with the 3D map */
    private val expectedOptions = """
        UI Scale;Screen Mode;Map mouse auto-scroll;Map panning speed;Tileset;Unitset;UI Skin;Notifications on world screen;Show minimap;Show tutorials
        Show long-press indicators;Show zoom buttons in world screen;Never close popups by clicking outside;Use circles to indicate movable tiles
        Size of Unitset art in Civilopedia;Tile info pane position;Show unit movement arrows;Show suggested city locations for units that can found cities
        Show tile yields;Show worked tiles;Show resources and improvements;Show pixel improvements;Unit icon opacity;Continuous rendering
        Enable alternative rendering;Animate Unit movement button;Animate Unit actions menu;Show the world map in 3D;Quality of the 3D map
        Animate the 3D map;Fast combat animations on the 3D map;Show icons of improvements on the 3D map;Check for idle units
        'Next unit' button cycles idle units;Show Small Skip/Cycle Unit Button;Auto Unit Cycle;Cycle idle units by distance;Move units with a single click
        Move units by holding the mouse button;Order trade offers by amount;Ask for confirmation when pressing next turn;Notifications log max turns
        Auto-assign city production;Auto-build roads;Automated workers replace improvements;Stop automated workers from removing vegetation terrain
        Automated units move on turn start;Automated units can upgrade;Automatically choose promotions;Cities auto-bombard at end of turn
        Auto-assign specialists in new cities;Show AutoPlay button;AutoPlay until victory;Multi-turn AutoPlay amount
        Number of autosave files stored;Turns between autosaves;Font family;Font size multiplier;Long press delay;Double tap interval;Max zoom out
        Enable Easter Eggs;Enlarge selected notifications;Enable experimental A* pathing;User ID;Sound effects volume;City ambient sound volume
        Enable multiplayer status button in singleplayer games
    """.trim().split(';', '\n').map { it.trim() }

    private fun popup() = UncivGame.Current.screen!!.stage.actors.toList().filterIsInstance<OptionsPopup>().last()
    private fun findRow(name: String) = popup().collectOptionRows().first { it.text == name }
    private fun Group.descendants(): Sequence<Actor> = children.toList().asSequence().flatMap { child ->
        if (child is Group) sequenceOf(child) + child.descendants() else sequenceOf(child)
    }
    private inline fun <reified T> Group.find(): List<T> = descendants().filterIsInstance<T>().toList()
    private fun open(page: OptionsPopupPages) = onGL { OptionsPopup(world, page).open(force = true) }.also { Thread.sleep(350) }

    /** @param onlyScreens without the options */
    fun play(onlyScreens: Boolean) {
        onGL {
            val civ = world.viewingCiv
            civ.units.getCivUnits().firstOrNull { it.name == "Settler" }?.let { if (civ.cities.isEmpty()) civ.addCity(it.getTile().position, it) }
            world.shouldUpdate = true
        }
        Thread.sleep(800)
        closePopups()

        onGL { WorldScreenMenuPopup(world) }
        Thread.sleep(400)
        capture("menu")
        closePopups()
        if (!onlyScreens) for (page in OptionsPopupPages.entries) {
            if (page == OptionsPopupPages.ModCheck) continue
            onGL { OptionsPopup(world, page, withDebug = true).open(force = true) }
            Thread.sleep(400)
            capture("options-${page.name}")
            val hasMore = onGL {
                popup().find<ScrollPane>().filter { it.maxY > 5f }.onEach { it.scrollY = it.maxY; it.updateVisualScroll() }.isNotEmpty()
            }
            if (hasMore) { Thread.sleep(100); capture("options-${page.name}-end") }
            closePopups()
        }
        if (!onlyScreens) checkOptions()

        checkSaving()
        checkNewGame()
        checkMainMenu()
    }

    private val screen get() = UncivGame.Current.screen!!
    private fun findButton(text: String) = screen.stage.root.find<TextButton>().first { it.text.toString() == text.tr() }

    /** What a click does, without the need to know where things are */
    private fun Actor.click() = onGL {
        val center = localToStageCoordinates(Vector2(width / 2, height / 2))
        val position = stage.stageToScreenCoordinates(center)
        Gdx.input.inputProcessor.run {
            touchDown(position.x.toInt(), position.y.toInt(), 0, 0)
            touchUp(position.x.toInt(), position.y.toInt(), 0, 0)
        }
    }
    private fun clickIconButton(text: String) =
        onGL { screen.stage.root.find<Label>().first { it.text.toString() == text.tr() } }.click()
    private fun click(text: String) = onGL { findButton(text) }.click()
    private inline fun <reified T> waitForScreen() = waitFor(T::class.simpleName!!, 25) {
        check(screen !is CrashScreen) { "The game crashed" }
        screen is T
    }

    private fun loadButton() = (screen as PickerScreen).rightSideButton

    private fun checkSaving() {
        open("load-game-empty") { LoadGameScreen() }
        check("loading needs a selection", onGL { loadButton().run { isDisabled || !isVisible } })
        leave()

        open("save-game") { SaveGameScreen(world.gameInfo) }
        val nameField = onGL { screen.stage.root.find<TextField>().first { it.messageText != "Search saves" && it.messageText != "Search saves".tr() } }
        onGL { nameField.text = "My first game" }
        click("Save game")
        waitForScreen<WorldScreen>()
        onGL { for (i in 1..14) UncivGame.Current.files.saveGame(world.gameInfo, if (i == 7) "A game with quite a long name that somebody typed without thinking" else "Rome - $i turns") }

        open("load-game") { LoadGameScreen() }
        val names = onGL { screen.stage.root.find<TextButton>().map { it.text.toString() } }
        check("the saved game is there", "My first game" in names)
        click("Rome - 12 turns")
        Thread.sleep(900)
        capture("load-game-selected")
        check("a selected game can be loaded", onGL { !loadButton().isDisabled })
        val before = world.gameInfo
        onGL { loadButton() }.click()
        waitFor("loaded game", 25) { UncivGame.Current.worldScreen?.let { it.gameInfo !== before && screen === it } == true }
        check("the game got loaded", world.gameInfo !== before)
        Thread.sleep(500)
    }

    private fun checkNewGame() {
        open("new-game", 1200) { NewGameScreen() }
        val hasMore = onGL { screen.stage.root.find<ScrollPane>().filter { it.maxY > 5f }.onEach { it.scrollY = it.maxY; it.updateVisualScroll() }.isNotEmpty() }
        if (hasMore) { Thread.sleep(200); capture("new-game-end") }
        onGL { screen.stage.root.find<ExpanderTab>().forEach { if (!it.isOpen) it.isOpen = true } }
        Thread.sleep(700)
        capture("new-game-expanded")
        val players = onGL { (screen as NewGameScreen).gameSetupInfo.gameParameters.players.size }
        Gdx.input.inputProcessor.let { onGL { it.keyDown(Input.Keys.ESCAPE); it.keyUp(Input.Keys.ESCAPE) } }
        waitForScreen<WorldScreen>()
        open(null) { NewGameScreen() }
        check("leaving with Escape keeps the $players players", onGL { (screen as NewGameScreen).gameSetupInfo.gameParameters.players.size } == players)
        val before = world.gameInfo
        click("Start game!")
        Thread.sleep(500)
        // Too small for a world wrap, which corrects the size and shows inline validation (or popup in legacy mode)
        if (onGL { screen.stage.root.find<Label>().any { it.isVisible && it.text.toString().startsWith("World wrap requires") } }) {
            if (onGL { screen.hasOpenPopups() }) onGL { screen.closeAllPopups() }
            Thread.sleep(200)
            click("Start game!")
        }
        Thread.sleep(700)
        capture("new-game-starting")
        waitFor("new game", 40) { UncivGame.Current.worldScreen?.let { it.gameInfo !== before && screen === it } == true }
        check("a new game started", world.gameInfo.turns == 0 && world.gameInfo.gameId != before.gameId)
        Thread.sleep(500)
        closePopups()
    }

    private fun checkMainMenu() {
        onGL { UncivGame.Current.goToMainMenu() }
        waitForScreen<MainMenuScreen>()
        Thread.sleep(2500)
        capture("main-menu")
        for ((text, type) in listOf("Start new game" to NewGameScreen::class, "Load game" to LoadGameScreen::class)) {
            clickIconButton(text)
            waitFor(text, 25) { type.isInstance(screen) }
            leave()
        }
        waitForScreen<MainMenuScreen>()
        clickIconButton("Resume")
        waitForScreen<WorldScreen>()
        check("the main menu works", true)
    }

    private fun open(name: String?, wait: Long = 600, create: () -> BaseScreen) {
        onGL { UncivGame.Current.pushScreen { create() } }
        Thread.sleep(wait)
        check(screen !is CrashScreen) { "The game crashed" }
        if (name != null) capture(name)
    }

    private fun leave() {
        onGL { UncivGame.Current.popScreen() }
        Thread.sleep(300)
    }

    private fun checkOptions() {
        val settings = UncivGame.Current.settings
        val names: List<String> = onGL {
            OptionsPopup(world).createSearchableRows().values.flatten().map { it.text }
        }
        val missing = expectedOptions - names.toSet()
        check("all options are there, missing: $missing", missing.isEmpty())
        check("no option is there twice: ${names.groupBy { it }.filter { it.value.size > 1 && it.key in expectedOptions }.keys}",
            names.filter { it in expectedOptions }.let { it.size == it.toSet().size })

        // Changing, marking and resetting
        open(OptionsPopupPages.Interface)
        onGL { findRow("Show minimap").onNameClicked!!() }
        check("clicking a name changes the option", !settings.showMinimap && findRow("Show minimap").default!!.isChanged())
        onGL { settings.multiplayer.setCurrentServerPassword("secret") }
        onGL { popup().run { resetRows(popup().collectOptionRows().filter { it.default != null }) } }
        check("reset brings back the default", settings.showMinimap)
        check("reset leaves account and size alone", settings.multiplayer.getUserId().startsWith("0000") && settings.multiplayer.getCurrentServerPassword() == "secret")
        closePopups()

        open(OptionsPopupPages.Automation)
        onGL {
            val row = findRow("Automated units can upgrade")
            val position = row.stage.stageToScreenCoordinates(row.localToStageCoordinates(Vector2(40f, row.height / 2)))
            Gdx.input.inputProcessor.mouseMoved(position.x.toInt(), position.y.toInt())
        }
        Thread.sleep(150)
        capture("options-hover")
        check("AutoPlay amount can be used", onGL { findRow("Multi-turn AutoPlay amount").blockedReason == null })
        onGL { findRow("AutoPlay until victory").onNameClicked!!() }
        Thread.sleep(200)
        check("AutoPlay amount is blocked with a reason", onGL { findRow("Multi-turn AutoPlay amount").blockedReason != null })
        onGL { findRow("AutoPlay until victory").onNameClicked!!(); popup().showExplanation(findRow("Multi-turn AutoPlay amount")) }
        capture("options-explained")
        closePopups()

        // Searching
        open(OptionsPopupPages.Gameplay)
        if (onGL { popup().find<TextField>().any { it.messageText == "Search" } }) {
            search("unit")
            capture("options-search")
            check("search finds options of several pages", onGL { popup().collectOptionRows().map { it.text }.containsAll(listOf("Unit icon opacity", "Auto Unit Cycle", "Automated units can upgrade")) })
            onGL { findRow("Auto Unit Cycle").onNameClicked!!() }
            val value = settings.autoUnitCycle
            search("")
            check("a search ends on the page before, with current values", onGL { popup().activePage == OptionsPopupPages.Gameplay && isOn(findRow("Auto Unit Cycle")) == value })
        }
        closePopups()

        // A reload comes back to the same place
        open(OptionsPopupPages.Interface)
        val scrolled = onGL { popup().tabs.pageScrollY = 90f; popup().tabs.pageScrollY }
        onGL { popup().reloadWorldAndOptions() }
        Thread.sleep(500)
        waitFor("options after a reload") { UncivGame.Current.screen!!.stage.actors.any { it is OptionsPopup } }
        Thread.sleep(300)
        check("a reload keeps page and scroll position ($scrolled)", onGL { popup().activePage == OptionsPopupPages.Interface && popup().tabs.pageScrollY == scrolled })
        closePopups()
    }

    private fun isOn(row: OptionRow) = row.find<CheckBox>().first().isChecked

    private fun search(text: String) {
        onGL {
            val field = popup().find<TextField>().first { it.messageText == "Search" }
            field.programmaticChangeEvents = true
            field.text = text
            field.programmaticChangeEvents = false
        }
        Thread.sleep(200)
    }
}
