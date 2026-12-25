// The page about the game is internal
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.unciv.renderer3d.dev

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.unciv.AppInfo
import com.unciv.UncivGame
import com.unciv.app.desktop.DataFolder
import com.unciv.logic.GameStarter
import com.unciv.logic.map.MapSize
import com.unciv.models.metadata.GameSetupInfo
import com.unciv.models.ruleset.RulesetCache
import com.unciv.renderer3d.dev.GameHarness.capture
import com.unciv.renderer3d.dev.GameHarness.check
import com.unciv.renderer3d.dev.GameHarness.closePopups
import com.unciv.renderer3d.dev.GameHarness.load
import com.unciv.renderer3d.dev.GameHarness.nextTurn
import com.unciv.renderer3d.dev.GameHarness.onGL
import com.unciv.renderer3d.dev.GameHarness.settle
import com.unciv.renderer3d.dev.GameHarness.waitFor
import com.unciv.ui.crashhandling.CrashScreen
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.options.AboutTab
import com.unciv.ui.popups.options.OptionsPopupPages
import com.unciv.ui.screens.GameStartScreen
import com.unciv.ui.screens.LanguagePickerScreen
import com.unciv.ui.screens.civilopediascreen.CivilopediaCategories
import com.unciv.ui.screens.civilopediascreen.CivilopediaScreen
import com.unciv.ui.screens.mainmenuscreen.MainMenuScreen
import com.unciv.ui.screens.savescreens.LoadGameScreen
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapRenderer3D
import java.io.File

/** The built game as somebody meets it who starts it for the first time, but has saves of Unciv in the home folder.
 *  Part of [GameHarness], see the Gradle task `newPlayerCheck`. */
internal object NewPlayerCheck {
    private const val TURNS = 20

    private lateinit var home: File
    private lateinit var data: File
    private lateinit var before: Map<String, String>

    private val screen get() = UncivGame.Current.screen!!

    /** Names, contents and dates of all files in [folder] */
    private fun snapshot(folder: File) = folder.walkTopDown()
        .onEnter { it != data && it.name != ".java" } // Java's own cache of fonts
        .filter { it.isFile }
        .associate { it.relativeTo(folder).path to "${it.lastModified()} ${it.readBytes().contentHashCode()}" }

    /** Before the game starts, so nothing here may use it */
    fun prepare(home: File) {
        this.home = home
        data = DataFolder.find(System.getProperty("os.name"), home.path, System::getenv)
        // Otherwise this would be the folder of somebody who really plays
        require(data.canonicalPath.startsWith(home.canonicalPath + File.separator)) { "$data is not in $home" }
        require(!data.exists()) { "$data already exists" }
        val saves = File(home, "SaveFiles").apply { mkdirs() }
        // More autosaves than the game keeps, and older than its own
        val names = listOf("Autosave", "My game", "Autosave-1.tmp") + (1..30).map { "Autosave-$it" }
        for ((index, name) in names.withIndex()) File(saves, name).run {
            writeText("Save $name of another game")
            setLastModified(1_600_000_000_000 + index * 60_000)
        }
        File(home, "MultiplayerGames").mkdirs()
        File(home, "MultiplayerGames/Their game").writeText("Their game")
        before = snapshot(home)
    }

