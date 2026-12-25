package com.unciv.ui.screens.savescreens

import com.badlogic.gdx.scenes.scene2d.Actor
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.unciv.ui.screens.worldscreen.hud3d.MenuFrame
import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.GdxRuntimeException
import com.badlogic.gdx.utils.SerializationException
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.logic.UncivShowableException
import com.unciv.logic.github.Github
import com.unciv.logic.github.Github.folderNameToRepoName
import com.unciv.logic.github.GithubAPI
import com.unciv.logic.github.GithubAPI.downloadAndExtract
import com.unciv.models.translations.tr
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.extensions.UncivDateFormat.formatDate
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.enable
import com.unciv.ui.components.extensions.pad
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.KeyCharAndCode
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onChange
import com.unciv.ui.components.widgets.UncivTextField
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.screens.pickerscreens.PickerScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.Log
import com.unciv.utils.launchOnGLThread
import java.io.FileNotFoundException
import java.nio.file.attribute.DosFileAttributes
import java.util.Date
import kotlin.io.path.Path
import kotlin.io.path.readAttributes


abstract class LoadOrSaveScreen(
    fileListHeaderText: String? = null,
    /** Show a search field above the file list, once there are more than [searchMinSaves] files */
    searchable: Boolean = false
) : PickerScreen(disableScroll = true) {

    abstract fun onExistingSaveSelected(saveGameFile: FileHandle)
    abstract fun doubleClickAction(saveGameFile: FileHandle)

    protected var selectedSave: FileHandle? = null
        private set

    private val savesScrollPane = VerticalFileListScrollPane()
    private val searchSavesTextField = UncivTextField("Search saves")
    /** Whether to call [arrangeInFrame] instead of using [rightSideTable] */
    protected val hasFrame = MenuFrame.isFor(this)
    protected val rightSideTable = Table()
    protected val deleteSaveButton = "Delete save".toTextButton(skin.get("negative", TextButton.TextButtonStyle::class.java))
    protected val showAutosavesCheckbox = CheckBox("Show autosaves".tr(), skin)
    protected val errorLabel = "".toLabel(Color.RED, alignment = Align.center)

    companion object : Helpers {
        private const val searchMinSaves = 10
        private const val PANEL_WIDTH = 1140f
        private const val PANEL_HEIGHT = 690f
        internal const val selectSaveFirst = "Select a saved game first"
        internal const val saveToClipboardErrorMessage = "Could not save game to clipboard!"
    }

    init {
        savesScrollPane.emptyText = "No saved games yet"
        savesScrollPane.onChange(::selectExistingSave)
        savesScrollPane.onDoubleClick(::doubleClickAction)

        rightSideTable.defaults().pad(5f, 10f)

        showAutosavesCheckbox.isChecked = UncivGame.Current.settings.showAutosaves
        showAutosavesCheckbox.onChange {
            updateShownSaves(showAutosavesCheckbox.isChecked)
            UncivGame.Current.settings.showAutosaves = showAutosavesCheckbox.isChecked
        }
        val ctrlA = KeyCharAndCode.ctrl('a')
        showAutosavesCheckbox.keyShortcuts.add(ctrlA) { showAutosavesCheckbox.toggle() }
        showAutosavesCheckbox.addTooltip(ctrlA)

        deleteSaveButton.disable(selectSaveFirst)
        deleteSaveButton.onActivation { onDeleteClicked() }
        deleteSaveButton.keyShortcuts.add(KeyCharAndCode.DEL)
        deleteSaveButton.addTooltip(KeyCharAndCode.DEL)

        if (fileListHeaderText != null)
            topTable.add(fileListHeaderText.toLabel()).pad(10f).row()

        updateShownSaves(showAutosavesCheckbox.isChecked)

        // Always-visible scrollbar as position indicator
        savesScrollPane.fadeScrollBars = false
        savesScrollPane.setScrollbarsVisible(true)

        // The pane cell grows to fill the column and the column is top-aligned,
        // so the search field stays put when filtering shrinks the list
        val savesColumn = Table()
        savesColumn.top()
        savesColumn.add(savesScrollPane).grow()
        if (searchable) {
            searchSavesTextField.onChange { savesScrollPane.setNameFilter(searchSavesTextField.text) }
            savesScrollPane.onFilesLoaded = { count ->
                val show = count > searchMinSaves
                val newlyShown = show && !searchSavesTextField.hasParent()
                savesColumn.clear()
                if (show) savesColumn.add(searchSavesTextField).growX().pad(5f).row()
                else if (searchSavesTextField.text.isNotEmpty()) searchSavesTextField.text = ""
                savesColumn.add(savesScrollPane).grow()
                
                if (newlyShown && Gdx.app.type == Application.ApplicationType.Desktop)
                    // Don't set focus on phones since it pops up the keyboard
                    stage.keyboardFocus = searchSavesTextField
            }
        }
        topTable.add(savesColumn).growY()
        topTable.add(rightSideTable)
        topTable.pack()
    }

    /** Saved games at the left, everything about the selected one at the right
     *  @param above Shown at the top of the right side
     *  @param actions What is needed less often */
    protected fun arrangeInFrame(title: String, above: Actor?, actions: List<TextButton>) {
        pickerPane.remove()
        val panel = MenuFrame.createPanel()
        MenuFrame.addTitle(panel, title, searchSavesTextField) { game.popScreen() }
        searchSavesTextField.onChange { savesScrollPane.setNameFilter(searchSavesTextField.text) }
        savesScrollPane.onFilesLoaded = null
        savesScrollPane.setOverscroll(false, false)
        savesScrollPane.setScrollingDisabled(true, false)
        (descriptionLabel.parent as Table).getCell(descriptionLabel).top()
        descriptionLabel.setAlignment(Align.topLeft)
        (savesScrollPane.actor as Table).top()

        val left = Table()
        left.add(savesScrollPane).grow().row()
        left.add(showAutosavesCheckbox).left().pad(8f, 4f, 0f, 0f)

        val right = Table()
        right.top()
        if (above != null) right.add(above).growX().padBottom(12f).row()
        MenuFrame.addHeader(right, "Selected game")
        right.add(descriptionScroll).colspan(2).grow().row()
        right.add(errorLabel).colspan(2).growX().row()
        MenuFrame.addHeader(right, "More")
        val actionsTable = Table()
        actionsTable.defaults().height(32f).growX().uniformX().pad(4f)
        val perRow = if (stage.width < 1250f) 1 else 2 // The texts are long
        for ((index, button) in actions.withIndex()) {
            actionsTable.add(button).minWidth(0f)
            if ((index + 1) % perRow == 0) actionsTable.row()
        }
        if (actions.size % perRow != 0) actionsTable.add()
        right.add(actionsTable).colspan(2).growX()

        val content = Table()
        content.add(left).width(PANEL_WIDTH * 0.45f).growY()
        content.add(ImageGetter.getDot(Hud3D.line)).width(1f).growY().pad(0f, 12f, 0f, 12f)
        content.add(right).minWidth(0f).grow()
        panel.add(content).grow().pad(10f, 14f, 10f, 14f).row()

        rightSideButton.style = MenuFrame.getMainButtonStyle()
        MenuFrame.addButtons(panel, listOf(deleteSaveButton), listOf(closeButton, rightSideButton))

        val table = Table()
        table.setFillParent(true)
        table.add(panel).width(minOf(PANEL_WIDTH, stage.width - 30f)).height(minOf(PANEL_HEIGHT, stage.height - 30f))
        stage.addActor(table)
        table.validate()
        if (Gdx.app.type == Application.ApplicationType.Desktop) stage.scrollFocus = savesScrollPane
    }

    open fun resetWindowState() {
        updateShownSaves(showAutosavesCheckbox.isChecked)
        deleteSaveButton.disable(selectSaveFirst)
        descriptionLabel.setText("")
    }

    private fun onDeleteClicked() {
        if (selectedSave == null) return
        val name = selectedSave!!.name()
        ConfirmPopup(this, "Are you sure you want to delete this save?", "Delete save") {
            val result = try {
                if (game.files.deleteSave(selectedSave!!)) {
                    resetWindowState()
                    "[$name] deleted successfully."
                } else {
                    "Failed to delete [$name]."
                }
            } catch (_: SecurityException) {
                "Insufficient permissions to delete [$name]."
            } catch (_: Throwable) {
                "Failed to delete [$name]."
            }
            descriptionLabel.setText(result.tr())
        }.open()
    }

    private fun updateShownSaves(showAutosaves: Boolean) {
        savesScrollPane.updateSaveGames(game.files, showAutosaves)
    }

    private fun selectExistingSave(saveGameFile: FileHandle) {
        errorLabel.isVisible = false
        deleteSaveButton.enable()

        selectedSave = saveGameFile
        showSaveInfo(saveGameFile)
        rightSideButton.isVisible = true
        onExistingSaveSelected(saveGameFile)
    }

    private fun showSaveInfo(saveGameFile: FileHandle) {
        descriptionLabel.setText(Constants.loading.tr())
        Concurrency.run("LoadMetaData") { // Even loading the game to get its metadata can take a long time on older phones
            val textToSet = try {
                val savedAt = Date(saveGameFile.lastModified())
                val game = game.files.loadGamePreviewFromFile(saveGameFile)
                val playerCivNames = game.civilizations
                    .filter { it.isPlayerCivilization() }.joinToString { it.civName.tr() }
                val mods = if (game.gameParameters.mods.isEmpty()) ""
                    else "\n{Mods:} " + game.gameParameters.mods.joinToString()

                // Format result for textToSet
                "${saveGameFile.name()}\n{Saved at}: ${savedAt.formatDate()}\n" +
                "$playerCivNames, ${game.difficulty.tr()}, ${Fonts.turn}${game.turns}\n" +
                "{Base ruleset:} ${game.gameParameters.baseRuleset}$mods"
            } catch (_: Exception) {
                "Could not load game!"
            }

            launchOnGLThread {
                descriptionLabel.setText(textToSet.tr())
            }
        }
    }

    /** Show appropriate message for an exception and log the severe cases
     *  @return isUserFixable */
    protected fun handleException(ex: Exception, primaryText: String, file: FileHandle? = null): Boolean {
        val (errorText, isUserFixable) = getLoadExceptionMessage(ex, primaryText, file)
        if (!isUserFixable)
            Log.error(primaryText, ex)
        errorLabel.setText(errorText)
        errorLabel.isVisible = true
        return isUserFixable
    }

    interface Helpers {
        /** Gets a translated exception message to show to the user.
         * @param file Optional, used for detection of local read-only files, only relevant for write operations on Windows desktops.
         * @return The first returned value is the message, the second is signifying if the user can likely fix this problem. */
        fun getLoadExceptionMessage(ex: Throwable, primaryText: String = "Could not load game!", file: FileHandle? = null): Pair<String, Boolean> {
            val errorText = StringBuilder(primaryText.tr())
            errorText.appendLine()
            var cause = ex
            while (cause.cause != null && cause is GdxRuntimeException) cause = cause.cause!!

            fun FileHandle.isReadOnly(): Boolean {
                try {
                    val attr = Path(file().absolutePath).readAttributes<DosFileAttributes>()
                    return attr.isReadOnly
                } catch (_: Throwable) { return false }
            }

            val isUserFixable = when (cause) {
                is UncivShowableException -> {
                    errorText.append(ex.localizedMessage)
                    true
                }
                is SerializationException -> {
                    errorText.append("The file data seems to be corrupted.".tr())
                    false
                }
                is FileNotFoundException -> {
                    // This is thrown both for chmod/ACL denials and for writing to a file with the read-only attribute set
                    // On Windows, `message` is already (and illegally) partially localized.
                    val localizedMessage = UncivGame.Current.getSystemErrorMessage(5)
                    val isPermissionDenied = cause.message?.run {
                        contains("Permission denied") || (localizedMessage != null && contains(localizedMessage))
                    } == true
                    if (isPermissionDenied) {
                        if (file != null && file.isReadOnly())
                            errorText.append("The file is marked read-only.".tr())
                        else
                            errorText.append("You do not have sufficient permissions to access the file.".tr())
                    }
                    isPermissionDenied
                }
                else -> {
                    errorText.append("Unhandled problem, [${ex::class.simpleName} ${ex.stackTraceToString()}]".tr())
                    false
                }
            }
            return Pair(errorText.toString(), isUserFixable)
        }

        suspend fun loadMissingMods(missingMods: Iterable<String>, onModDownloaded:(String)->Unit, onCompleted:()->Unit) {
            // Load mod cache to check for repo information before querying GitHub
            val cachedRepos = UncivGame.Current.files.loadModCache().mapNotNull { it.repo }
            val cachedReposByName = cachedRepos.associateBy { it.name }
            
            suspend fun getRepo(repoName: String): GithubAPI.Repo {
                val cachedRepo = cachedReposByName[repoName]
                if (cachedRepo != null) return cachedRepo
                
                val reposFromGithub = Github.tryGetGithubReposWithTopic(1, 10, repoName)
                    ?: throw UncivShowableException("Could not download mod list.")
                return reposFromGithub.items.firstOrNull { it.name.lowercase() == repoName }
                    ?: throw UncivShowableException("Could not find a mod named \"[$repoName]\".")
            }
            
            val exceptions = mutableListOf<String>()
            for (rawModName in missingMods) {
                try {
                    val repoName = rawModName.folderNameToRepoName().lowercase()
                    val repo = getRepo(repoName)
                    repo.downloadAndExtract()
                        ?: throw Exception("Unexpected 404 error") // downloadAndExtract returns null for 404 errors and the like -> display something!
                    onModDownloaded(repo.name)
                } catch (e: Exception) {
                    if (e.message != null) exceptions.add(e.message!!)
                }
            }
            if (exceptions.isNotEmpty()) throw UncivShowableException(exceptions.joinToString("\n"))
            onCompleted()
        }
    }
}
