package com.unciv.ui.screens.newgamescreen

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.Actor
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.unciv.ui.screens.worldscreen.hud3d.MenuFrame
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.HorizontalGroup
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.logic.GameInfo
import com.unciv.logic.GameStarter
import com.unciv.logic.IdChecker
import com.unciv.logic.UncivShowableException
import com.unciv.logic.civilization.AlertType
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.files.MapSaver
import com.unciv.logic.map.MapGeneratedMainType
import com.unciv.logic.multiplayer.Multiplayer
import com.unciv.logic.multiplayer.storage.FileStorageRateLimitReached
import com.unciv.models.metadata.BaseRuleset
import com.unciv.models.metadata.GameSetupInfo
import com.unciv.models.metadata.Player
import com.unciv.models.ruleset.Ruleset
import com.unciv.models.ruleset.RulesetCache
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.addSeparatorVertical
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.enable
import com.unciv.ui.components.extensions.pad
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.KeyCharAndCode
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.ExpanderTab
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.ToastPopup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.basescreen.RecreateOnResize
import com.unciv.ui.screens.pickerscreens.PickerScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.Log
import com.unciv.utils.isUUID
import com.unciv.utils.launchOnGLThread
import kotlinx.coroutines.coroutineScope
import java.net.URI
import kotlin.math.floor
import com.unciv.ui.components.widgets.AutoScrollPane as ScrollPane

