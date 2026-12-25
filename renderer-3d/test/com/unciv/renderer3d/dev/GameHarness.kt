// The world screen keeps most of what a player can do internal
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.unciv.renderer3d.dev

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.json.json
import com.unciv.logic.GameInfo
import com.unciv.logic.GameStarter
import com.unciv.logic.battle.Battle
import com.unciv.logic.battle.MapUnitCombatant
import com.unciv.logic.battle.TargetHelper
import com.unciv.logic.civilization.NotificationCategory
import com.unciv.logic.civilization.NotificationIcon
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.map.MapShape
import com.unciv.logic.map.MapSize
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.map.tile.RoadStatus
import com.unciv.logic.map.tile.Tile
import com.unciv.models.metadata.GameParameters
import com.unciv.models.metadata.GameSettings
import com.unciv.models.metadata.GameSetupInfo
import com.unciv.models.metadata.Player
import com.unciv.renderer3d.map.OverlayGrid
import com.unciv.renderer3d.render.MapRenderer3D
import com.unciv.ui.components.tilegroups.layers.TileLayerCityButton
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.cityscreen.CityScreen
import com.unciv.ui.screens.mainmenuscreen.MainMenuScreen
import com.unciv.ui.screens.worldscreen.PlayerReadyScreen
import com.unciv.ui.screens.worldscreen.UndoHandler
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.bottombar.BattleTableHelpers.battleAnimationDeferred
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapHolder
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapRenderer3D
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapTileUpdater
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Starts the desktop game with its regular launcher and plays a scripted game, for checking the 3D map by screenshots.
 * Input goes through the stage's input processor like that of a player.
 *
 * Options: `--data-dir=` (required, gets its own settings and saves), `--out=` (required), `--2d`, `--radius=12`, `--hotseat`, `--turns=5`,
 * `--sound` with sounds at their usual volumes, `--hud[=language]` for just the user interface in several window sizes,
 * `--reasons` for what the user interface tells about buttons that are disabled,
 * `--late` for a huge map late in the game, with counts of draw calls and the time spent outside of drawing,
 * `--city` for everything the city screen can do,
 * `--screens` for pictures of the other screens,
 * `--turn` for everything that wants attention during an ordinary turn,
 * `--whole-game[=300]` for a game played by the computer up to that turn, but shown like to a player,
 * `--new-player` for the first start without any settings, where the data dir is the home folder of that player - see [NewPlayerCheck],
 * `--soak[=50]` for whether memory grows over that many turns
 */
object GameHarness {
    private lateinit var out: File
    private var shot = 0
    private var failures = 0
    /** Milliseconds, including the wait for the next frame */
    private var slowestCall = 0L

    @JvmStatic
    fun main(args: Array<String>) {
        val options = args.associate { it.removePrefix("--").substringBefore('=') to it.substringAfter('=', "true") }
        val dataDir = File(options.getValue("data-dir")).absoluteFile
        out = File(options.getValue("out")).absoluteFile
        dataDir.mkdirs()
        out.mkdirs()
        System.setProperty("user.home", dataDir.path) // Saves may be looked up there, too
        val isNewPlayer = "new-player" in options
        if (isNewPlayer) NewPlayerCheck.prepare(dataDir) else writeSettings(dataDir, options)
        thread(isDaemon = true, name = "Harness") {
            try {
                play(options)
            } catch (ex: Throwable) {
                failures++
                ex.printStackTrace()
            }
            println("HARNESS slowest call on the GL thread took $slowestCall ms")
            println("HARNESS finished with $failures failures")
            onGL { Gdx.app.exit() }
        }
        val launcher = Class.forName("com.unciv.app.desktop.DesktopLauncher")
        launcher.getMethod("main", Array<String>::class.java).invoke(null, if (isNewPlayer) emptyArray<String>() else arrayOf("--data-dir=$dataDir"))
        exitProcess(0)
    }

    private fun writeSettings(dataDir: File, options: Map<String, String>) {
        val settings = GameSettings().apply {
            worldMap3D = "2d" !in options
            showTutorials = false
            screenSize = GameSettings.ScreenSize.valueOf(options["ui"] ?: "Large")
            val (width, height) = (options["window"] ?: "1600x900").split('x').map { it.toInt() }
            windowState = GameSettings.WindowState(width, height)
            if ("sound" !in options) {
                soundEffectsVolume = 0f
                citySoundsVolume = 0f
                musicVolume = 0f
                voicesVolume = 0f
            }
            autoUnitCycle = false
            multiplayer.setServer("http://127.0.0.1:9") // No contact to the outside
            multiplayer.setUserId("00000000-0000-0000-0000-000000000000")
        }
        File(dataDir, "GameSettings.json").writeText(json().toJson(settings))
    }

    //region Helpers

    internal fun <T> onGL(action: () -> T): T {
        val result = CompletableFuture<T>()
        val start = System.nanoTime()
        Gdx.app.postRunnable {
            try { result.complete(action()) } catch (ex: Throwable) { result.completeExceptionally(ex) }
        }
        return result.get(60, TimeUnit.SECONDS).also { slowestCall = maxOf(slowestCall, (System.nanoTime() - start) / 1_000_000) }
    }

    internal fun waitFor(what: String, timeoutSeconds: Int = 60, condition: () -> Boolean) {
        val end = System.nanoTime() + timeoutSeconds * 1_000_000_000L
        while (System.nanoTime() < end) {
            if (UncivGame.isCurrentInitialized() && Gdx.app != null && onGL { Gdx.graphics.requestRendering(); condition() }) return
            Thread.sleep(30)
        }
        throw IllegalStateException("Timed out waiting for $what")
    }

    internal val world get() = UncivGame.Current.worldScreen!!
    internal val map get() = world.mapHolder

    internal fun check(what: String, isOk: Boolean) {
        if (!isOk) failures++
        println("HARNESS ${if (isOk) "ok  " else "FAIL"} $what")
    }

    private fun isBusy(): Boolean {
        val renderer = WorldMapRenderer3D.getIfEnabled() ?: return false
        val scheduler = renderer.javaClass.getDeclaredField("scheduler").apply { isAccessible = true }.get(renderer)
        return scheduler.javaClass.getMethod("isBusy").invoke(scheduler) as Boolean
    }