    fun play() {
        waitFor("first screen") { UncivGame.Current.screen != null }
        onGL { Gdx.gl.glGetError() } // Not about what is drawn here, see GameHarness
        if (onGL { screen is GameStartScreen }) capture("splash")
        waitFor("choice of language") { UncivGame.Current.screen is LanguagePickerScreen }
        Thread.sleep(500)
        capture("language")
        checkTexts("language")
        click("Pick language")
        waitFor("main menu") { screen is MainMenuScreen }
        Thread.sleep(2500)
        capture("main-menu")
        checkTexts("main menu")
        check("3D is on for new players", onGL { UncivGame.Current.settings.worldMap3D && UncivGame.Current.canShowWorldMap3D == true })
        check("no multiplayer in the main menu", onGL { find(screen.stage.root) { it is Label && it.text.toString() == "Multiplayer" }.none() })
        check("nothing to resume, and no saves are listed", onGL { UncivGame.Current.files.run { !autosaves.autosaveExists() && getSaves().none() } })

        onGL { Popup(screen.stage).apply { add(AboutTab.asTable()).row(); addCloseButton() }.open(force = true) }
        Thread.sleep(400)
        capture("about")
        checkTexts("about", credits = 2)
        onGL { (screen.stage.actors.last() as Popup).close() }

        onGL { screen.openOptionsPopup() }
        Thread.sleep(400)
        capture("options")
        checkTexts("options")
        check("no page for multiplayer in the options", !OptionsPopupPages.Multiplayer.let { page ->
            onGL { find(screen.stage.root) { it is Label && it.text.toString() == page.label }.any() } })
        onGL { (screen.stage.actors.last() as Popup).close() }

        onGL { UncivGame.Current.pushScreen { CivilopediaScreen(RulesetCache.getVanillaRuleset(), CivilopediaCategories.Tutorial, "New Game") } }
        Thread.sleep(700)
        capture("civilopedia")
        checkTexts("civilopedia")
        onGL { UncivGame.Current.popScreen() }

        onGL {
            val loadScreen = LoadGameScreen()
            UncivGame.Current.pushScreen { loadScreen }
            loadScreen.javaClass.getDeclaredMethod("handleLoadGameException", Exception::class.java, String::class.java)
                .apply { isAccessible = true }.invoke(loadScreen, IllegalStateException("Only a test"), "Could not load game!")
        }
        Thread.sleep(700)
        capture("broken-save")
        checkTexts("broken save")
        onGL { UncivGame.Current.popScreen() }

        val (width, height) = onGL { Pair(Gdx.graphics.width, Gdx.graphics.height) }
        onGL { (Gdx.graphics as Lwjgl3Graphics).window.restoreWindow() } // It starts maximized
        Thread.sleep(500)
        onGL { Gdx.graphics.setWindowedMode(600, 1000) }
        Thread.sleep(2500)
        check("the window is upright", onGL { Gdx.graphics.width < Gdx.graphics.height })
        capture("main-menu-upright")
        onGL { Gdx.graphics.setWindowedMode(width, height) }
        Thread.sleep(1500)

        load(GameStarter.startNewGame(GameSetupInfo().apply { mapParameters.mapSize = MapSize(12) }))
        settle("first map")
        capture("first-turn")
        checkTexts("first turn")
        closePopups()
        check("the first map is in 3D", onGL { WorldMapRenderer3D.getIfEnabled() != null })
        repeat(TURNS) { nextTurn() }
        Thread.sleep(3000) // For the last autosave
        capture("after-$TURNS-turns")

        val saves = File(data, "SaveFiles").list().orEmpty()
        check("saves are in the own folder: ${saves.sorted()}", "Autosave" in saves && saves.size > 5)
        check("settings are in the own folder", File(data, "GameSettings.json").isFile)
        val after = snapshot(home)
        check("${before.size} files elsewhere in the home folder are as before, changed: ${(before.entries - after.entries) + (after.entries - before.entries)}", after == before)
        check("nothing is left where the game was started: ${File(".").list()!!.toList()}", File(".").list()!!.isEmpty())

        UncivGame.handleUncaughtThrowable(IllegalStateException("Only a test"))
        waitFor("crash screen") { screen is CrashScreen }
        Thread.sleep(700)
        capture("crash")
        checkTexts("crash", credits = 1)
    }

    private fun find(root: Actor, matches: (Actor) -> Boolean): Sequence<Actor> = sequence {
        if (!root.isVisible) return@sequence
        if (matches(root)) yield(root)
        if (root is Group) for (child in root.children.toList()) yieldAll(find(child, matches))
    }

    /** The name of Unciv may only show up to give [credits] */
    private fun checkTexts(where: String, credits: Int = 0) {
        val texts = onGL { find(screen.stage.root) { it is Label && "Unciv" in it.text }.map { (it as Label).text.toString() }.toList() }
        check("$where mentions Unciv ${texts.size} times: ${texts.map { it.take(200) }}", texts.size == credits)
    }

    private fun click(text: String) {
        val position = onGL {
            val button = find(screen.stage.root) { button -> button is Button && find(button) { it is Label && it.text.toString() == text }.any() }.first()
            screen.stage.stageToScreenCoordinates(button.localToStageCoordinates(Vector2(button.width / 2, button.height / 2)))
        }
        onGL { Gdx.input.inputProcessor.touchDown(position.x.toInt(), position.y.toInt(), 0, 0) }
        Thread.sleep(40)
        onGL { Gdx.input.inputProcessor.touchUp(position.x.toInt(), position.y.toInt(), 0, 0) }
    }
}
