package com.unciv.app.desktop

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration.GLEmulation
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.glutils.HdpiMode
import com.badlogic.gdx.utils.GdxRuntimeException
import com.badlogic.gdx.utils.Os
import com.badlogic.gdx.utils.SharedLibraryLoader
import com.unciv.AppInfo
import com.unciv.UncivGame
import com.unciv.app.desktop.DesktopScreenMode.Companion.getMaximumWindowBounds
import com.unciv.json.json
import com.unciv.logic.files.SETTINGS_FILE_NAME
import com.unciv.logic.files.UncivFiles
import com.unciv.models.metadata.GameSettings
import com.unciv.models.metadata.GameSettings.ScreenSize
import com.unciv.models.metadata.GameSettings.WindowState
import com.unciv.models.ruleset.Ruleset
import com.unciv.models.ruleset.RulesetCache
import com.unciv.models.ruleset.validation.RulesetErrorSeverity
import com.unciv.models.ruleset.validation.RulesetValidator
import com.unciv.models.ruleset.validation.UniqueAutoUpdater
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.utils.Display
import com.unciv.utils.Log
import com.unciv.utils.isRunFromJar
import org.lwjgl.system.Configuration
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.Taskbar
import java.awt.Toolkit
import java.io.File
import java.net.URL
import kotlinx.coroutines.runBlocking
import kotlin.system.exitProcess


internal object DesktopLauncher {