    internal fun settle(what: String, timeoutSeconds: Int = 60) {
        Thread.sleep(700) // animations
        val start = System.nanoTime()
        waitFor("chunks: $what", timeoutSeconds) { !isBusy() }
        println("HARNESS $what: chunks settled after another ${(System.nanoTime() - start) / 1_000_000} ms")
        Thread.sleep(200)
    }

    /** Draws a frame and reads it before it is swapped */
    internal fun capture(name: String) = onGL {
        UncivGame.Current.render()
        val width = Gdx.graphics.backBufferWidth
        val height = Gdx.graphics.backBufferHeight
        val pixmap = Pixmap.createFromFrameBuffer(0, 0, width, height)
        for (i in 3 until pixmap.pixels.capacity() step 4) pixmap.pixels.put(i, -1) // The window isn't transparent
        PixmapIO.writePNG(FileHandle(File(out, "%02d-%s.png".format(shot++, name))), pixmap, 1, true)
        pixmap.dispose()
        if (UncivGame.Current.screen is WorldScreen) checkBorders(name)
        val error = Gdx.gl.glGetError() // Of anything since the last time
        if (error != GL20.GL_NO_ERROR) check("GL error $error at $name", false)
    }

    /** The renderer must have the borders of exactly the tiles which the player may see them on */
    private fun checkBorders(what: String) {
        val game = WorldMapRenderer3D.getIfEnabled()
        if (game != null) {
            fun Any.read(field: String) = javaClass.getDeclaredField(field).apply { isAccessible = true }.get(this)!!
            val grid = game.read("renderer").read("overlays").read("grid") as OverlayGrid
            val withBorder = world.gameInfo.tileMap.values.filter { grid.alpha(it.position.x, it.position.y, 0) and OverlayGrid.EDGES != 0 }
            val leaked = withBorder.filter { !it.isExplored(world.viewingCiv) || it.getOwner() == null }
            check("$what: borders on ${withBorder.size} tiles, ${leaked.size} of them unexplored or unowned", leaked.isEmpty())
        }
    }

    private fun screenPosition(tile: Tile): Vector2 {
        val group = map.tileGroups[world.selectedGameView.getTile(tile)]!!
        return world.stage.stageToScreenCoordinates(map.tileToStageCoordinates(group, Vector2(27f, 26f)))
    }

    internal fun click(x: Float, y: Float, button: Int = 0) {
        onGL { Gdx.input.inputProcessor.touchDown(x.toInt(), y.toInt(), 0, button) }
        Thread.sleep(40)
        onGL { Gdx.input.inputProcessor.touchUp(x.toInt(), y.toInt(), 0, button) }
        Thread.sleep(400) // Distinguishes taps from double taps, and lets background tasks finish
    }

    internal fun click(tile: Tile, button: Int = 0) = onGL { screenPosition(tile) }.let { click(it.x, it.y, button) }

    private fun click(actor: Actor) = onGL {
        // In 3D, overlays have a wrapper without a size of its own
        val target = if (actor is Group && actor.width == 0f) actor.children.first() else actor
        world.stage.stageToScreenCoordinates(target.localToStageCoordinates(Vector2(target.width / 2, target.height / 2)))
    }.let { click(it.x, it.y) }

    internal fun closePopups() = onGL {
        world.viewingCiv.popupAlerts.clear()
        for (actor in world.stage.actors.toList()) if (actor is Popup) actor.close()
        world.stage.actors.toList().filterIsInstance<Popup>().forEach { it.remove() }
    }

    /** Presses the drag along the ground, like a player would */
    private fun drag(dx: Int, dy: Int, button: Int = 0) {
        val x = Gdx.graphics.width / 2
        val y = Gdx.graphics.height / 2
        onGL { Gdx.input.inputProcessor.touchDown(x, y, 0, button) }
        for (step in 1..10) onGL { Gdx.input.inputProcessor.touchDragged(x + dx * step / 10, y + dy * step / 10, 0) }
        onGL { Gdx.input.inputProcessor.touchUp(x + dx, y + dy, 0, button) }
        Thread.sleep(200)
    }

    private fun scroll(amount: Float, times: Int) {
        repeat(times) { onGL { Gdx.input.inputProcessor.scrolled(0f, amount) }; Thread.sleep(120) }
        Thread.sleep(500)
    }

    internal fun load(game: GameInfo) = runBlocking { UncivGame.Current.loadGame(game) }

    //endregion

    private fun play(options: Map<String, String>) {
        while (Gdx.app == null) Thread.sleep(100)
        onGL { Gdx.graphics.setVSync(false) } // Desktops may slow down windows covered by others to a frame per second
        if ("new-player" in options) return NewPlayerCheck.play()
        waitFor("main menu") { UncivGame.Current.screen is MainMenuScreen }
        println("HARNESS GL ${onGL { Gdx.gl.glGetString(GL20.GL_VERSION) }}, gl30 ${Gdx.gl30 != null}")
        println("HARNESS GL error before the first map: ${onGL { Gdx.gl.glGetError() }}")
        val hotseat = "hotseat" in options
        if ("late" in options) return LateGame.play(options)
        if ("whole-game" in options) return WholeGame.play(options)
        val game = GameStarter.startNewGame(GameSetupInfo(GameParameters().apply {
            players = arrayListOf(Player("Rome", PlayerType.Human), Player("Greece", if (hotseat) PlayerType.Human else PlayerType.AI))
            numberOfCityStates = 3
        }).apply {
            mapParameters.mapSize = MapSize(options["radius"]?.toInt() ?: 12)
            mapParameters.shape = MapShape.hexagonal
            mapParameters.worldWrap = true
            mapParameters.seed = options["seed"]?.toLong() ?: 7
        })
        val start = System.nanoTime()
        load(game)
        println("HARNESS loadGame took ${(System.nanoTime() - start) / 1_000_000} ms")
        if (hotseat) return playHotseat()
        closePopups()
        capture("progressive")
        settle("initial")
        println("HARNESS initial map complete after ${(System.nanoTime() - start) / 1_000_000} ms")
        closePopups()
        capture("initial")

        val hasRenderer = onGL { WorldMapRenderer3D.getIfEnabled() != null }
        check("3D is ${if ("2d" in options) "off" else "on"}", hasRenderer != "2d" in options)
        checkClicks()
        if ("hud" in options) return captureHud(options.getValue("hud"))
        if ("city" in options) return CityCheck.play()
        if ("screens" in options) return ScreensCheck.play()
        if ("menus" in options) return MenusCheck.play(onlyScreens = options["menus"] == "screens")
        if ("reasons" in options) return ReasonsCheck.run()
        if ("turn" in options) return TurnCheck.play()
        if ("soak" in options) return soak(options.getValue("soak").toIntOrNull() ?: 50)
        checkMoveAndCity()
        repeat(options["turns"]?.toInt() ?: 5) { nextTurn() }
        settle("after turns")
        closePopups()
        capture("after-turns")
        checkClicks()

        scroll(1f, 8)
        capture("zoomed-out")
        checkClicks()
        val besidesCity = world.viewingCiv.getCapital()!!.getCenterTile().getTilesAtDistance(2).first { it.isExplored(world.viewingCiv) }
        onGL { map.setCenterPosition(besidesCity.position, immediately = true, selectUnit = false) }
        scroll(-1f, 14)
        capture("zoomed-in")
        checkClicks()
        scroll(1f, 5)
        drag(200, 100)
        capture("panned")
        checkRotation()

        onGL { Gdx.graphics.setWindowedMode(1100, 800) }
        Thread.sleep(1500)
        waitFor("resized screen") { UncivGame.Current.screen is WorldScreen }
        settle("resize")
        closePopups()
        capture("resized")
        checkClicks()

        onGL { UncivGame.Current.goToMainMenu() }
        waitFor("main menu") { UncivGame.Current.screen is MainMenuScreen }
        Thread.sleep(1500)
        capture("main-menu")
        val save = onGL { UncivGame.Current.files.autosaves.let { UncivGame.Current.gameInfo!!.clone().apply { setTransients() } } }
        load(save)
        settle("loaded again")
        closePopups()
        capture("loaded-again")
        checkClicks()
        revealAndCapture()
    }

