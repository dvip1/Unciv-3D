package com.unciv.ui.screens.worldscreen.hud3d

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.models.UncivSound
import com.unciv.models.translations.tr
import com.unciv.ui.audio.SoundPlayer
import com.unciv.ui.components.SmallButtonStyle
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.setFontSize
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.pickerscreens.PromotionPickerScreen
import com.unciv.ui.screens.pickerscreens.PromotionTree
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.view.MapUnitView
import com.unciv.view.hasMovement

/**
 * Compact contextual promotion drawer beside the 3D map showing immediately pickable promotions,
 * with a 1-click toggle to the full [PromotionPickerScreen] tree for planning or modded trees.
 */
class PromotionDrawer(
    worldScreen: WorldScreen,
    private val unit: MapUnitView
) : ContextualDrawer(worldScreen, "Promote", preferredWidth = 390f) {

    init {
        rebuild()
        val fullTreeBtn = "Full promotion tree".toTextButton(SmallButtonStyle()).apply {
            onClick {
                closeDrawer()
                worldScreen.game.pushScreen { PromotionPickerScreen(unit) }
            }
        }
        setFooterButtons(left = listOf(fullTreeBtn))
    }

    private fun canPromoteNow(): Boolean =
        worldScreen.canChangeState &&
            !unit.hasDisappeared() &&
            unit.civ() == worldScreen.selectedGameView.civView &&
            unit.canBePromoted() &&
            unit.hasMovement() &&
            unit.attacksThisTurn == 0

    override fun isStillValid(): Boolean = canPromoteNow()

    private fun plainLabel(alreadyTranslated: String, color: Color, fontSize: Int): Label =
        Label(alreadyTranslated, BaseScreen.skin).apply {
            this.color = color
            setFontSize(fontSize)
        }

    private fun rebuild() {
        bodyTable.clearChildren()
        val tree = PromotionTree(unit)

        val unitHeader = "${unit.displayName().tr(true)}  •  ${"XP".tr()} ${unit.xp.tr()}/${unit.xpForNextPromotion().tr()}"
        bodyTable.add(plainLabel(unitHeader, Hud3D.gold, 15)).left().padBottom(6f).row()
        bodyTable.addSeparator(Hud3D.line, height = 1f).padBottom(6f)

        val immediateNodes = tree.allNodes().filter { node ->
            !node.isAdopted && !node.unreachable && node.distanceToAdopted == 1 &&
                tree.canBuyUpTo(node.promotion) && tree.getPathTo(node.promotion).size == 1
        }.toList()

        if (immediateNodes.isEmpty()) {
            bodyTable.add("No promotions available".toLabel(MenuFrame.secondaryText, 14)).left().pad(8f).row()
            return
        }

        for (node in immediateNodes) {
            val promotion = node.promotion
            val rowTable = Table().apply { pad(4f, 2f, 4f, 2f) }
            rowTable.add(ImageGetter.getPromotionPortrait(promotion.name, 30f)).size(30f).padRight(8f).top()

            val textCol = Table().apply { left() }
            textCol.add(plainLabel(promotion.name.tr(true), Hud3D.ivory, 15)).left().row()
            val desc = promotion.getDescription(emptyList()).tr()
            if (desc.isNotBlank()) {
                textCol.add(plainLabel(desc, MenuFrame.secondaryText, 12).apply {
                    wrap = true
                    setAlignment(Align.left)
                }).growX().left().row()
            }

            if (canPromoteNow()) {
                val pickBtn = "Pick promotion".toTextButton(SmallButtonStyle()).apply {
                    onActivation(UncivSound.Silent) {
                        if (!canPromoteNow()) {
                            closeDrawer()
                            return@onActivation
                        }
                        SoundPlayer.play(UncivSound.Promote)
                        unit.tryAddPromotion(promotion.name)
                        worldScreen.shouldUpdate = true
                        if (canPromoteNow()) rebuild() else closeDrawer()
                    }
                }
                textCol.add(pickBtn).left().padTop(4f).row()
            }

            rowTable.add(textCol).expandX().fillX().left()
            bodyTable.add(rowTable).growX().row()
            bodyTable.addSeparator(Hud3D.line, height = 1f).pad(2f, 0f, 2f, 0f)
        }
    }
}
