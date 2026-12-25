package com.unciv.ui.screens.worldscreen.topbar

import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.logic.civilization.Civilization
import com.unciv.models.ruleset.tile.ResourceType
import com.unciv.models.ruleset.tile.TileResource
import com.unciv.models.ruleset.unique.UniqueType
import com.unciv.models.translations.tr
import com.badlogic.gdx.utils.Align
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.MayaCalendar
import com.unciv.ui.components.YearTextUtil
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toStringSigned
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.ScalingTableWrapper
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.overviewscreen.EmpireOverviewCategories
import com.unciv.ui.screens.victoryscreen.VictoryScreen

internal class WorldScreenTopBarResources(topbar: WorldScreenTopBar) : ScalingTableWrapper() {
    private val turnsLabel = "Turns: 0/400".toLabel()
    private data class ResourceActors(val resource: TileResource, val label: Label, val icon: Group)
    private val resourceActors = ArrayList<ResourceActors>(12)
    private val resourcesWrapper = Table()
    val worldScreen = topbar.worldScreen

    // Note: For a proper functioning of the "shift floating buttons down when cramped" feature, it is
    // important that this entire Widget has only the bare minimum padding to its left and right.
    // #7193 did let the resources and turn label swap places, with the side effect of the "first resource getting extra left padding"
    // now being on the outside - the buttons moved out of the way despite there being visually ample space.

    private companion object {
        const val defaultPad = 5f
        const val extraPadBetweenLabelAndResources = 20f
        const val bottomPad = 10f
        const val extraPadBetweenResources = 5f
        const val outerHorizontalPad = 2f
        const val iconSize = 20f
        const val resourceAmountDescentTweak = 3f
    }

    init {
        defaults().space(extraPadBetweenLabelAndResources)
            .pad(if (Hud3D.isActive) 3f else defaultPad, outerHorizontalPad, if (Hud3D.isActive) 3f else bottomPad, outerHorizontalPad)

        resourcesWrapper.defaults().space(defaultPad)
        resourcesWrapper.touchable = Touchable.enabled

        turnsLabel.addTooltip("Victory status", 26f, always = true, targetAlign = Align.bottom, tipAlign = Align.top, hideIcons = true)
        turnsLabel.onClick {
            if (worldScreen.selectedCiv.isLongCountDisplay()) {
                val gameInfo = worldScreen.selectedCiv.gameInfo
                // The turn label normally opens the Victory screen, so keep a way there from the popup
                MayaCalendar.openPopup(worldScreen, worldScreen.selectedCiv, gameInfo.getYear()) {
                    worldScreen.game.pushScreen { VictoryScreen(worldScreen) }
                }
            } else {
                worldScreen.game.pushScreen { VictoryScreen(worldScreen) }
            }
        }
        resourcesWrapper.onClick {
            worldScreen.openEmpireOverview(EmpireOverviewCategories.Resources)
        }

        val strategicResources = worldScreen.gameInfo.ruleset.tileResources.values
            .filter { it.resourceType == ResourceType.Strategic && !it.isCityWide }
        for (resource in strategicResources) {
            val resourceImage = ImageGetter.getResourcePortrait(resource.name, iconSize)
            val resourceLabel = "0".toLabel()
            val tip = { formatResourceBreakdown(resource) }
            resourceImage.addTooltip(" ", 26f, always = true, targetAlign = Align.bottom, tipAlign = Align.top, hideIcons = true, dynamicTextProvider = tip)
            resourceLabel.addTooltip(" ", 26f, always = true, targetAlign = Align.bottom, tipAlign = Align.top, hideIcons = true, dynamicTextProvider = tip)
            resourceActors += ResourceActors(resource, resourceLabel, resourceImage)
        }

        if (!Hud3D.isActive) add(turnsLabel)

        // in case the icons are configured higher than a label, we add a dummy - height will be measured once before it's updated
        if (resourceActors.isNotEmpty()) {
            resourcesWrapper.add(resourceActors[0].icon)
            add(resourcesWrapper)
        }

        if (Hud3D.isActive) add(turnsLabel).padTop(7f) // At the end, thus next to the overview button
    }

    fun update(civInfo: Civilization) {
        resetScale()

        val yearText = YearTextUtil.toYearText(
            civInfo.gameInfo.getYear(), civInfo.isLongCountDisplay()
        )
        turnsLabel.setText(Fonts.turn + "\u2004" + civInfo.gameInfo.turns.tr() + "\u2004|\u2004" + yearText) // U+2004: Three-Per-Em Space

        resourcesWrapper.clearChildren()
        val civResources = civInfo.getCivResourcesByName()
        val civResourceSupply = civInfo.getCivResourceSupply()
        for ((index, resourceActors) in resourceActors.withIndex()) {
            val (resource, label, icon) = resourceActors

            if (resource.hasUnique(UniqueType.NotShownOnWorldScreen, civInfo.state)) continue

            val amount = civResources[resource.name] ?: 0

            if (!civInfo.canSeeResource(resource) && amount == 0) // You cannot trade for resources you cannot process yourself yet
                continue

            resourcesWrapper.add(icon).padLeft(if (index == 0) 0f else extraPadBetweenResources)

            if (!resource.isStockpiled)
                label.setText(amount.tr())
            else {
                val perTurn = civResourceSupply.firstOrNull { it.resource == resource }?.amount ?: 0
                if (perTurn == 0) label.setText(amount.tr())
                else label.setText("${amount.tr()} (${perTurn.toStringSigned()})")
            }
            resourcesWrapper.add(label).padTop(if (Hud3D.isActive) 5f else resourceAmountDescentTweak)  // digits don't have descenders, so push them down a little
        }

        scaleToWidth(worldScreen.stage.width)
    }

    private fun formatResourceBreakdown(resource: TileResource): String {
        val civ = worldScreen.selectedCiv
        val entries = civ.detailedCivResources.filter { it.resource == resource && it.amount != 0 }
        val total = civ.getCivResourcesByName()[resource.name] ?: 0
        val lines = ArrayList<String>()
        lines += "${resource.name.tr()}: $total"
        for (entry in entries) {
            lines += "${entry.origin.tr()}: ${entry.amount.toStringSigned()}"
        }
        return lines.joinToString("\n")
    }
}