    @JvmStatic
    fun main(arg: Array<String>) {

        // Find the index of the "-creategame" parameter
        val createGameArg = arg.find { it.startsWith("--creategame=") }
        if (createGameArg != null) {
            val settingsPath = createGameArg.substringAfter("=")
            val game = UncivGame(true)

            UncivGame.Current = game
            UncivGame.Current.settings = GameSettings()
            RulesetCache.loadRulesets(consoleMode = true, noMods = false)
            // Call the function to create a game with the specified path
            runBlocking {
                CreateGameFromSettings.startGame(settingsPath)
            }
            exitProcess(0)
        }

        // The uniques checker requires the file system to be set up, which happens after lwjgl initializes it
        if (arg.isNotEmpty() && arg[0] == "mod-ci") {
            ImagePacker.packImagesPerMod(".", ".")
            val ruleset = Ruleset()
            ruleset.folderLocation = FileHandle(".")
            val jsonsFolder = FileHandle("jsons")
            if (jsonsFolder.exists()) {
                // Load vanilla ruleset from the JAR, in case the mod requires parts of it
                RulesetCache.loadRulesets(consoleMode = true, noMods = true)
                // Load the actual ruleset here
                ruleset.load(jsonsFolder)
            }
            UniqueAutoUpdater.autoupdateUniques(ruleset)
            val errors = RulesetValidator.create(ruleset, true).getErrorList()
            println(errors.getErrorText(true))
            exitProcess(if (errors.any { it.errorSeverityToReport == RulesetErrorSeverity.Error }) 1 else 0)
        }

        if (arg.isNotEmpty() && arg[0] == "--version") {
            println(AppInfo.fullVersion)
            exitProcess(0)
        }

        if (SharedLibraryLoader.os == Os.MacOsX) {
            Configuration.GLFW_LIBRARY_NAME.set("glfw_async")
            // Since LibGDX 1.13.1 on Mac you cannot call Lwjgl3ApplicationConfiguration.getPrimaryMonitor()
            //  before GraphicsEnvironment.getLocalGraphicsEnvironment().
            GraphicsEnvironment.getLocalGraphicsEnvironment()
        }

        // Setup Desktop logging
        Log.backend = DesktopLogBackend()

        // Setup Desktop display
        Display.platform = DesktopDisplay()

        // Setup Desktop font
        Fonts.fontImplementation = DesktopFont()

        // Setup Desktop saver-loader
        UncivFiles.saverLoader = if (LinuxX11SaverLoader.isRequired()) LinuxX11SaverLoader() else DesktopSaverLoader()
        UncivFiles.preferExternalStorage = false
        UncivFiles.useExternalStorage = false

        // Solves a rendering problem in specific GPUs and drivers.
        // For more info see https://github.com/yairm210/Unciv/pull/3202 and https://github.com/LWJGL/lwjgl/issues/119
        System.setProperty("org.lwjgl.opengl.Display.allowSoftwareOpenGL", "true")

        val isRunFromJAR = isRunFromJar(this)
        val customDataDirPrefix = "--data-dir="
        val customDataDir = arg.find { it.startsWith(customDataDirPrefix) }?.removePrefix(customDataDirPrefix)
            // When run from the sources, saves and mods stay in the assets folder
            ?: if (isRunFromJAR) DataFolder.getOrCreate() else null
        val dataDirectory = customDataDir ?: "."

        ImagePacker.packImages(isRunFromJAR, dataDirectory)

        val config = Lwjgl3ApplicationConfiguration()
        config.setWindowIcon("ExtraImages/Icons/AppIcon32.png", "ExtraImages/Icons/AppIcon128.png")
        if (SharedLibraryLoader.os == Os.MacOsX) updateDockIconForMacOs("ExtraImages/Icons/AppIcon128.png")
        config.setTitle(AppInfo.name)
        config.setHdpiMode(HdpiMode.Logical)
        config.setWindowSizeLimits(WindowState.minimumWidth, WindowState.minimumHeight, -1, -1)


        // LibGDX not yet configured, use regular java class
        val maximumWindowBounds = getMaximumWindowBounds()


        val settings = UncivFiles.getSettingsForPlatformLaunchers(dataDirectory)
        if (settings.isFreshlyCreated) {
            settings.screenSize = ScreenSize.Large // By default we guess that Desktops have larger screens
            settings.windowState = WindowState(maximumWindowBounds)
            settings.worldMap3D = canHaveOpenGL3 // Only for new players, everybody else keeps the map they have

            FileHandle(dataDirectory + File.separator + SETTINGS_FILE_NAME).writeString(json().toJson(settings), false, Charsets.UTF_8.name()) // so when we later open the game we get fullscreen
        }
        // Kludge! This is a workaround - the matching call in DesktopDisplay doesn't "take" quite permanently,
        // the window might revert to the "config" values when the user moves the window - worse if they
        // minimize/restore. And the config default is 640x480 unless we set something here.
        val (width, height) = settings.windowState.coerceIn(maximumWindowBounds)
        config.setWindowedMode(width, height)

        config.setInitialBackgroundColor(BaseScreen.clearColor)

        if (!isRunFromJAR) {
            UniqueDocsWriter().write()
            UiElementDocsWriter().write()
        }



        // HardenGdxAudio extends Lwjgl3Application, and the Lwjgl3Application constructor runs as long as the game runs
        val game = DesktopGame(config, customDataDir)
        if (settings.worldMap3D && canHaveOpenGL3) runWithOpenGL3(game, config)
        else HardenGdxAudio(game, config)
        exitProcess(0)
    }

    private val canHaveOpenGL3 get() = SharedLibraryLoader.os != Os.MacOsX

    /** The 3D world map needs an OpenGL 3 context, while the 2D shaders need one that still supports GLSL 1.
     *  Asking for exactly 3.0 yields such a compatibility context, 3.2 and up wouldn't - and macOS never does. */
    private fun runWithOpenGL3(game: DesktopGame, config: Lwjgl3ApplicationConfiguration) {
        config.setOpenGLEmulation(GLEmulation.GL30, 3, 0)
        try {
            HardenGdxAudio(game, config)
        } catch (ex: GdxRuntimeException) {
            if (UncivGame.isCurrentInitialized()) throw ex // The window was fine, this is some later problem
            Log.error("No OpenGL 3 available, the world map will be in 2D", ex)
            config.setOpenGLEmulation(GLEmulation.GL20, 2, 0)
            HardenGdxAudio(game, config)
        }
    }

    private fun updateDockIconForMacOs(fileName: String) {
        try {
            val defaultToolkit: Toolkit = Toolkit.getDefaultToolkit()
            val imageResource: URL = FileHandle(fileName).file().toURI().toURL()
            val image: Image = defaultToolkit.getImage(imageResource)
            val taskbar = Taskbar.getTaskbar()
            taskbar.iconImage = image
        } catch (_: Throwable) { }
    }
}