    /** Clicks on the projected centers of tiles all over the view, which must select exactly these tiles */
    private fun checkClicks() {
        val targets = onGL {
            world.gameInfo.tileMap.values.filter { tile ->
                val position = screenPosition(tile)
                // Where no HUD is
                position.x > Gdx.graphics.width * 0.3 && position.x < Gdx.graphics.width * 0.68
                    && position.y > Gdx.graphics.height * 0.25 && position.y < Gdx.graphics.height * 0.72
                    && !tile.isCityCenter() && tile.neighbors.none { it.isCityCenter() }
            }.shuffled(kotlin.random.Random(1)).take(8)
        }
        var hits = 0
        for (tile in targets) {
            onGL { map.removeUnitActionOverlay(); world.bottomUnitTable.selectUnit(); world.shouldUpdate = true }
            click(tile)
            val selected = onGL { map.selectedTile?.position() }
            if (selected == tile.position) hits++
            else println("HARNESS clicked ${tile.position} (${tile.baseTerrain} ${tile.terrainFeatures}, explored ${tile.isExplored(world.viewingCiv)}) but selected $selected")
        }
        check("clicks select the right tile: $hits of ${targets.size}", hits == targets.size && targets.isNotEmpty())
        closePopups()
    }

    /** Everything has to work from any side */
    private fun checkRotation() {
        fun rotation() = onGL { WorldMapRenderer3D.yaw }
        fun press(key: Int) { onGL { Gdx.input.inputProcessor.keyDown(key); Gdx.input.inputProcessor.keyUp(key) }; Thread.sleep(200) }
        fun compass() = onGL { world.minimapWrapper.minimap.children.last() }
        if (onGL { map.projection3D } == null) {
            press(Input.Keys.LEFT_BRACKET)
            return check("2D does not rotate", rotation() == 0f)
        }
        for (turn in 1..3) {
            press(Input.Keys.LEFT_BRACKET)
            waitFor("rotation") { WorldMapRenderer3D.yaw == WorldMapRenderer3D.targetYaw }
            settle("rotated")
            capture("rotated-$turn")
            checkClicks()
            // The ground follows the pointer, unless that's where the known world ends
            onGL { map.setCenterPosition(world.viewingCiv.getCapital()!!.location.toHexCoord(), immediately = true, selectUnit = false) }
            Thread.sleep(300)
            val tile = onGL { world.gameInfo.tileMap.values.minByOrNull { val at = screenPosition(it); at.dst(Gdx.graphics.width / 2f, Gdx.graphics.height / 2f) }!! }
            val before = onGL { screenPosition(tile) }
            drag(90, 0)
            drag(0, 60)
            val after = onGL { screenPosition(tile) }
            println("HARNESS dragged ${after.x - before.x}, ${after.y - before.y} rather than 90, 60")
            check("the map follows the pointer", kotlin.math.abs(after.x - before.x - 90) < 30 && kotlin.math.abs(kotlin.math.abs(after.y - before.y) - 60) < 25 )
        }
        val scrolled = onGL { map.scrollX to map.scrollY }
        val turned = rotation()
        drag(100, 0, Input.Buttons.MIDDLE)
        check("dragging with the middle button turns the map", rotation() - turned > 0.2f && onGL { map.scrollX to map.scrollY } == scrolled)
        check("compass shown", compass().isVisible)
        click(compass())
        waitFor("north") { WorldMapRenderer3D.yaw == 0f }
        check("compass hidden again", !compass().isVisible)
    }

