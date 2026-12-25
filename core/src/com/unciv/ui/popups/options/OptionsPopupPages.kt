package com.unciv.ui.popups.options

import com.badlogic.gdx.Gdx
import com.unciv.UncivGame
import com.unciv.models.metadata.BaseRuleset
import com.unciv.models.ruleset.RulesetCache
import com.unciv.ui.components.extensions.areSecretKeysPressed
import com.unciv.ui.images.ImageGetter

/** @property isSearchable Whether it has [rows][OptionRow] to be found */
enum class OptionsPopupPages(
    val label: String,
    internal val iconPath: String,
    internal val explanation: String,
    internal val isSearchable: Boolean = true,
    internal val getContent: OptionsPopup.() -> OptionsPopupTab
) {
    Gameplay("Game", "OtherIcons/Options", "How turns, units, trades and saves work.", getContent = { GameplayTab(this) }),
    Automation("Automation", "OtherIcons/NationSwap", "What cities and units do without being told.", getContent = { AutomationTab(this) }),
    Display("Graphics", "UnitPromotionIcons/Scouting", "The window, the map and how smooth it all runs.", getContent = { GraphicsTab(this) }),
    Interface("Interface", "OtherIcons/MenuIcon", "The size of everything, and what is shown on top of the map.", getContent = { InterfaceTab(this) }),
    Keys("Controls", "OtherIcons/Keyboard", "Mouse, touch and keys.", getContent = { ControlsTab(this) }),
    Sound("Sound", "OtherIcons/Speaker", "How loud everything is.", getContent = { SoundTab(this) }),
    Language("Language", "FlagIcons/", "The language of the game. Texts that have not been translated yet are shown in English.", false, { LanguageTab(this) }) {
        override fun getIcon(language: String) =
            if (ImageGetter.imageExists(iconPath + language)) ImageGetter.getImage(iconPath + language)
            else ImageGetter.getImage("OtherIcons/ExclamationMark")
    },
    Multiplayer("Multiplayer", "OtherIcons/Multiplayer", "Games against others over the internet.", getContent = { MultiplayerTab(this) }) {
        override fun visible(withDebug: Boolean) = UncivGame.Current.supportsOnlineMultiplayer
    },
    Advanced("Other", "OtherIcons/Settings", "About the game, and tools for those who make mods or translations.", getContent = { OtherTab(this) }),
    ModCheck("Locate mod errors", "OtherIcons/Mods", "Checks all installed mods for mistakes.", false, { ModCheckTab(this) }) {
        override fun visible(withDebug: Boolean) = RulesetCache.size > BaseRuleset.entries.size
    },
    Debug("Debug", "OtherIcons/SecretOptions", "For testing. These can ruin a game.", false, { DebugTab(this) }) {
        override fun visible(withDebug: Boolean) = withDebug || Gdx.input.areSecretKeysPressed()
    },
    ;

    internal open fun visible(withDebug: Boolean) = true
    internal open fun getIcon(language: String) =
        if (iconPath.endsWith(".png")) ImageGetter.getExternalImage(iconPath)
        else ImageGetter.getImage(iconPath)
}