class NewGameScreen(
    defaultGameSetupInfo: GameSetupInfo? = null
): IPreviousScreen, PickerScreen(), RecreateOnResize {

    override val gameSetupInfo = defaultGameSetupInfo ?: GameSetupInfo.fromSettings()
    override val ruleset = Ruleset()  // updateRuleset will clear and add
    private val newGameOptionsTable: GameOptionsTable
    internal val playerPickerTable: PlayerPickerTable
    private val mapOptionsTable: MapOptionsTable
    private var mapOptionsTableInitialized = false
    /** Whether to look like the other menus, with everything in rows */
    private val hasFrame = MenuFrame.isForNewGame(this)

    enum class ValidationSection { GameOptions, MapOptions, Players }
    data class SetupValidationIssue(val section: ValidationSection, val message: String)

    private val validationBannerLabel: Label = "".toLabel(Color.CORAL, fontSize = 15).apply {
        wrap = true
        setAlignment(Align.center)
        isVisible = false
    }
    private val gameOptionsErrorLabel: Label = "".toLabel(Color.CORAL, fontSize = 14).apply {
        wrap = true
        isVisible = false
    }
    private val mapOptionsErrorLabel: Label = "".toLabel(Color.CORAL, fontSize = 14).apply {
        wrap = true
        isVisible = false
    }
    private val playersErrorLabel: Label = "".toLabel(Color.CORAL, fontSize = 14).apply {
        wrap = true
        isVisible = false
    }
    private var gameOptionsScrollPane: ScrollPane? = null
    private var mapOptionsScrollPane: ScrollPane? = null
    private var playersScrollPane: ScrollPane? = null
    private var hasDisplayedValidationErrors = false

    init {
        val isPortrait = isNarrowerThan4to3()

        // The mods loaded here may come from the last-started game (see GameSetupInfo.fromSettings) -
        // if that combination is now broken (e.g. a mod was updated/removed), silently fall back to
        // defaults instead of opening straight into an unusable, error-flagged mod selection.
        if (defaultGameSetupInfo == null) resetIfInitialModsAreBroken()

        tryUpdateRuleset(updateUI = false)  // must come before playerPickerTable so mod nations from fromSettings

        // remove the victory types which are not in the rule set (e.g. were in the recently disabled mod)
        gameSetupInfo.gameParameters.victoryTypes.removeAll { it !in ruleset.victories.keys }

        if (gameSetupInfo.gameParameters.victoryTypes.isEmpty())
            gameSetupInfo.gameParameters.victoryTypes.addAll(ruleset.selectableVictories().map { it.name })

        rightSideButton.enable()  // now because PlayerPickerTable init might disable it again
        playerPickerTable = PlayerPickerTable(
            this, gameSetupInfo.gameParameters,
            if (isPortrait) stage.width - 20f else if (hasFrame) stage.width / 3 - 40f else 0f
        )
        newGameOptionsTable = GameOptionsTable(
            this, isPortrait,
            updatePlayerPickerTable = { desiredCiv -> playerPickerTable.update(desiredCiv) },
            updatePlayerPickerRandomLabel = { playerPickerTable.updateRandomNumberLabel() }
        )
        mapOptionsTable = MapOptionsTable(this)
        mapOptionsTableInitialized = true
        closeButton.onActivation {
            mapOptionsTable.cancelBackgroundJobs()
            game.popScreen()
        }
        closeButton.keyShortcuts.add(KeyCharAndCode.BACK)

        if (hasFrame) Unit // see below, needs all buttons
        else if (isPortrait) initPortrait()
        else initLandscape()
        bottomTable.background = skinStrings.getUiBackground("NewGameScreen/BottomTable", tintColor = skinStrings.skinConfig.clearColor)
        topTable.background = skinStrings.getUiBackground("NewGameScreen/TopTable", tintColor = skinStrings.skinConfig.clearColor)

        val horizontalGroup = HorizontalGroup().padBottom(5f).space(10f)
        rightSideGroup.addActorAt(0, horizontalGroup)

        if (UncivGame.Current.settings.lastGameSetup != null) {
            val resetToDefaultsButton = "Reset to defaults".toTextButton()
            resetToDefaultsButton.onClick {
                ConfirmPopup(
                    this,
                    "Are you sure you want to reset all game options to defaults?",
                    "Reset to defaults",
                ) {
                    val gameSetupInfo = GameSetupInfo().apply {
                        gameParameters.espionageEnabled = true
                    }
                    game.replaceCurrentScreen{ NewGameScreen(gameSetupInfo) }
                }.open(true)
            }
            horizontalGroup.addActor(resetToDefaultsButton)
        }

        val startGameButton = if (hasFrame) "Start game!".toTextButton(MenuFrame.getMainButtonStyle())
            else "Start game!".toTextButton().apply { color = Color.GREEN }
        startGameButton.onClick(this::startGameAvoidANRs)
        horizontalGroup.addActor(startGameButton)
        pickerPane.rightSideButton.remove()

        if (hasFrame) {
            initFrame(horizontalGroup.children.toList().dropLast(1), startGameButton)
        } else {
            bottomTable.row()
            bottomTable.add(validationBannerLabel).colspan(3).growX().pad(4f, 12f, 2f, 12f)
        }

        // Clear stale inline validation feedback as soon as the user edits any option, map setting, or player
        val clearOnEdit = object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) {
                if (hasDisplayedValidationErrors) showInlineValidationIssues(emptyList())
            }
        }
        newGameOptionsTable.addListener(clearOnEdit)
        mapOptionsTable.addListener(clearOnEdit)
        playerPickerTable.addListener(clearOnEdit)
    }

    private fun showInlineValidationIssues(issues: List<SetupValidationIssue>) {
        hasDisplayedValidationErrors = issues.isNotEmpty()
        val bySection = issues.groupBy { it.section }
        fun updateLabel(label: Label, section: ValidationSection, scroll: ScrollPane?) {
            val msgs = bySection[section]?.map { it.message.tr() }.orEmpty()
            label.setText(msgs.joinToString("\n"))
            label.isVisible = msgs.isNotEmpty()
            if (msgs.isNotEmpty()) {
                // Scroll offending column to top so the inline error is always immediately visible
                scroll?.scrollY = 0f
                scroll?.updateVisualScroll()
            }
        }
        updateLabel(gameOptionsErrorLabel, ValidationSection.GameOptions, gameOptionsScrollPane)
        updateLabel(mapOptionsErrorLabel, ValidationSection.MapOptions, mapOptionsScrollPane)
        updateLabel(playersErrorLabel, ValidationSection.Players, playersScrollPane)

        // In 3-column desktop layout the per-column labels sit directly above each offending section;
        // reserve the bottom summary banner for portrait mode (where sections may be collapsed) or multi-section issues.
        val showBanner = issues.isNotEmpty() && (isNarrowerThan4to3() || bySection.size > 1)
        val bannerText = if (!showBanner) ""
        else if (isNarrowerThan4to3() && issues.size > 1) "${issues.first().message.tr()} (+${issues.size - 1})"
        else issues.joinToString("  •  ") { it.message.tr() }
        validationBannerLabel.setText(bannerText)
        validationBannerLabel.isVisible = showBanner
    }

    /** Fast synchronous validation that gives instant inline feedback without locking input or popping modals. */
    fun getLocalValidationIssues(): List<SetupValidationIssue> {
        val issues = ArrayList<SetupValidationIssue>()
        val params = gameSetupInfo.gameParameters

        if (params.isOnlineMultiplayer && !UncivGame.Current.supportsOnlineMultiplayer) {
            issues.add(SetupValidationIssue(ValidationSection.GameOptions, "Online multiplayer is unavailable in this browser preview."))
        }

        if (params.isOnlineMultiplayer) {
            for (player in params.players.filter { it.playerType == PlayerType.Human }) {
                if (!(IdChecker.checkAndReturnPlayerUuid(player.playerId)?.playerID?.isUUID() ?: false)) {
                    issues.add(SetupValidationIssue(ValidationSection.Players, "Invalid Player ID!"))
                    break
                }
            }
            if (!params.anyoneCanSpectate) {
                if (params.players.none { it.playerId == UncivGame.Current.settings.multiplayer.getUserId() })
                    issues.add(SetupValidationIssue(ValidationSection.Players, "You are not allowed to spectate!"))
            }
        }

        if (params.players.none {
                it.playerType == PlayerType.Human &&
                    !(it.chosenCiv == Constants.spectator && params.isOnlineMultiplayer)
            }) {
            issues.add(SetupValidationIssue(ValidationSection.Players, "No human players selected!"))
        }

        if (params.victoryTypes.isEmpty()) {
            issues.add(SetupValidationIssue(ValidationSection.GameOptions, "No victory conditions were selected!"))
        }

        if (mapOptionsTableInitialized) {
            if (mapOptionsTable.mapTypeSelectBox.selected.value == MapGeneratedMainType.custom) {
                if (gameSetupInfo.mapFile == null) {
                    issues.add(SetupValidationIssue(ValidationSection.MapOptions, "Could not load map!"))
                }
            } else {
                val mapSize = gameSetupInfo.mapParameters.mapSize
                val message = mapSize.fixUndesiredSizes(gameSetupInfo.mapParameters.worldWrap)
                if (message != null) {
                    with(mapOptionsTable.generatedMapOptionsTable) {
                        customMapSizeRadius.intValue = mapSize.radius
                        customMapWidth.intValue = mapSize.width
                        customMapHeight.intValue = mapSize.height
                    }
                    issues.add(SetupValidationIssue(ValidationSection.MapOptions, message))
                }
            }
        }

        return issues
    }

    private fun startGameAvoidANRs(){
        // Run fast local validation inline first — no input lock, no serial modal popups
        val localIssues = getLocalValidationIssues()
        showInlineValidationIssues(localIssues)
        if (localIssues.isNotEmpty()) return

        // Don't allow players to click the game while slow I/O validation (MP server / custom map disk load) runs
        Gdx.input.inputProcessor = null
        mapOptionsTable.cancelBackgroundJobs()
        Concurrency.run {  // even just *checking* can take time
            val asyncIssue = getAsyncValidationIssue()
            if (asyncIssue != null) {
                Concurrency.runOnGLThread {
                    showInlineValidationIssues(listOf(asyncIssue))
                    Gdx.input.inputProcessor = stage
                }
                return@run
            }

            // Requires a custom popup so can't be folded into inline validation
            val modCheckResult = newGameOptionsTable.modCheckboxes.savedModcheckResult
            newGameOptionsTable.modCheckboxes.savedModcheckResult = null
            if (modCheckResult != null) {
                Concurrency.runOnGLThread {
                    AcceptModErrorsPopup(
                        this@NewGameScreen, modCheckResult,
                        action = {
                            gameSetupInfo.gameParameters.acceptedModCheckErrors = modCheckResult
                            startGameAvoidANRs()
                        }
                    )
                    Gdx.input.inputProcessor = stage
                }
                return@run
            }
            startGame()
        }
    }

    private fun getAsyncValidationIssue(): SetupValidationIssue? {
        if (gameSetupInfo.gameParameters.isOnlineMultiplayer) {
            if (!checkConnectionToMultiplayerServer()) {
                val msg = if (Multiplayer.usesCustomServer()) "Couldn't connect to Multiplayer Server!"
                    else "Couldn't connect to Dropbox!"
                return SetupValidationIssue(ValidationSection.GameOptions, msg)
            }
        }
        if (mapOptionsTable.mapTypeSelectBox.selected.value == MapGeneratedMainType.custom) {
            val map = try {
                MapSaver.loadMap(gameSetupInfo.mapFile!!)
            } catch (_: Throwable) {
                return SetupValidationIssue(ValidationSection.MapOptions, "Could not load map!")
            }

            val rulesetIncompatibilities = map.getRulesetIncompatibility(ruleset)
            if (rulesetIncompatibilities.isNotEmpty()) {
                val msg = "Map is incompatible with the chosen ruleset!".tr() + "\n" +
                    rulesetIncompatibilities.joinToString("\n") { it.tr() }
                return SetupValidationIssue(ValidationSection.MapOptions, msg)
            }
        }
        return null
    }

    // Kept for backwards compatibility with callers inspecting setup errors
    fun getErrorMessage(): String? {
        return getLocalValidationIssues().firstOrNull()?.message ?: getAsyncValidationIssue()?.message
    }
    
    private fun startGame() {

        Concurrency.runOnGLThread {
            rightSideButton.disable()
            rightSideButton.setText(Constants.working.tr())
            setSkin()
            
            // Creating a new game can take a while and we don't want ANRs
            Concurrency.runOnNonDaemonThreadPool("NewGame") {
                startNewGame()
            }
        }
    }

    /** Subtables may need an upper limit to their width - they can ask this function. */
    // In sync with isPortrait in init, here so UI details need not know about 3-column vs 1-column layout
    internal fun getColumnWidth() = floor(stage.width / (if (isNarrowerThan4to3()) 1 else 3))

    internal fun refreshExampleMap() {
        if (mapOptionsTableInitialized)
            mapOptionsTable.refreshExampleMap()
    }

    private fun initFrame(otherButtons: List<Actor>, startGameButton: Actor) {
        pickerPane.remove()
        val table = MenuFrame.createPanel()
        table.setFillParent(true)
        MenuFrame.addTitle(table, "New game") {
            mapOptionsTable.cancelBackgroundJobs()
            game.popScreen()
        }

        val columns = Table()
        fun addColumn(content: Table, errorLabel: Label): ScrollPane {
            content.background = null // The panel has one
            content.top()
            val wrapped = Table().apply {
                top()
                add(errorLabel).growX().padBottom(4f).row()
                add(content).growX().top()
            }
            if (columns.hasChildren()) columns.add(ImageGetter.getDot(Hud3D.line)).width(1f).growY()
            val scroll = ScrollPane(wrapped).apply { setOverscroll(false, false) }
            columns.add(scroll).width(stage.width / 3 - 30f).growY().pad(4f, 10f, 4f, 10f)
            return scroll
        }
        gameOptionsScrollPane = addColumn(newGameOptionsTable, gameOptionsErrorLabel)
        mapOptionsScrollPane = addColumn(mapOptionsTable, mapOptionsErrorLabel)
        playersScrollPane = addColumn(playerPickerTable, playersErrorLabel)
        table.add(columns).grow().row()
        table.add(validationBannerLabel).growX().pad(2f, 16f, 2f, 16f).row()

        MenuFrame.addButtons(table, listOf(closeButton) + otherButtons, listOf(startGameButton))
        stage.addActor(table)
    }

    private fun initLandscape() {
        scrollPane.setScrollingDisabled(true,true)

        topTable.add("Game Options".toLabel(fontSize = Constants.headingFontSize)).pad(20f, 0f)
        topTable.addSeparatorVertical(ImageGetter.CHARCOAL, 1f)
        topTable.add("Map Options".toLabel(fontSize = Constants.headingFontSize)).pad(20f,0f)
        topTable.addSeparatorVertical(ImageGetter.CHARCOAL, 1f)
        topTable.add("Civilizations".toLabel(fontSize = Constants.headingFontSize)).pad(20f,0f)
        topTable.addSeparator(Color.CLEAR, height = 1f)

        fun wrapWithError(content: Table, errorLabel: Label) = Table().apply {
            top()
            add(errorLabel).growX().padBottom(4f).row()
            add(content).growX().top()
        }
        gameOptionsScrollPane = ScrollPane(wrapWithError(newGameOptionsTable, gameOptionsErrorLabel))
            .apply { setOverscroll(false, false) }
        topTable.add(gameOptionsScrollPane)
                .width(stage.width / 3).top()
        topTable.addSeparatorVertical(Color.CLEAR, 1f)
        mapOptionsScrollPane = ScrollPane(wrapWithError(mapOptionsTable, mapOptionsErrorLabel))
            .apply { setOverscroll(false, false) }
        topTable.add(mapOptionsScrollPane)
                .width(stage.width / 3).top()
        topTable.addSeparatorVertical(Color.CLEAR, 1f)
        topTable.add(Table().apply {
            top()
            add(playersErrorLabel).growX().padBottom(4f).row()
            add(playerPickerTable).grow()  // No outer ScrollPane, PlayerPickerTable has its own
        }).width(stage.width / 3).top()
    }

    private fun initPortrait() {
        scrollPane.setScrollingDisabled(false,false)

        topTable.add(ExpanderTab("Game Options") {
            it.add(gameOptionsErrorLabel).growX().padBottom(4f).row()
            it.add(newGameOptionsTable).row()
        }).expandX().fillX().row()
        topTable.addSeparator(Color.DARK_GRAY, height = 1f)

        topTable.add(newGameOptionsTable.modCheckboxes).expandX().fillX().row()
        topTable.addSeparator(Color.DARK_GRAY, height = 1f)

        topTable.add(ExpanderTab("Map Options") {
            it.add(mapOptionsErrorLabel).growX().padBottom(4f).row()
            it.add(mapOptionsTable).row()
        }).expandX().fillX().row()
        topTable.addSeparator(Color.DARK_GRAY, height = 1f)

        (playerPickerTable.playerListTable.parent as ScrollPane).setScrollingDisabled(true,true)
        topTable.add(ExpanderTab("Civilizations") {
            it.add(playersErrorLabel).growX().padBottom(4f).row()
            it.add(playerPickerTable).row()
        }).expandX().fillX().row()
    }

    private fun checkConnectionToMultiplayerServer(): Boolean {
        return try {
            val multiplayerServer = UncivGame.Current.settings.multiplayer.getServer()
            val u = URI(if (Multiplayer.usesDropbox()) "https://content.dropboxapi.com" else multiplayerServer).toURL()
            val con = u.openConnection()
            con.connectTimeout = 3000
            con.connect()

            true
        } catch(_: Throwable) {
            false
        }
    }

    private suspend fun startNewGame() = coroutineScope {
        val popup = Popup(this@NewGameScreen)
        launchOnGLThread {
            popup.addGoodSizedLabel(Constants.working).row()
            popup.open()
            ImageGetter.setNewRuleset(ruleset) // To build the temp atlases
        }

        val newGame:GameInfo
        try {
            val selectedScenario = mapOptionsTable.getSelectedScenario()
            newGame = if (selectedScenario == null)
                GameStarter.startNewGame(gameSetupInfo)
            else {
                val gameInfo = game.files.loadGameFromFile(selectedScenario.file)
                // Remove the Spectator - it was recommended by the wiki as Scenario builder
                gameInfo.civilizations.removeIf { it.civID == Constants.spectator }
                for (civ in gameInfo.civilizations) {
                    civ.playerType = PlayerType.AI
                    civ.diplomacy.remove(Constants.spectator)
                    civ.popupAlerts.removeIf { it.type == AlertType.FirstContact && it.value == Constants.spectator }
                }
                // Ergo the Spectator can't be chosen from NewGameScreen - make sure
                gameSetupInfo.gameParameters.players.removeIf { it.chosenCiv == Constants.spectator }
                // Now assign player types to explicit player Nation choices that exist in the game,
                // remembering which are already "used".
                // (at the moment NewGameScreen forbids such choices for scenarios, but let's support it here in case someone goes and does) 
                val randomPool = gameInfo.civilizations.filter { it.isMajorCiv }.map { it.civID }.toMutableSet()
                fun Civilization.assign(playerInfo: Player) {
                    playerType = playerInfo.playerType
                    randomPool.remove(civID)
                }
                for (playerInfo in gameSetupInfo.gameParameters.players) {
                    if (playerInfo.chosenCiv == Constants.random) continue
                    gameInfo.getCivilizationOrNull(playerInfo.chosenCiv)?.assign(playerInfo)
                }
                // Now assign player types for "Random" entries
                for (playerInfo in gameSetupInfo.gameParameters.players) {
                    if (playerInfo.chosenCiv != Constants.random) continue
                    val civID = randomPool.randomOrNull() ?: continue
                    gameInfo.getCivilizationOrNull(civID)?.assign(playerInfo)
                }
                // If the Spectator was active when saved, skip it
                if (gameInfo.currentPlayer == Constants.spectator) {
                    gameInfo.currentPlayer = ""
                    gameInfo.nextTurn() // TODO Risky - triggers?
                    gameInfo.turns--
                }
                gameInfo
            }
        } catch (exception: Exception) {
            exception.printStackTrace()
            launchOnGLThread {
                popup.apply {
                    reuseWith("It looks like we can't make a map with the parameters you requested!")
                    row()
                    addGoodSizedLabel("Maybe you put too many players into too small a map?").row()
                    addButton("Copy to clipboard"){
                        Gdx.app.clipboard.contents = exception.stackTraceToString()
                    }
                    addCloseButton()
                }
                Gdx.input.inputProcessor = stage
                rightSideButton.enable()
                rightSideButton.setText("Start game!".tr())
            }
            return@coroutineScope
        }

        if (gameSetupInfo.gameParameters.isOnlineMultiplayer) {
            newGame.isUpToDate = true // So we don't try to download it from dropbox the second after we upload it - the file is not yet ready for loading!
            try {
                game.onlineMultiplayer.createGame(newGame)
                game.files.autosaves.requestAutoSave(newGame)
            } catch (ex: FileStorageRateLimitReached) {
                launchOnGLThread {
                    popup.reuseWith("Server limit reached! Please wait for [${ex.limitRemainingSeconds}] seconds", true)
                    rightSideButton.enable()
                    rightSideButton.setText("Start game!".tr())
                }
                Gdx.input.inputProcessor = stage
                return@coroutineScope
            } catch (ex: Exception) {
                Log.error("Error while creating game", ex)
                launchOnGLThread {
                    popup.reuseWith("Could not upload game!", true)
                    rightSideButton.enable()
                    rightSideButton.setText("Start game!".tr())
                }
                Gdx.input.inputProcessor = stage
                return@coroutineScope
            }
        }

        val worldScreen = game.loadGame(newGame)
        
        worldScreen.autoSave()

        if (newGame.gameParameters.isOnlineMultiplayer) {
            launchOnGLThread {
                    // Save gameId to clipboard because you have to do it anyway.
                    Gdx.app.clipboard.contents = newGame.gameId
                    // Popup to notify the User that the gameID got copied to the clipboard
                    ToastPopup("Game ID copied to clipboard!".tr(), worldScreen, 2500)
            }
        }
    }

    /** If the mod/baseRuleset combination inherited from [gameSetupInfo] is broken (Error severity),
     *  reset it to the default base ruleset with no mods, so we never build the UI around an
     *  unusable selection. */
    private fun resetIfInitialModsAreBroken() {
        val gameParameters = gameSetupInfo.gameParameters
        if (gameParameters.mods.isEmpty()) return
        val (_, errors) = RulesetCache.checkCombinedModLinks(gameParameters.mods, gameParameters.baseRuleset)
        if (!errors.isError()) return
        gameParameters.mods.clear()
        gameParameters.baseRuleset = BaseRuleset.Civ_V_GnK.fullName
    }

    /** Updates our local [ruleset] from [gameSetupInfo], guarding against exceptions.
     *
     *  Note: The options reset on failure is not propagated automatically to the Widgets -
     *  the caller must ensure that.
     *
     *  @return Success - failure means gameSetupInfo was reset to defaults and the Ruleset was reverted to G&K
     */
    fun tryUpdateRuleset(updateUI: Boolean): Boolean {
        var success = true
        fun handleFailure(message: String): Ruleset {
            success = false
            ToastPopup(message, this, 5000)
            gameSetupInfo.gameParameters.mods.clear()
            gameSetupInfo.gameParameters.baseRuleset = BaseRuleset.Civ_V_GnK.fullName
            return RulesetCache[BaseRuleset.Civ_V_GnK.fullName]!!
        }

        val newRuleset = try {
            // this can throw with non-default gameSetupInfo, e.g. when Mods change or we change the impact of Mod errors
            RulesetCache.getComplexRuleset(gameSetupInfo.gameParameters)
        } catch (ex: UncivShowableException) {
            handleFailure("«YELLOW»{Your previous options needed to be reset to defaults.}«»\n\n${ex.localizedMessage}")
        } catch (ex: Throwable) {
            Log.debug("updateRuleset failed", ex)
            handleFailure("«RED»{Your previous options needed to be reset to defaults.}«»")
        }

        ruleset.clear()
        ruleset.add(newRuleset)
        // Activate restored mod translations before constructing or updating the options tables.
        game.translations.translationActiveMods = gameSetupInfo.gameParameters.getModsAndBaseRuleset()
        ImageGetter.setNewRuleset(ruleset)
        game.musicController.setModList(gameSetupInfo.gameParameters.getModsAndBaseRuleset())

        if (updateUI) newGameOptionsTable.updateRuleset(ruleset)
        return success
    }

    fun lockTables() {
        playerPickerTable.locked = true
        newGameOptionsTable.locked = true
    }

    fun unlockTables() {
        playerPickerTable.locked = false
        newGameOptionsTable.locked = false
    }

    fun updateTables() {
        playerPickerTable.gameParameters = gameSetupInfo.gameParameters
        playerPickerTable.update()
        newGameOptionsTable.changeGameParameters(gameSetupInfo.gameParameters)
        newGameOptionsTable.update()
    }

    override fun recreate(): BaseScreen = NewGameScreen(gameSetupInfo)
}