    private fun checkMoveAndCity() {
        val civ = world.viewingCiv
        val warrior = civ.units.getCivUnits().first { it.isMilitary() }
        onGL { map.setCenterPosition(warrior.getTile().position, immediately = true, selectUnit = false) }
        Thread.sleep(300)
        click(warrior.getTile())
        check("military unit selected", onGL { world.bottomUnitTable.selectedUnit?.id } == warrior.id)
        closePopups()
        settle("selection")
        capture("unit-selected")

        val from = warrior.getTile()
        val target = onGL { warrior.movement.getReachableTilesInCurrentTurn().filter { it != from && warrior.movement.canMoveTo(it) && !it.isCityCenter() }
            .maxByOrNull { it.aerialDistanceTo(from) }!! }
        click(target)
        capture("move-button")
        val overlay = onGL { map.unitActionOverlaysForHarness().firstOrNull() }
        check("move button shown", overlay != null)
        if (overlay != null) {
            click(overlay)
            Thread.sleep(200)
            capture("moving")
            Thread.sleep(800)
        }
        check("unit moved by button from ${from.position} to ${target.position}: now at ${warrior.getTile().position}", warrior.getTile() == target)
        settle("move")
        capture("moved")
        closePopups() // One may have met somebody

        val settler = world.viewingCiv.units.getCivUnits().first { it.name == "Settler" }
        val settlerFrom = settler.getTile()
        val near = onGL { settler.movement.getReachableTilesInCurrentTurn().firstOrNull { it != settlerFrom && settler.movement.canMoveTo(it) } }
        if (near != null) {
            onGL { world.bottomUnitTable.selectUnit(world.selectedGameView.getMapUnitView(settler)); world.shouldUpdate = true }
            Thread.sleep(200)
            click(near, 1)
            Thread.sleep(900)
            check("unit moved by right click", settler.getTile() == near)
        }
        nextTurn()
        val settlerNow = world.viewingCiv.units.getCivUnits().first { it.name == "Settler" }
        onGL {
            world.viewingCiv.addCity(settlerNow.getTile().position, settlerNow)
            settlerNow.destroy()
            world.bottomUnitTable.selectUnit()
            world.shouldUpdate = true
        }
        settle("city founded")
        closePopups()
        onGL { map.setCenterPosition(world.viewingCiv.getCapital()!!.location.toHexCoord(), immediately = true, selectUnit = false) }
        Thread.sleep(300)
        capture("city")

        val cityButton = onGL { map.tileGroups[world.selectedGameView.getTile(world.viewingCiv.getCapital()!!.getCenterTile())]!!.layerCityButton.cityButtonForHarness() }
        repeat(2) { // The first one may only move it
            if (UncivGame.Current.screen !is WorldScreen) return@repeat
            click(cityButton)
            // That takes a number of frames, so on slow machines the second click would miss it
            var lastY = Float.NaN
            waitFor("city button to rest") {
                val y = cityButton.localToStageCoordinates(Vector2()).y
                (y == lastY || UncivGame.Current.screen !is WorldScreen).also { lastY = y }
            }
        }
        waitFor("city screen", 10) { UncivGame.Current.screen is CityScreen }
        Thread.sleep(500)
        capture("city-screen")
        onGL { UncivGame.Current.popScreen() }
        waitFor("world screen") { UncivGame.Current.screen is WorldScreen }
        Thread.sleep(300)
        capture("back-from-city")
    }

    /** Everything at once the world screen may show */
    private fun captureHud(language: String) {
        val civ = world.viewingCiv
        val settler = civ.units.getCivUnits().first { it.name == "Settler" }
        onGL {
            civ.addCity(settler.getTile().position, settler)
            settler.destroy()
            civ.tech.techsToResearch.add("Agriculture".takeIf { civ.tech.canBeResearched(it) } ?: "Pottery")
            civ.addGold(1234)
            civ.policies.addCulture(100)
            civ.diplomacyFunctions.makeCivilizationsMeet(world.gameInfo.civilizations.first { it.civName == "Greece" })
        }
        nextTurn()
        val notifications = listOf("Rome has grown!", "Your [Warrior] has been attacked by an enemy [Archer] and lost quite some health", "We have discovered a natural wonder")
        for ((width, height) in listOf(1600 to 900, 2560 to 1440, 1280 to 720, 1000 to 600, 1100 to 800, 700 to 900)) {
            if (language != "true") onGL {
                UncivGame.Current.settings.language = language
                UncivGame.Current.translations.tryReadTranslationForCurrentLanguage()
            }
            onGL { Gdx.graphics.setWindowedMode(width, height) }
            Thread.sleep(1200)
            waitFor("resized screen") { UncivGame.Current.screen is WorldScreen }
            val warrior = onGL {
                for ((index, text) in notifications.withIndex())
                    world.viewingCiv.addNotification(text, if (index == 1) NotificationCategory.War else NotificationCategory.General, "OtherIcons/Notifications")
                world.viewingCiv.addNotification("[Monument] has been built in [Rome]", NotificationCategory.Production, "BuildingIcons/Monument", NotificationIcon.Construction)
                world.viewingCiv.addNotification("We have encountered [Greece]!", NotificationCategory.Diplomacy, NotificationIcon.Diplomacy, "Greece")
                world.viewingCiv.addNotification("An enemy [Archer] has attacked our [Warrior]", NotificationCategory.War, "Archer", NotificationIcon.War, "UnitIcons/Warrior")
                world.viewingCiv.units.getCivUnits().first { it.isMilitary() }
            }
            onGL { map.setCenterPosition(warrior.getTile().position, immediately = true, selectUnit = false); world.bottomUnitTable.selectUnit(); world.shouldUpdate = true }
            settle("$width x $height")
            closePopups()
            capture("$width-idle")
            val enemyTile = onGL {
                val tile = warrior.getTile().neighbors.first { it.isLand && !it.isImpassible() && !it.isCityCenter() }
                if (tile.militaryUnit == null) world.gameInfo.tileMap.placeUnitNearTile(tile.position, "Warrior", world.gameInfo.getBarbarianCivilization())
                world.viewingCiv.cache.updateViewableTiles()
                world.bottomUnitTable.selectUnit(world.selectedGameView.getMapUnitView(warrior))
                world.shouldUpdate = true
                warrior.getTile().neighbors.first { it.militaryUnit != null && it.militaryUnit!!.civ.isBarbarian }
            }
            Thread.sleep(300)
            click(enemyTile)
            closePopups()
            capture("$width-battle")
            if (width == 1600) {
                onGL { world.openOptionsPopup() }
                Thread.sleep(500)
                capture("options")
                closePopups()
            }
            if (width == 1600) checkHudInput()
            // Makes all strategic resources known, for a crowded top bar
            if (width == 2560) onGL { for (tech in world.gameInfo.ruleset.technologies.keys) if (!world.viewingCiv.tech.isResearched(tech)) world.viewingCiv.tech.addTechnology(tech, false) }
        }
    }

