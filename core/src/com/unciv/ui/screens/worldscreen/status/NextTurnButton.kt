package com.unciv.ui.screens.worldscreen.status

import com.unciv.ui.components.extensions.setFontSize
import com.badlogic.gdx.graphics.Color
import com.unciv.GUI
import com.unciv.ui.components.extensions.enableUnless
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.badlogic.gdx.scenes.scene2d.ui.Cell
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.unciv.logic.civilization.managers.TurnManager
import com.unciv.models.translations.tr
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.UncivTooltip.Companion.removeTooltips
import com.unciv.ui.components.extensions.isEnabled
import com.unciv.ui.components.extensions.setSize
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.images.IconTextButton
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.AnimatedMenuPopup.Companion.addContextMenu
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.status.NextTurnAction.Default
import com.unciv.utils.Concurrency
import yairm210.purity.annotations.Readonly

class NextTurnButton(
    private val worldScreen: WorldScreen
) : IconTextButton("", null, if (Hud3D.isActive) 22 else 30) {
    private var nextTurnAction = Default
    private val unitsDueLabel = Label("", BaseScreen.skin)
    private val unitsDueCell: Cell<Label>

    init {
        pad(15f)
        if (Hud3D.isActive) {
            style = Hud3D.getNextTurnButtonStyle()
            pad(10f, 18f, 10f, 18f)
            unitsDueLabel.setFontSize(16)
            unitsDueLabel.color = Hud3D.ivory
        }
        onActivation { nextTurnAction.action(worldScreen) }
        addContextMenu { NextTurnMenu(stage, this, worldScreen) }
        keyShortcuts.add(KeyboardBinding.NextTurn)
        keyShortcuts.add(KeyboardBinding.NextTurnAlternate)
        labelCell.row()
        unitsDueCell = add(unitsDueLabel).padTop(if (Hud3D.isActive) 1f else 6f).colspan(2).center()
    }

    /** Why this is disabled, `null` if it isn't */
    internal var problem: String? = null
        private set

    fun update() {
        nextTurnAction = getNextTurnAction(worldScreen)
        updateButton(nextTurnAction)
        val autoPlay = worldScreen.autoPlay
        if (autoPlay.shouldContinueAutoPlaying() && worldScreen.isPlayersTurn
            && !worldScreen.waitingForAutosave && !worldScreen.isNextTurnUpdateRunning()) {
            autoPlay.runAutoPlayJobInNewThread("MultiturnAutoPlay", worldScreen, false) {
                TurnManager(worldScreen.selectedGameView.civView.getCiv()).automateTurn()
                Concurrency.runOnGLThread { worldScreen.nextTurn() }
                autoPlay.endTurnMultiturnAutoPlay()
            }
        }

        problem = when {
            nextTurnAction.getText(worldScreen) == "AutoPlay" -> null
            worldScreen.isNextTurnUpdateRunning() -> "The next turn is being prepared"
            !worldScreen.isPlayersTurn && !worldScreen.failedUpload -> GUI.notYourTurn
            worldScreen.waitingForAutosave -> "The game is being saved"
            else -> null
        }
        enableUnless(problem)
        if (problem == null) {
            addTooltip(KeyboardBinding.NextTurn)
        } else {
            removeTooltips()
        }

        worldScreen.smallUnitButton.update()
    }

    internal fun updateButton(nextTurnAction: NextTurnAction) {
        label.setText(nextTurnAction.getText(worldScreen).tr())
        val color = when {
            !Hud3D.isActive -> nextTurnAction.color
            // Gray would look as if it was disabled
            nextTurnAction.color == Color.LIGHT_GRAY -> Hud3D.ivory
            else -> Hud3D.soften(nextTurnAction.color)
        }
        label.color = color
        if (nextTurnAction.icon != null && ImageGetter.imageExists(nextTurnAction.icon!!))
            iconCell.setActor(ImageGetter.getImage(nextTurnAction.icon).apply {
                setSize(if (Hud3D.isActive) 24f else 30f)
                this.color = color
            })
        else
            iconCell.clearActor()

        nextTurnAction.getSubText(worldScreen)?.let {
            unitsDueLabel.setText(it.tr())
            unitsDueCell.setActor(unitsDueLabel)
        } ?: unitsDueCell.clearActor()

        pack()
        if (!Hud3D.isActive) return
        // Steady size, as this is right where the pointer rests
        setSize(width.coerceAtLeast(Hud3D.nextTurnButtonWidth), height.coerceAtLeast(Hud3D.nextTurnButtonHeight))
    }

    override fun getPrefWidth() = if (Hud3D.isActive) super.getPrefWidth().coerceAtLeast(Hud3D.nextTurnButtonWidth) else super.getPrefWidth()
    override fun getPrefHeight() = if (Hud3D.isActive) super.getPrefHeight().coerceAtLeast(Hud3D.nextTurnButtonHeight) else super.getPrefHeight()

    private fun getNextTurnAction(worldScreen: WorldScreen) =
        // Guaranteed to return a non-null NextTurnAction because the last isChoice always returns true
        NextTurnAction.entries.first { it.isChoice(worldScreen) }

    @Readonly fun isNextUnitAction(): Boolean = nextTurnAction == NextTurnAction.NextUnit

}
