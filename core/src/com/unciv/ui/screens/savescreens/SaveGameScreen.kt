package com.unciv.ui.screens.savescreens

import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.unciv.ui.screens.worldscreen.hud3d.MenuFrame
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.UncivGame
import com.unciv.logic.GameInfo
import com.unciv.logic.files.PlatformSaverLoader
import com.unciv.logic.files.UncivFiles
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.enableUnless
import com.unciv.ui.components.widgets.UncivTextField
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.enable
import com.unciv.ui.components.extensions.isEnabled
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.KeyCharAndCode
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.popups.ToastPopup
import com.unciv.utils.Concurrency
import com.unciv.utils.Log
import com.unciv.utils.launchOnGLThread


class SaveGameScreen(private val gameInfo: GameInfo) : LoadOrSaveScreen("Current saves") {
    private val gameNameTextField = UncivTextField(nameFieldLabelText)

    companion object : Helpers {
        const val nameFieldLabelText = "Saved game name"
        const val saveButtonText = "Save game"
        const val savingText = "Saving..."
        const val saveToCustomText = "Save to custom location"
    }

    init {
        errorLabel.isVisible = false
        errorLabel.wrap = true

        setDefaultCloseAction()

        initGameNameField()
        if (hasFrame) {
            val nameTable = Table()
            MenuFrame.addHeader(nameTable, nameFieldLabelText)
            nameTable.add(gameNameTextField).colspan(2).growX().height(34f).pad(4f, 6f, 0f, 8f)
            arrangeInFrame(saveButtonText, nameTable, listOf(getCopyButton(), getSaveToCustomLocationButton()))
            stage.keyboardFocus = gameNameTextField
        } else rightSideTable.initRightSideTable()

        rightSideButton.setText(saveButtonText.tr())
        rightSideButton.onActivation {
            val saveGameFile = game.files.getSave(gameNameTextField.text)
            if (saveGameFile.exists())
                doubleClickAction(saveGameFile)
            else saveGame(saveGameFile)
        }
        rightSideButton.keyShortcuts.add(KeyCharAndCode.RETURN)
        rightSideButton.enable()
    }

    private fun Table.initRightSideTable() {
        add(nameFieldLabelText.toLabel()).row()
        add(gameNameTextField).width(300f).row()
        add(getCopyButton()).row()
        add(getSaveToCustomLocationButton()).row()
        add(errorLabel).width(stage.width / 2).center().row()
        row() // For uniformity with LoadScreen which has a load missing mods button here
        add(deleteSaveButton).row()
        add(showAutosavesCheckbox).row()
    }

    private fun getCopyButton(): TextButton {
        val copyJsonButton = "Copy to clipboard".toTextButton()
        copyJsonButton.onActivation(::copyToClipboardHandler)
        val ctrlC = KeyCharAndCode.ctrl('c')
        copyJsonButton.keyShortcuts.add(ctrlC)
        copyJsonButton.addTooltip(ctrlC)
        return copyJsonButton
    }

    private fun initGameNameField() {
        gameNameTextField.textFieldFilter = UncivFiles.fileNameTextFieldFilter()
        gameNameTextField.setTextFieldListener { textField, _ -> enableSaveButton(textField.text) }
        val defaultSaveName = "[${gameInfo.currentPlayer}] - [${gameInfo.turns}] turns".tr(hideIcons = true)
        gameNameTextField.text = defaultSaveName
        gameNameTextField.setSelection(0, defaultSaveName.length)
    }

    private fun enableSaveButton(text: String) {
        rightSideButton.enableUnless(when {
            UncivFiles.isValidFileName(text) -> null
            text.isBlank() -> "Enter a name first"
            else -> "The name can't start or end with a space"
        })
    }

    private fun copyToClipboardHandler() {
        Concurrency.run("Copy game to clipboard") {
            // the Gzip rarely leads to ANRs
            try {
                Gdx.app.clipboard.contents = UncivFiles.gameInfoToString(gameInfo, forceZip = true)
                launchOnGLThread {
                    ToastPopup("Current game copied to clipboard!", this@SaveGameScreen)
                }
            } catch (ex: Throwable) {
                Log.error(saveToClipboardErrorMessage, ex)
                launchOnGLThread {
                    ToastPopup(saveToClipboardErrorMessage, this@SaveGameScreen)
                }
            }
        }
    }

    private fun getSaveToCustomLocationButton(): TextButton {
        val saveToCustomLocation = saveToCustomText.toTextButton()
        saveToCustomLocation.onClick {
            saveToCustomLocation.setText(savingText.tr())
            saveToCustomLocation.disable()
            errorLabel.isVisible = false
            Concurrency.runOnNonDaemonThreadPool(saveToCustomText) {

                game.files.saveGameToCustomLocation(gameInfo, gameNameTextField.text,
                    {
                        game.popScreen()
                    },
                    {
                        if (it !is PlatformSaverLoader.Cancelled) {
                            handleException(it, "Could not save game to custom location!")
                        }
                        saveToCustomLocation.setText(saveToCustomText.tr())
                        saveToCustomLocation.enable()
                    }
                )
            }
        }
        return saveToCustomLocation
    }

    private fun saveGame(saveGameFile: FileHandle) {
        rightSideButton.setText(savingText.tr())
        errorLabel.isVisible = false
        Concurrency.runOnNonDaemonThreadPool("SaveGame") {
            game.files.saveGame(gameInfo, saveGameFile) { exception ->
                launchOnGLThread {
                    if (exception != null) {
                        handleException(exception, "Could not save game!", game.files.getSave(gameNameTextField.text))
                        rightSideButton.setText(saveButtonText.tr())
                    }
                    else UncivGame.Current.popScreen()
                }
            }
        }
    }

    override fun onExistingSaveSelected(saveGameFile: FileHandle) {
        gameNameTextField.text = saveGameFile.name()
    }

    override fun doubleClickAction(saveGameFile: FileHandle) {
        ConfirmPopup(
            this,
            "Overwrite existing file?",
            "Overwrite",
        ) { saveGame(saveGameFile) }.open()
    }

}