    private fun checkHudInput() {
        val action = onGL {
            val row = world.unitActionsTable.children.last() as Group
            world.stage.stageToScreenCoordinates(row.children.first().localToStageCoordinates(Vector2(20f, 20f)))
        }
        onGL { Gdx.input.inputProcessor.mouseMoved(action.x.toInt(), action.y.toInt()) }
        Thread.sleep(900)
        capture("tooltip")
        val corner = onGL { world.minimapWrapper.run { world.stage.stageToScreenCoordinates(Vector2(x + width - 22f, y + 22f)) } }
        val before = onGL { world.minimapWrapper.height }
        click(corner.x, corner.y)
        capture("minimap-large")
        check("minimap enlarged", onGL { world.minimapWrapper.height } > before)
        val largeCorner = onGL { world.minimapWrapper.run { world.stage.stageToScreenCoordinates(Vector2(x + width - 22f, y + 22f)) } }
        click(largeCorner.x, largeCorner.y)
        check("minimap back to normal", onGL { world.minimapWrapper.height } == before)
        click(action.x, action.y)
        check("unit fortified by its button", onGL { world.viewingCiv.units.getCivUnits().any { it.isFortified() } })
        onGL { world.bottomUnitTable.selectUnit(world.selectedGameView.getMapUnitView(world.viewingCiv.units.getCivUnits().first())); world.shouldUpdate = true }
        Thread.sleep(300)
        val tile = onGL { world.viewingCiv.units.getCivUnits().first().getTile() }
        val tilePosition = onGL { screenPosition(tile).cpy() }
        click(world.bottomUnitTable.closeButton)
        Thread.sleep(500)
        check("unit deselected by the close button", onGL { world.bottomUnitTable.selectedUnit == null })
        check("map stays where it was", onGL { screenPosition(tile).dst(tilePosition) } < 1f)
        capture("unit-closed")
        click(world.nextTurnButton)
        waitFor("screen of the next turn button", 10) { UncivGame.Current.screen !is WorldScreen }
        onGL { UncivGame.Current.popScreen() }
        waitFor("world screen") { UncivGame.Current.screen is WorldScreen }
        click(world.techPolicyAndDiplomacy.children.first { it.width > 0f })
        waitFor("tech screen", 10) { UncivGame.Current.screen !is WorldScreen }
        Thread.sleep(300)
        capture("tech-screen")
        onGL { UncivGame.Current.popScreen() }
        waitFor("world screen") { UncivGame.Current.screen is WorldScreen }
    }

    private fun checkUndo() {
        val unit = world.viewingCiv.units.getCivUnits().first { it.isMilitary() }
        val from = unit.getTile()
        onGL { map.setCenterPosition(from.position, immediately = true, selectUnit = false) }
        // Moves that reveal something can't be undone
        val target = onGL { unit.movement.getReachableTilesInCurrentTurn().firstOrNull { target -> target != from && unit.movement.canMoveTo(target)
            && target.getTilesInDistance(2).all { it.isExplored(world.viewingCiv) } } } ?: return println("HARNESS nowhere to move for undo")
        onGL { world.bottomUnitTable.selectUnit(world.selectedGameView.getMapUnitView(unit)); world.shouldUpdate = true }
        Thread.sleep(200)
        click(target, 1)
        Thread.sleep(900)
        val movedScreen = world
        check("can undo move from ${from.position} to ${unit.getTile().position}", onGL { with(UndoHandler) { movedScreen.canUndo() } })
        onGL { with(UndoHandler) { movedScreen.restoreUndoCheckpoint() } }
        waitFor("undo") { UncivGame.Current.worldScreen.let { it != null && it !== movedScreen } && UncivGame.Current.screen is WorldScreen }
        settle("undo")
        closePopups()
        capture("undone")
        check("undone", world.viewingCiv.units.getCivUnits().first { it.id == unit.id }.getTile().position == from.position)
    }

    internal fun nextTurn(closePopups: Boolean = true) {
        val before = world
        val turn = before.gameInfo.turns
        onGL { before.nextTurn() }
        waitFor("next turn") { UncivGame.Current.worldScreen.let { it != null && it !== before && it.gameInfo.turns > turn } && UncivGame.Current.screen === UncivGame.Current.worldScreen }
        println("HARNESS turn ${world.gameInfo.turns}, busy right after: ${onGL { UncivGame.Current.render(); isBusy() }}")
        if (closePopups) closePopups()
    }

    /** Everything explored, for an overview of all kinds of terrain */
    private fun revealAndCapture() {
        onGL {
            for (tile in world.gameInfo.tileMap.values) tile.setExplored(world.viewingCiv, true)
            map.selectedTile = null
            world.shouldUpdate = true
        }
        scroll(1f, 8)
        settle("everything explored")
        closePopups()
        capture("explored")
        checkClicks()
        checkUndo()
        develop()
        fight()
        measure()
        captureOverlays()
        // Once around the world
        val tileMap = world.gameInfo.tileMap
        val seam = tileMap.values.filter { it.position.x == -it.position.y }.maxByOrNull { it.position.x }!!
        // For borders across the seam, usually in the sea
        onGL {
            world.viewingCiv.addCity(seam.position)
            map.selectedTile = null
            world.shouldUpdate = true
            map.setCenterPosition(seam.position, immediately = true, selectUnit = false)
        }
        Thread.sleep(300)
        closePopups()
        capture("seam-city")
        onGL { map.setCenterPosition(seam.position, immediately = true, selectUnit = false) }
        Thread.sleep(300)
        repeat(4) {
            val before = onGL { map.scrollX }
            drag(-150, 0)
            println("HARNESS scrollX $before -> ${onGL { map.scrollX }} of ${onGL { map.maxX }}")
            capture("seam")
        }
        checkClicks()
        val wonder = world.gameInfo.tileMap.values.firstOrNull { it.naturalWonder != null }
        if (wonder != null) {
            onGL { map.setCenterPosition(wonder.position, immediately = true, selectUnit = false) }
            scroll(-1f, 4)
            capture("wonder")
        }
        val foreign = world.gameInfo.civilizations.filter { it != world.viewingCiv }.flatMap { it.cities }.firstOrNull()
        if (foreign != null) {
            onGL { map.setCenterPosition(foreign.location.toHexCoord(), immediately = true, selectUnit = false) }
            Thread.sleep(500)
            capture("foreign-city-in-fog")
        }
        if (Gdx.gl30 != null) checkToggle()
    }

