package com.unciv.ui.popups.options

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.unciv.Constants
import com.unciv.logic.files.IMediaFinder.LabeledSounds
import com.unciv.logic.multiplayer.Multiplayer
import com.unciv.logic.multiplayer.storage.AuthStatus
import com.unciv.logic.multiplayer.storage.FileStorageRateLimitReached
import com.unciv.logic.multiplayer.storage.MultiplayerAuthException
import com.unciv.models.translations.tr
import com.unciv.ui.audio.SoundPlayer
import com.unciv.ui.components.extensions.isEnabled
import com.unciv.ui.components.extensions.setFontColor
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onChange
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.UncivTextField
import com.unciv.ui.popups.AuthPopup
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.options.MultiplayerSelectBoxHelpers.RefreshSelectOptions
import com.unciv.utils.Concurrency
import com.unciv.utils.isUUID
import com.unciv.utils.launchOnGLThread
import java.net.URI
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.map

internal class MultiplayerTab(
    optionsPopup: OptionsPopup
) : OptionsPopupTab(optionsPopup), MultiplayerSelectBoxHelpers {
    private val mpSettings by settings::multiplayer
    private val mpDefaults get() = defaultSettings.multiplayer
    private val mpServer by game.onlineMultiplayer::multiplayerServer

    override fun lateInitialize() {
        addHeader("Updates")
        addCheckbox(
            "Enable multiplayer status button in singleplayer games",
            mpSettings::statusButtonInSinglePlayer,
            "Shows from any game whether it is your turn in another one.", mpDefaults.statusButtonInSinglePlayer, updateWorld = true
        )

        val curRefreshSelect = RefreshSelectOptions(
            mpSettings::currentGameRefreshDelay,
            createRefreshOptions(ChronoUnit.SECONDS, 3, 5),
            createRefreshOptions(ChronoUnit.SECONDS, 10, 20, 30, 60)
        )
        curRefreshSelect.selectBox = addSelectBox("Check the current game", curRefreshSelect::value, curRefreshSelect.getItems(),
            "How often to look for changes in the game you are playing. With your own server it can be more often.")

        val allRefreshSelect = RefreshSelectOptions(
            mpSettings::allGameRefreshDelay,
            createRefreshOptions(ChronoUnit.SECONDS, 15, 30),
            createRefreshOptions(ChronoUnit.MINUTES, 1, 2, 5, 15)
        )
        allRefreshSelect.selectBox = addSelectBox("Check all other games", allRefreshSelect::value, allRefreshSelect.getItems(),
            "How often to look for changes in all your games.")

        val turnCheckerSelect = addTurnCheckerOptions()

        val labeledSounds = LabeledSounds() // This is a cache but only used until the SelectBoxes are filled
        fun soundsProvider() = synchronized(labeledSounds) {
            labeledSounds.getLabeledSounds().asFlow().map { MultiplayerSelectBoxHelpers.UncivSoundLabeled(it) }
        }
        val currentSoundProxy = MultiplayerSelectBoxHelpers.UncivSoundProxy(mpSettings::currentGameTurnNotificationSound)
        val otherSoundProxy = MultiplayerSelectBoxHelpers.UncivSoundProxy(mpSettings::otherGameTurnNotificationSound)
        addHeader("Sounds")
        addAsyncSelectBox("Your turn in the current game", currentSoundProxy::value, ::soundsProvider,
            "Sound notification for when it's your turn in your currently open game:") {
            SoundPlayer.play(it.value)
        }
        addAsyncSelectBox("Your turn in another game", otherSoundProxy::value, ::soundsProvider,
            "Sound notification for when it's your turn in any other game:") {
            SoundPlayer.play(it.value)
        }

        addHeader("Server")
        addMultiplayerServerOptions(listOfNotNull(curRefreshSelect, allRefreshSelect, turnCheckerSelect))

        addHeader("Account")
        addSetUserId()

        super.lateInitialize()
    }

    private fun addMultiplayerServerOptions(toUpdate: Iterable<RefreshSelectOptions>) {
        val connectionToServerButton = "Check connection".toTextButton()

        val textToShowForOnlineMultiplayerAddress = if (Multiplayer.usesCustomServer()) {
            mpSettings.getServer()
        } else {
            "https://"
        }
        val multiplayerServerTextField = UncivTextField("Server address", textToShowForOnlineMultiplayerAddress)
        multiplayerServerTextField.setTextFieldFilter { _, c -> c !in " \r\n\t\\" }
        multiplayerServerTextField.programmaticChangeEvents = true
        val serverIpTable = Table()

        serverIpTable.add("Server address".toLabel().onClick {
            multiplayerServerTextField.text = Gdx.app.clipboard.contents
        }).colspan(2).left().padBottom(4f).row()

        val errorTextField = "".toLabel(Color.RED)
        errorTextField.isVisible = false

        serverIpTable.add(errorTextField).colspan(2).row()

        multiplayerServerTextField.onChange {
            fixTextFieldUrlOnType(multiplayerServerTextField)

        try {
            // we can't trim on 'fixTextFieldUrlOnType' for reasons
            val uri = URI(multiplayerServerTextField.text.trimEnd('/'))
            if (uri.scheme != "http" && uri.scheme != "https") {
                throw Error("URL must start with http:// or https://".tr())
            }

                // URL has stricter validation than URI
                settings.multiplayer.setServer(uri.toURL().toString())
                errorTextField.isVisible = false
                multiplayerServerTextField.color = Color.GREEN
            } catch (ex: Throwable) {
                errorTextField.setText(ex.message)
                errorTextField.isVisible = true
                multiplayerServerTextField.color = Color.RED
            }

            val isCustomServer = Multiplayer.usesCustomServer()
            connectionToServerButton.isEnabled = isCustomServer

            for (refreshSelect in toUpdate) refreshSelect.update(isCustomServer)
        }

        serverIpTable.add(multiplayerServerTextField)
            .padRight(Constants.defaultFontSize.toFloat()).growX()

        serverIpTable.add(connectionToServerButton.onClick {
            val popup = Popup(optionsPopup.stageToShowOn).apply {
                addGoodSizedLabel("Awaiting response...").row()
                open(true)
            }

            successfullyConnectedToServer { connectionSuccess, authSuccess ->
                if (authSuccess == false) {
                    popup.close()
                    AuthPopup(optionsPopup.stageToShowOn) { success ->
                        popup.apply {
                            reuseWith(if (success) "Success!" else "Failed!", true)
                            open(true)
                        }
                    }.open(true)
                } else if (connectionSuccess) {
                    if (authSuccess == true) popup.reuseWith("Success!", true)
                    else popup.reuseWith("Auth rejected for unknown reasons, please try again.", true)
                } else {
                    popup.reuseWith("Failed!", true)
                }
    
                if (connectionSuccess) {
                    // because multiplayer server url can get autopatched during isAilve test
                    multiplayerServerTextField.text = settings.multiplayer.getServer()
                }
            }
        }).row()

        if (mpServer.getFeatureSet().authVersion > 0) {
            val passwordTextField = UncivTextField(
                "Password", mpSettings.getCurrentServerPassword().orEmpty()
            )
            passwordTextField.isPasswordMode = true
            val setPasswordButton = "Set password".toTextButton()

            serverIpTable.add("Set password".toLabel()).left().padTop(16f).colspan(2).row()
            serverIpTable.add(passwordTextField).colspan(2).growX().padBottom(8f).row()

            // initially assume no password
            val authStatusLabel = "Set a password to secure your userId".toLabel()

            val password = mpSettings.getCurrentServerPassword()
            if (password != null) {
                authStatusLabel.setText("Validating your authentication status...".tr())
                Concurrency.run {
                    val userId = mpSettings.getUserId()
                    val authStatus = mpServer.fileStorage()
                        .checkAuthStatus(userId, password)

                    val newAuthStatusText = when (authStatus) {
                        AuthStatus.UNAUTHORIZED -> "Your current password was rejected from the server"
                        AuthStatus.UNREGISTERED -> "You userId is unregistered! Set password to secure your userId"
                        AuthStatus.VERIFIED -> "Your current password has been succesfully verified"
                        AuthStatus.UNKNOWN -> "Your authentication status could not be determined"
                    }

                    Concurrency.runOnGLThread {
                        authStatusLabel.setText(newAuthStatusText.tr())
                    }
                }
            }

            val passwordStatusTable = Table().apply {
                add(authStatusLabel)
                add(setPasswordButton.onClick {
                    setPassword(passwordTextField.text, optionsPopup)
                }).padLeft(16f)
            }

            serverIpTable.add(passwordStatusTable).colspan(2).row()
        }

        add(serverIpTable).colspan(2).growX().pad(4f, 20f, 4f, 8f).row()
    }

    private fun addSetUserId() {
        val idSetLabel = "".toLabel()
        val takeUserIdFromClipboardButton = "Paste".toTextButton().onClick {
            val clipboardContents = Gdx.app.clipboard.contents?.trim()
            if (clipboardContents != null && clipboardContents.isUUID()) {
                ConfirmPopup(
                    optionsPopup.stageToShowOn,
                    "Doing this will reset your current user ID to the clipboard contents - are you sure?",
                    "Take user ID from clipboard"
                ) {
                    settings.multiplayer.setUserId(clipboardContents)
                    idSetLabel.setFontColor(Color.WHITE).setText("ID successfully set!".tr())
                }.open(true)
                idSetLabel.isVisible = true
            } else {
                idSetLabel.isVisible = true
                idSetLabel.setFontColor(Color.RED).setText("Invalid ID!".tr())
            }
        }
        addControl("User ID", takeUserIdFromClipboardButton,
            "It tells the server who you are. To play the same games on another device, copy it there from the multiplayer screen and take it over here.")
        add(idSetLabel).colspan(2).row()
    }

    private fun addTurnCheckerOptions(): RefreshSelectOptions? {
        // at the moment the notification service only exists on Android
        if (Gdx.app.type != Application.ApplicationType.Android) return null

        addCheckbox("Enable out-of-game turn notifications", mpSettings::turnCheckerEnabled,
            "Tells you when it is your turn while the game is closed.", mpDefaults.turnCheckerEnabled) {
            reopenOptions(force = true)
        }

        if (!mpSettings.turnCheckerEnabled) return null

        val turnCheckerSelect = RefreshSelectOptions(
            mpSettings::turnCheckerDelay,
            createRefreshOptions(ChronoUnit.SECONDS, 30),
            createRefreshOptions(ChronoUnit.MINUTES, 1, 2, 5, 15)
        )
        turnCheckerSelect.selectBox = addSelectBox("Out-of-game, update status of all games every:", turnCheckerSelect::value, turnCheckerSelect.getItems())

        addCheckbox("Show persistent notification for turn notifier service", mpSettings::turnCheckerPersistentNotificationEnabled)

        return turnCheckerSelect
    }

    private fun successfullyConnectedToServer(action: (Boolean, Boolean?) -> Unit) {
        Concurrency.run("TestIsAlive") {
            try {
                val connectionSuccess = mpServer.checkServerStatus()
                var authSuccess: Boolean? = null
                if (connectionSuccess) {
                    try {
                        authSuccess = mpServer.authenticate(null)
                    } catch (_: MultiplayerAuthException) {
                        authSuccess = false
                    } catch (_: Throwable) {
                        // We ignore the exception here, because we handle the failed auth onGLThread
                    }
                }
                launchOnGLThread {
                    action(connectionSuccess, authSuccess)
                }
            } catch (_: Exception) {
                launchOnGLThread {
                    action(false, false)
                }
            }
        }
    }

    private fun setPassword(password: String, optionsPopup: OptionsPopup) {
        if (password.isBlank())
            return

        val popup = Popup(optionsPopup.stageToShowOn).apply {
            addGoodSizedLabel("Awaiting response...").row()
            open(true)
        }

        if (password.length < 6) {
            popup.reuseWith("Password must be at least 6 characters long", true)
            return
        }

        if (mpServer.getFeatureSet().authVersion == 0) {
            popup.reuseWith("This server does not support authentication", true)
            return
        }

        successfullySetPassword(password) { success, ex ->
            if (success) {
                popup.reuseWith(
                    "Password set successfully for server [${mpSettings.getServer()}]",
                    true
                )
            } else {
                if (ex is MultiplayerAuthException) {
                    AuthPopup(optionsPopup.stageToShowOn) { authSuccess ->
                        // If auth was successful, try to set password again
                        if (authSuccess) {
                            popup.close()
                            setPassword(password, optionsPopup)
                        } else {
                            popup.reuseWith("Failed to set password!", true)
                        }
                    }.open(true)
                    return@successfullySetPassword
                }

                val message = when (ex) {
                    is FileStorageRateLimitReached -> "Server limit reached! Please wait for [${ex.limitRemainingSeconds}] seconds"
                    else -> "Failed to set password!"
                }

                popup.reuseWith(message, true)
            }
        }
    }

    private fun successfullySetPassword(password: String, action: (Boolean, Exception?) -> Unit) {
        Concurrency.run("SetPassword") {
            try {
                val setSuccess = mpServer.setPassword(password)
                launchOnGLThread {
                    action(setSuccess, null)
                }
            } catch (ex: Exception) {
                launchOnGLThread {
                    action(false, ex)
                }
            }
        }
    }

    private fun fixTextFieldUrlOnType(textField: TextField) {
        var text: String = textField.text
        var cursor: Int = minOf(textField.cursorPosition, text.length)

        val textBeforeCursor: String = text.substring(0, cursor)

        // replace multiple slash with a single one, except when it's a ://
        val multipleSlashes = Regex("(?<!:)/{2,}")
        text = multipleSlashes.replace(text, "/")

        // calculate updated cursor
        cursor = multipleSlashes.replace(textBeforeCursor, "/").length

        // update TextField
        if (text != textField.text) {
            textField.text = text
            textField.cursorPosition = cursor
        }
    }
}
