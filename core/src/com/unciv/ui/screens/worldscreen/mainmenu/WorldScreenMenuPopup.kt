package com.unciv.ui.screens.worldscreen.mainmenu

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.ui.Cell
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.onLongPress
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.savescreens.LoadGameScreen
import com.unciv.ui.screens.victoryscreen.VictoryScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.unciv.ui.screens.worldscreen.hud3d.MenuFrame

/** The in-game menu called from the "Hamburger" button top-left
 *
 *  Popup automatically opens as soon as it's initialized
 */
class WorldScreenMenuPopup(
    val worldScreen: WorldScreen,
    expertMode: Boolean = false
) : Popup(worldScreen, scrollable = Scrollability.All) {
    private val gameInfo = worldScreen.gameInfo

    private class Entry(val text: String, val binding: KeyboardBinding = KeyboardBinding.None, val onLongPress: (() -> Unit)? = null, val action: () -> Unit)

    init {
        worldScreen.autoPlay.stopAutoPlay()
        defaults().fillX()

        val groups = getEntries(expertMode).filter { it.isNotEmpty() }
        if (Hud3D.isActive) addInOneColumn(groups) else addInColumns(groups.flatten())
        pack()

        open(force = true)
    }

    /** What is needed most comes first, what ends the game last */
    private fun getEntries(expertMode: Boolean): List<List<Entry>> {
        val showSave = !gameInfo.gameParameters.isOnlineMultiplayer
        val game = worldScreen.game
        return listOf(
            listOfNotNull(
                if (!showSave) null else Entry("Save game", KeyboardBinding.SaveGame) { worldScreen.openSaveGameScreen() },
                Entry("Load game", KeyboardBinding.LoadGame) { game.pushScreen { LoadGameScreen() } },
                Entry("Options", KeyboardBinding.Options, onLongPress = { worldScreen.openOptionsPopup(withDebug = true) }) {
                    worldScreen.openOptionsPopup()
                },
            ),
            listOfNotNull(
                Entry("Civilopedia", KeyboardBinding.Civilopedia) { worldScreen.openCivilopedia() },
                Entry("Victory status", KeyboardBinding.VictoryScreen) { game.pushScreen { VictoryScreen(worldScreen) } },
                if (!game.musicController.isMusicAvailable()) null
                else Entry("Music", KeyboardBinding.MusicPlayer) { WorldScreenMusicPopup(worldScreen).open(force = true) },
                if (!showSave || !expertMode) null
                else Entry("Developer Console", KeyboardBinding.DeveloperConsole) { worldScreen.openDeveloperConsole() },
            ),
            listOf(
                Entry("Start new game", KeyboardBinding.NewGame) { worldScreen.openNewGameScreen() },
                Entry("Main menu") { game.goToMainMenu() },
                Entry(EXIT) { Gdx.app.exit() },
            ),
        )
    }

    private fun addEntry(entry: Entry): Cell<TextButton> {
        val style = if (entry.text == EXIT) BaseScreen.skin.get("negative", TextButtonStyle::class.java) else null
        val cell = addButton(entry.text, entry.binding, style) {
            close()
            entry.action()
        }
        if (entry.onLongPress != null) cell.actor.onLongPress {
            close()
            entry.onLongPress.invoke()
        }
        return cell
    }

    private fun addInOneColumn(groups: List<List<Entry>>) {
        val civ = worldScreen.viewingCiv
        val title = Table()
        title.add(ImageGetter.getNationPortrait(civ.nation, 40f)).padRight(12f)
        val texts = Table()
        texts.add(civ.civName.toLabel(Hud3D.brightGold, 22, hideIcons = true)).left().row()
        val details = listOf("${Fonts.turn}${gameInfo.turns.tr()}", gameInfo.difficulty.tr(), gameInfo.gameParameters.speed.tr(hideIcons = true)).joinToString("  ·  ")
        texts.add(details.toLabel(MenuFrame.secondaryText, 15)).left()
        title.add(texts).expandX().left()
        add(title).padBottom(12f).row()

        addCloseButton("Resume", style = MenuFrame.getMainButtonStyle()).size(BUTTON_WIDTH, 40f).row()
        for (group in groups) {
            addSeparator(Hud3D.line, height = 1f).pad(6f, 0f, 6f, 0f)
            for (entry in group) addEntry(entry).size(BUTTON_WIDTH, 34f).pad(3f, 5f, 3f, 5f).row()
        }
    }

    private fun addInColumns(entries: List<Entry>) {
        val emptyPrefHeight = this.prefHeight
        val firstCell = addEntry(entries.first())
        val singleColumn = worldScreen.isCrampedPortrait() ||
            2 * prefWidth > maxPopupWidth ||  // Very coarse: Assume width of the first one is representative
            (entries.size + 1) * (prefHeight - emptyPrefHeight) + emptyPrefHeight < maxPopupHeight
        fun Cell<*>.nextColumn() {
            if (!singleColumn && column == 0) return
            row()
        }
        firstCell.nextColumn()
        for (entry in entries.drop(1)) addEntry(entry).nextColumn()
        addCloseButton().run { colspan(if (singleColumn || column == 1) 1 else 2) }
    }

    private companion object {
        const val EXIT = "Exit"
        const val BUTTON_WIDTH = 270f
    }
}