    /** Roads and improvements all around the capital, which would take a player a hundred turns */
    private fun develop() {
        onGL {
            val civ = world.viewingCiv
            val center = civ.getCapital()!!.getCenterTile()
            val ruleset = world.gameInfo.ruleset
            val names = ruleset.tileImprovements.values.filter { it.terrainsCanBeBuiltOn.isNotEmpty() || it.name in listOf("Farm", "Mine", "Pasture", "Camp", "Quarry", "Plantation") }.map { it.name }
            for ((i, tile) in center.getTilesInDistance(4).withIndex()) {
                if (tile.isCityCenter() || tile.isImpassible()) continue
                if (tile.isLand && (tile.aerialDistanceTo(center) <= 2 || i % 3 == 0)) tile.roadStatus = if (i % 2 == 0) RoadStatus.Road else RoadStatus.Railroad
                val fitting = if (tile.isWater) listOf("Fishing Boats", "Offshore Platform") else if (tile.isHill()) listOf("Mine", "Quarry", "Terrace farm", "Fort")
                    else if (Constants.forest in tile.terrainFeatures) listOf("Lumber mill", "Camp") else names.filter { it != "Fishing Boats" && it != "Offshore Platform" }
                tile.improvement = fitting[i % fitting.size]
                civ.setLastSeenImprovement(tile.position, tile.improvement)
            }
            map.setCenterPosition(center.position, immediately = true, selectUnit = false)
            world.shouldUpdate = true
        }
        settle("developed")
        closePopups()
        capture("developed")
        scroll(-1f, 6)
        capture("developed-close")
        scroll(1f, 6)
        checkIcons()
        if (Gdx.gl30 != null && WorldMapRenderer3D.getIfEnabled() != null) checkQuality()
    }

    /** In 3D improvements are models, and only need an icon if the player wants that */
    private fun checkIcons() {
        fun count() = onGL { map.tileGroups.values.count { it.layerImprovement.improvementIcon?.isVisible == true } }
        fun withModel() = onGL { map.tileGroups.values.filter { it.layerImprovement.improvementIcon?.isVisible == true }
            .mapNotNull { it.tileView.getShownImprovement() }.filter { WorldMapRenderer3D.getIfEnabled()?.hasModel(it) == true } }
        fun show(value: Boolean) {
            onGL { UncivGame.Current.settings.showImprovementIcons3D = value; world.shouldUpdate = true }
            Thread.sleep(500)
        }
        val without = count()
        val needless = withModel()
        show(true)
        val with = count()
        capture("improvement-icons")
        show(false)
        if (onGL { WorldMapRenderer3D.getIfEnabled() } == null) check("2D always has icons of improvements: $without, $with", without == with && with > 20)
        else check("icons of improvements: $without rather than $with", without < 10 && with > 20)
        check("no icons where there are models: $needless", needless.isEmpty())
    }

    private fun checkQuality() {
        for (quality in listOf(GameSettings.MapQuality3D.Low, GameSettings.MapQuality3D.Ultra, GameSettings.MapQuality3D.High)) {
            onGL { UncivGame.Current.settings.worldMap3DQuality = quality }
            Thread.sleep(300)
            capture("quality-$quality")
            check("still in 3D with quality $quality", onGL { WorldMapRenderer3D.getIfEnabled() } != null)
        }
    }

    /** Two armies of all kinds of units, a move and an attack */
    private fun fight() {
        val civ = world.viewingCiv
        val center = civ.getCapital()!!.getCenterTile()
        val enemy = world.gameInfo.getBarbarianCivilization()
        lateinit var attacker: MapUnit
        lateinit var defender: MapUnit
        onGL {
            val names = listOf("Archer", "Horseman", "Catapult", "Pikeman", "Knight", "Musketman", "Cannon", "Tank", "Infantry", "War Elephant", "Settler", "Great General")
            val land = center.getTilesInDistance(4).filter { it.isLand && !it.isImpassible() && !it.isCityCenter() && it.militaryUnit == null && it.civilianUnit == null }.toList()
            for ((i, tile) in land.withIndex()) {
                if (i % 2 == 1) continue
                val unit = civ.units.placeUnitNearTile(tile.position, names[i / 2 % names.size]) ?: continue
                if (i % 5 == 0) unit.health = 40
                if (unit.isMilitary() && i % 4 == 0) civ.units.placeUnitNearTile(unit.getTile().position, "Worker")
            }
            if (center.militaryUnit == null) civ.units.placeUnitNearTile(center.position, "Spearman")
            attacker = civ.units.getCivUnits().first { unit -> unit.name in listOf("Horseman", "Pikeman", "Knight", "Musketman", "Infantry") && unit.getTile().neighbors.any { it in land && it.militaryUnit == null && it.civilianUnit == null } }
            val place = attacker.getTile().neighbors.first { it in land && it.militaryUnit == null && it.civilianUnit == null }
            defender = enemy.units.placeUnitNearTile(place.position, "Brute")!!
            map.setCenterPosition(center.position, immediately = true, selectUnit = false)
            world.shouldUpdate = true
        }
        settle("army")
        closePopups()
        capture("army")
        val models = onGL { map.tileGroups.values.count { group -> group.tileView.militaryUnit?.let { group.layerUnitArt.getSpriteSlot(it) }?.model3D != null } }
        check("units have models: $models", if (onGL { WorldMapRenderer3D.getIfEnabled() } != null) models > 5 else models == 0)
        scroll(-1f, 7)
        onGL { map.setCenterPosition(attacker.getTile().position, immediately = true, selectUnit = false) }
        Thread.sleep(500)
        capture("army-close")
        onGL {
            val view = world.selectedGameView
            world.battleAnimationDeferred(view.getMapUnitView(attacker).asCombatant(), 10, view.getMapUnitView(defender).asCombatant(), 20)
        }
        Thread.sleep(280)
        capture("attack")
        Thread.sleep(200)
        capture("attack-flash")
        Thread.sleep(1500)
        checkKill(attacker, defender)
        scroll(1f, 7)
    }

