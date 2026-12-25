package com.unciv.ui.screens.worldscreen.status

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.widgets.AutoScrollPane
import com.unciv.ui.popups.AnimatedMenuPopup
import com.unciv.ui.screens.cityscreen.CityScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import kotlin.math.min

/**
 * Unified Turn Checklist & Next-Turn menu driven directly by [NextTurnAction] and [TurnDecisionSummary].
 * Lists all pending decisions in a scrollable checklist so the player can jump straight to any of them,
 * offers quick access to the viewer-safe Turn Recap, and revalidates mandatory blockers at activation time.
 */
class NextTurnMenu(
    stage: Stage,
    nextTurnButton: NextTurnButton,
    private val worldScreen: WorldScreen
) : AnimatedMenuPopup(stage, nextTurnButton) {

    init {
        // We need to activate the end turn button again after the menu closes
        afterCloseCallback = { worldScreen.shouldUpdate = true }
    }

    override fun createContentTable(): Table {
        val table = super.createContentTable()!!
        worldScreen.pruneInvalidTradeRequests()

        // While AutoPlay is running, only allow stopping AutoPlay — never offer manual turn advancement
        if (worldScreen.autoPlay.isAutoPlaying()) {
            table.add(getButton(NextTurnAction.AutoPlay.getText(worldScreen), KeyboardBinding.None) {
                NextTurnAction.AutoPlay.action(worldScreen)
            }).growX().row()
            return table
        }

        val pendingDecisions = NextTurnAction.getPendingDecisions(worldScreen)
        val mandatoryBlocker = NextTurnAction.getMandatoryBlocker(worldScreen)

        if (pendingDecisions.isNotEmpty()) {
            table.add("Pending decisions".toLabel(
                fontColor = if (Hud3D.isActive) Hud3D.gold else Color.GOLD,
                fontSize = 15
            )).left().pad(4f, 8f, 2f, 8f).row()

            val listTable = Table()
            for (decision in pendingDecisions) {
                if (decision == NextTurnAction.PickConstruction) {
                    val idleCities = NextTurnAction.getCitiesWithNoProductionSet(worldScreen)
                    for (city in idleCities) {
                        listTable.add(getButton(
                            "${decision.getText(worldScreen).tr()}: ${city.name.tr()}",
                            KeyboardBinding.None
                        ) {
                            worldScreen.game.pushScreen { CityScreen(city) }
                        }).growX().row()
                    }
                    continue
                }

                val subText = decision.getSubText(worldScreen)
                val labelText = if (subText != null) {
                    "${decision.getText(worldScreen).tr()} (${subText.tr()})"
                } else {
                    decision.getText(worldScreen)
                }
                val binding = if (decision == NextTurnAction.MoveAutomatedUnits)
                    KeyboardBinding.NextTurnMenuMoveAutomatedUnits
                else KeyboardBinding.None

                listTable.add(getButton(labelText, binding) {
                    decision.action(worldScreen)
                }).growX().row()
            }

            listTable.pack()
            val maxChecklistHeight = min(320f, stage.height * 0.55f)
            if (listTable.prefHeight > maxChecklistHeight) {
                val scroll = AutoScrollPane(listTable).apply {
                    setScrollingDisabled(true, false)
                    setOverscroll(false, false)
                }
                table.add(scroll).height(maxChecklistHeight).growX().row()
            } else {
                table.add(listTable).growX().row()
            }
            table.addSeparator(if (Hud3D.isActive) Hud3D.line else Color.GRAY)
        }

        if (worldScreen.turnRecapEntries.isNotEmpty()) {
            table.add(getButton("Turn recap", KeyboardBinding.None) {
                worldScreen.turnRecapTable.reopen()
            }).growX().row()
        }

        val endText = mandatoryBlocker?.getText(worldScreen) ?: "Next turn"
        table.add(getButton(endText, KeyboardBinding.NextTurnMenuNextTurn) {
            // Re-evaluate mandatory blockers and turn-advancement guards fresh at activation time
            worldScreen.tryAdvanceTurn()
        }).growX().row()
        return table
    }
}