    /** Someone dies in an attack like one by click. In 3D it takes until the blow, after which nothing must keep the GPU busy. */
    private fun checkKill(attacker: MapUnit, defender: MapUnit) {
        fun Any.read(field: String) = javaClass.getDeclaredField(field).apply { isAccessible = true }.get(this)!!
        val renderer = onGL { WorldMapRenderer3D.getIfEnabled() }?.read("renderer") as MapRenderer3D?
        onGL {
            defender.health = 1
            attacker.health = 100
            attacker.currentMovement = 2f
            attacker.attacksThisTurn = 0
            val attackerView = world.selectedGameView.getMapUnitView(attacker)
            val target = TargetHelper.getAttackableEnemies(attacker, attacker.movement.getDistanceToTiles()).first { it.tileToAttack == defender.getTile() }
            val defenderView = world.selectedGameView.getMapUnitView(defender).asCombatant()
            map.projection3D?.prepareAttack()
            val damage = Battle.attackOrNuke(MapUnitCombatant(attacker), target)
            world.battleAnimationDeferred(attackerView.asCombatant(), damage.defenderDealt, defenderView, damage.attackerDealt)
            world.shouldUpdate = true
        }
        var mostFallen = 0
        for (i in 0 until 12) {
            Thread.sleep(120)
            if (i % 3 == 0) capture("kill")
            if (renderer != null) mostFallen = maxOf(mostFallen, onGL { renderer.units.fallenCount })
        }
        check("the attack was deadly", defender.isDestroyed)
        if (renderer == null) return
        onGL { UncivGame.Current.settings.animateWorldMap3D = false }
        check("$mostFallen figures fell", mostFallen > 0)
        // Counted in frames, as these may take very long without a GPU
        val attacked = onGL { Gdx.graphics.frameId }
        waitFor("end of the animation", 600) { !renderer.isAnimating }
        val needed = onGL { Gdx.graphics.frameId } - attacked
        check("the animation ended after $needed more frames", needed < 300)
        Thread.sleep(3000)
        val frames = countFrames(6)
        check("$frames frames in 6 s without anything happening", frames <= 3)
        checkIdleAnimation(renderer)
    }

    private fun countFrames(seconds: Int): Long {
        // Asking makes for a frame as well
        val before = onGL { Gdx.graphics.frameId }
        Thread.sleep(seconds * 1000L)
        return onGL { Gdx.graphics.frameId } - before
    }

    /** With the setting for it, there are frames all the time, but only as long as somebody sees them */
    private fun checkIdleAnimation(renderer: MapRenderer3D) {
        val window = (Gdx.graphics as Lwjgl3Graphics).window
        /** Virtual screens have no window manager that could take the focus away */
        fun focus(value: Boolean) = onGL { window.javaClass.getDeclaredField("focused").apply { isAccessible = true }.set(window, value) }
        println("HARNESS window has the focus: ${onGL { window.isFocused }}")
        focus(true)
        onGL { UncivGame.Current.settings.animateWorldMap3D = true }
        val started = onGL { renderer.units.idleTime }
        val animated = countFrames(6)
        check("$animated frames in 6 s of idle movement, at most 34 per second", animated in 6..204)
        check("units move while idle", onGL { renderer.units.idleTime } > started + 0.3f)
        focus(false)
        Thread.sleep(300)
        val unfocused = countFrames(4)
        check("$unfocused frames in 4 s without the focus", unfocused <= 3)
        focus(true)
        onGL { world.openCivilopedia() }
        Thread.sleep(3000)
        val covered = countFrames(4)
        check("$covered frames in 4 s behind another screen", covered <= 3)
        onGL { UncivGame.Current.popScreen() }
        Thread.sleep(1000)
        val again = countFrames(3)
        check("$again frames in 3 s after coming back", again >= 3)
        onGL { UncivGame.Current.settings.animateWorldMap3D = false }
        Thread.sleep(500)
        val off = countFrames(3)
        check("$off frames in 3 s after turning it off", off <= 3)
        onGL { UncivGame.Current.settings.animateWorldMap3D = true }
    }

    /** Movement range, an enemy in reach, and arrows for past and planned moves */
    private fun captureOverlays() {
        val unit = world.viewingCiv.units.getCivUnits().first { it.isMilitary() }
        onGL {
            unit.currentMovement = 2f
            val tiles = world.gameInfo.tileMap.values
            val rough = tiles.filter { tile -> tile.isLand && !tile.isImpassible() && tile.getUnits().none() && !tile.isCityCenter() && tile.militaryUnit == null }
                .maxByOrNull { tile -> tile.neighbors.count { it.isHill() } * 2 + tile.neighbors.count { it.isWater } + tile.neighbors.count { "Forest" in it.terrainFeatures } }!!
            unit.removeFromTile()
            unit.putInTile(rough)
            unit.movementMemories.clear()
            unit.addMovementMemory()
            val enemy = rough.neighbors.first { it.isLand && !it.isImpassible() && it.militaryUnit == null }
            world.gameInfo.tileMap.placeUnitNearTile(enemy.position, "Archer", world.gameInfo.getBarbarianCivilization())
            unit.civ.cache.updateViewableTiles()
            UncivGame.Current.settings.showUnitMovements = true
            map.selectedTile = null
            world.bottomUnitTable.selectUnit(world.selectedGameView.getMapUnitView(unit))
            map.setCenterPosition(rough.position, immediately = true, selectUnit = false)
            world.shouldUpdate = true
        }
        settle("overlays")
        closePopups()
        capture("attack")
        val far = onGL { unit.getTile().getTilesAtDistance(4).firstOrNull { it.isLand && !it.isImpassible() && it.militaryUnit == null && unit.movement.canReach(it) } }
        if (far != null) {
            onGL { unit.action = "moveTo ${far.position.x},${far.position.y}"; world.shouldUpdate = true }
            Thread.sleep(300)
            capture("path")
            onGL { unit.action = null }
        }
        onGL { UncivGame.Current.settings.showUnitMovements = false; world.shouldUpdate = true }
        scroll(1f, 8)
    }

    private fun measure() = onGL {
        fun time(what: String, times: Int, action: () -> Unit) {
            val start = System.nanoTime()
            var count = 0
            // Software rendering would take minutes
            while (count < times && System.nanoTime() - start < 10_000_000_000L) { action(); count++ }
            println("HARNESS time for $what: ${(System.nanoTime() - start) / 1000 / count} us, average of $count")
        }
        println("HARNESS ${world.gameInfo.tileMap.values.size} tiles")
        time("frame including GPU", 60) { UncivGame.Current.render(); Gdx.gl.glFinish() }
        val civView = world.selectedGameView.civView
        map.projection3D?.let { projection -> time("map update without changes", 5) { projection.updateMap(civView) } }
        val center = map.selectedTile?.let { world.gameInfo.tileMap[it.position()] } ?: world.gameInfo.tileMap.values.first()
        val isExplored = center.isExplored(world.viewingCiv)
        center.setExplored(world.viewingCiv, !isExplored)
        map.projection3D?.let { projection -> time("map update after one tile changed", 1) { projection.updateMap(civView) } }
        center.setExplored(world.viewingCiv, isExplored)
        map.projection3D?.updateMap(civView)
        time("world screen update", 1) { with(WorldMapTileUpdater) { map.updateTiles(civView) } }
    }

    /** Like the checkbox in the options */
    private fun checkToggle() {
        val settings = UncivGame.Current.settings
        val initial = settings.worldMap3D
        for (value in listOf(!initial, initial)) {
            settings.worldMap3D = value
            runBlocking { UncivGame.Current.reloadWorldscreen() }
            settle("switched to ${if (value) "3D" else "2D"}")
            closePopups()
            check("switched to ${if (value) "3D" else "2D"}", (map.projection3D != null) == value)
            capture("switched")
        }
    }

    /** Loading a game makes a new font, and Unciv never disposes the old one, in 2D or 3D. Nothing else has textures of 1024 x 1024 RGBA. */
    private fun isFontPage(texture: Int): Boolean {
        fun get(parameter: Int) = Class.forName("org.lwjgl.opengl.GL11C")
            .getMethod("glGetTexLevelParameteri", Int::class.java, Int::class.java, Int::class.java)
            .invoke(null, GL20.GL_TEXTURE_2D, 0, parameter) as Int
        while (Gdx.gl.glGetError() != GL20.GL_NO_ERROR) { /* only ours matter here */ }
        Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, texture)
        if (Gdx.gl.glGetError() != GL20.GL_NO_ERROR) return false // A texture array
        return get(0x1000) == 1024 && get(0x1001) == 1024 && get(0x1003) == GL20.GL_RGBA
    }

    /** Whether memory or OpenGL objects pile up in a long game */
    private fun soak(turns: Int) {
        class Usage(val heap: Long, val buffers: Int, val textures: Int, val chunks: Int)
        fun measureUsage(what: String): Usage {
            settle(what)
            repeat(3) { System.gc(); Thread.sleep(200) }
            val heap = Runtime.getRuntime().run { totalMemory() - freeMemory() } shr 20
            val usage = onGL {
                fun Any.read(field: String) = javaClass.getDeclaredField(field).apply { isAccessible = true }.get(this)!!
                val chunks = WorldMapRenderer3D.getIfEnabled()?.let { (it.read("renderer").read("chunks") as Collection<*>).size } ?: 0
                Usage(heap, (1..100_000).count { Gdx.gl.glIsBuffer(it) }, (1..20_000).count { Gdx.gl.glIsTexture(it) && !isFontPage(it) }, chunks)
            }
            println("HARNESS $what: ${usage.heap} MB, ${usage.buffers} buffers, ${usage.textures} textures, ${usage.chunks} chunks")
            return usage
        }
        onGL {
            val settler = world.viewingCiv.units.getCivUnits().first { it.name == "Settler" }
            world.viewingCiv.addCity(settler.getTile().position, settler)
            settler.destroy()
            for (tile in world.gameInfo.tileMap.values) tile.setExplored(world.viewingCiv, true)
            world.shouldUpdate = true
        }
        nextTurn()
        develop()
        val start = measureUsage("start")
        var middle = start
        for (turn in 1..turns) {
            nextTurn()
            onGL {
                // Something new to see in every turn
                val tile = world.gameInfo.tileMap.values.filter { it.isLand && !it.isImpassible() && !it.isCityCenter() }.random(kotlin.random.Random(turn))
                tile.roadStatus = if (tile.roadStatus == RoadStatus.None) RoadStatus.Road else RoadStatus.None
                map.setCenterPosition(tile.position, immediately = true, selectUnit = false)
                world.shouldUpdate = true
            }
            Thread.sleep(150)
            if (turn == turns / 2) middle = measureUsage("turn $turn")
            else if (turn % 10 == 0) measureUsage("turn $turn")
        }
        val end = measureUsage("end")
        capture("soak-end")
        check("chunks stay the same: ${start.chunks}, ${end.chunks}", start.chunks == end.chunks)
        check("buffers per chunk: ${start.buffers} at first, ${end.buffers} at last", end.buffers < start.buffers * 1.25f)
        check("textures: ${middle.textures} in the middle, ${end.textures} at last", end.textures <= middle.textures + 2)
        check("memory: ${middle.heap} MB in the middle, ${end.heap} MB at last", end.heap < middle.heap * 1.2f + 20)
        checkToggle()
        repeat(4) { checkToggle() }
        val toggled = measureUsage("after switching ten times")
        check("switching leaves nothing behind", toggled.buffers < end.buffers * 1.1f && toggled.textures <= end.textures && toggled.heap < end.heap * 1.2f + 20)
    }

    private fun playHotseat() {
        fun ready() {
            waitFor("player ready") { UncivGame.Current.screen is PlayerReadyScreen }
            onGL { UncivGame.Current.replaceCurrentScreen { world } }
            waitFor("world") { UncivGame.Current.screen is WorldScreen }
            closePopups()
        }
        ready()
        // Borders and a highlight that the other player must not get to see
        onGL {
            val settler = world.viewingCiv.units.getCivUnits().first { it.name == "Settler" }
            world.viewingCiv.addCity(settler.getTile().position, settler)
            settler.destroy()
            world.shouldUpdate = true
        }
        settle("first player")
        capture("first-player")
        onGL { world.nextTurn() }
        waitFor("other player") { UncivGame.Current.screen is PlayerReadyScreen }
        onGL { UncivGame.Current.replaceCurrentScreen { world } }
        closePopups()
        capture("second-player-first-frame")
        settle("second player")
        closePopups()
        capture("second-player")
        checkClicks()
    }

    private fun TileLayerCityButton.cityButtonForHarness() =
        javaClass.getDeclaredField("cityButton").apply { isAccessible = true }.get(this) as Actor

    @Suppress("UNCHECKED_CAST")
    private fun WorldMapHolder.unitActionOverlaysForHarness() =
        javaClass.getDeclaredField("unitActionOverlays").apply { isAccessible = true }.get(this) as List<Actor>
}
