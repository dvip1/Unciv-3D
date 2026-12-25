package com.unciv.ui.screens.worldscreen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.logic.civilization.NotificationIcon
import com.unciv.logic.civilization.TurnRecapEntry
import com.unciv.logic.civilization.TurnRecapSessionCache
import com.unciv.models.translations.tr
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.darken
import com.unciv.ui.components.extensions.getCloseButton
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.AutoScrollPane
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.hasOpenPopups
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.unciv.ui.screens.worldscreen.hud3d.HudLayout3D
import kotlin.math.max
import kotlin.math.min

/**
 * Compact, non-modal, dismissible turn-start recap card.
 * Displays strictly viewer-safe [TurnRecapEntry] items and pans smoothly on demand only when clicked.
 */
class TurnRecapTable(private val worldScreen: WorldScreen) : Table() {
    private var dismissed = TurnRecapSessionCache.isDismissed(worldScreen.viewingCiv)
    private var manuallyOpened = false
    private val listTable = Table()
    private val scrollPane = AutoScrollPane(listTable).apply {
        setScrollingDisabled(true, false)
        setOverscroll(false, false)
    }

    init {
        touchable = Touchable.enabled
        background = BaseScreen.skinStrings.getUiBackground(
            "WorldScreen/TurnRecap",
            BaseScreen.skinStrings.roundedEdgeRectangleMidShape,
            BaseScreen.skinStrings.skinConfig.baseColor.darken(0.55f)
        )
        pad(8f)
        isVisible = false
    }

    fun dismiss() {
        dismissed = true
        manuallyOpened = false
        TurnRecapSessionCache.setDismissed(worldScreen.viewingCiv, true)
        isVisible = false
    }

    fun reopen() {
        if (worldScreen.turnRecapEntries.isEmpty()) return
        dismissed = false
        manuallyOpened = true
        TurnRecapSessionCache.setDismissed(worldScreen.viewingCiv, false)
        val width = computeAvailableBounds()?.third
        if (width == null) {
            showNarrowFallbackPopup()
            return
        }
        rebuild(width)
        updateVisibilityAndPosition(uiEnabled = true, tutorialVisible = false)
    }

    private fun showNarrowFallbackPopup() {
        val entries = worldScreen.turnRecapEntries
        if (entries.isEmpty()) return
        val popup = Popup(worldScreen)
        popup.addGoodSizedLabel("Turn recap", 22).row()
        popup.addSeparator()
        val content = Table()
        val ruleset = worldScreen.gameInfo.ruleset
        val maxLabelWidth = (worldScreen.stage.width * 0.65f).coerceIn(180f, 360f)
        for (entry in entries) {
            val rowTable = Table().apply {
                touchable = Touchable.enabled
                pad(4f)
            }
            val iconTable = Table()
            for (icon in entry.icons.take(2)) {
                val img = if (Hud3D.isActive) NotificationIcon.getImageForDarkBackground(icon, ruleset, 18f)
                else NotificationIcon.getImage(icon, ruleset, 18f)
                iconTable.add(img).size(18f).padRight(3f)
            }
            rowTable.add(iconTable).left().padRight(4f)
            val displayText = if (entry.count > 1) "${entry.text.tr()} (×${entry.count})" else entry.text.tr()
            val label = displayText.toLabel(
                fontColor = if (Hud3D.isActive) Hud3D.ivory else Color.WHITE,
                fontSize = 15
            ).apply {
                wrap = true
                setAlignment(Align.left)
            }
            rowTable.add(label).width(maxLabelWidth).left().expandX()
            val safeLoc = entry.safeLocation
            if (safeLoc != null) {
                rowTable.onClick {
                    popup.close()
                    worldScreen.mapHolder.setCenterPosition(safeLoc, immediately = false, selectUnit = false)
                }
            }
            content.add(rowTable).growX().row()
        }
        val scroll = AutoScrollPane(content).apply {
            setScrollingDisabled(true, false)
            setOverscroll(false, false)
        }
        content.pack()
        val scrollHeight = min(content.prefHeight, worldScreen.stage.height * 0.45f)
        popup.add(scroll).width(maxLabelWidth + 56f).height(scrollHeight).row()
        popup.addCloseButton()
        popup.open(force = true)
    }

    private var builtForEntries: List<TurnRecapEntry>? = null
    private var builtForWidth: Float = -1f

    /** Returns `(leftBound, rightBound, targetWidth)` or `null` if the horizontal gap is too narrow to fit without overlap. */
    private fun computeAvailableBounds(): Triple<Float, Float, Float>? {
        val leftBound = if (worldScreen.techPolicyAndDiplomacy.isVisible)
            worldScreen.techPolicyAndDiplomacy.x + worldScreen.techPolicyAndDiplomacy.width + HudLayout3D.GAP
        else HudLayout3D.GAP

        val notificationsLeft = if (worldScreen.notificationsScroll.isVisible && worldScreen.notificationsScroll.width > 0f)
            worldScreen.notificationsScroll.x - HudLayout3D.GAP
        else worldScreen.stage.width - HudLayout3D.GAP

        val statusLeft = if (!Hud3D.isActive && worldScreen.statusButtons.isVisible && worldScreen.statusButtons.y > worldScreen.stage.height * 0.5f)
            worldScreen.statusButtons.x - HudLayout3D.GAP
        else worldScreen.stage.width - HudLayout3D.GAP

        val rightBound = min(notificationsLeft, statusLeft)
        val freeWidth = rightBound - leftBound
        if (freeWidth < MIN_RECAP_WIDTH) return null
        val targetWidth = min(freeWidth, min(340f, worldScreen.stage.width * 0.42f))
        return Triple(leftBound, rightBound, targetWidth)
    }

    private fun rebuild(targetWidth: Float) {
        val entries = worldScreen.turnRecapEntries
        if (builtForEntries === entries && kotlin.math.abs(builtForWidth - targetWidth) < 4f && children.notEmpty()) return
        builtForEntries = entries
        builtForWidth = targetWidth

        clearChildren()
        listTable.clearChildren()

        val header = Table()
        header.add("Turn recap".toLabel(
            fontColor = if (Hud3D.isActive) Hud3D.gold else Color.GOLD,
            fontSize = 17
        )).expandX().left().padRight(8f)
        val closeBtn = getCloseButton(22f, 11f, Color.CLEAR) { dismiss() }
        closeBtn.keyShortcuts.clear()
        header.add(closeBtn).right()
        add(header).growX().padBottom(4f).row()
        addSeparator(if (Hud3D.isActive) Hud3D.line else Color.GRAY).padBottom(4f)

        val ruleset = worldScreen.gameInfo.ruleset
        val contentWidth = (targetWidth - 16f).coerceAtLeast(160f)
        val maxLabelWidth = (contentWidth - 52f).coerceAtLeast(100f)

        for (entry in entries) {
            val rowTable = Table().apply {
                touchable = Touchable.enabled
                pad(3f, 4f, 3f, 4f)
            }
            val iconTable = Table()
            for (icon in entry.icons.take(2)) {
                val img = if (Hud3D.isActive) NotificationIcon.getImageForDarkBackground(icon, ruleset, 18f)
                else NotificationIcon.getImage(icon, ruleset, 18f)
                iconTable.add(img).size(18f).padRight(3f)
            }
            rowTable.add(iconTable).left().padRight(4f)

            val displayText = if (entry.count > 1) "${entry.text.tr()} (×${entry.count})" else entry.text.tr()
            val label = displayText.toLabel(
                fontColor = if (Hud3D.isActive) Hud3D.ivory else Color.WHITE,
                fontSize = 14
            ).apply {
                wrap = true
                setAlignment(Align.left)
            }
            rowTable.add(label).width(maxLabelWidth).left().expandX()

            val safeLoc = entry.safeLocation
            if (safeLoc != null) {
                rowTable.addTooltip("Click an entry to view on map", tipAlign = Align.bottom)
                rowTable.onClick {
                    worldScreen.mapHolder.setCenterPosition(safeLoc, immediately = false, selectUnit = false)
                }
            }

            listTable.add(rowTable).growX().row()
        }

        listTable.pack()
        val maxScrollHeight = min(170f, worldScreen.stage.height * 0.28f)
        val scrollHeight = min(listTable.prefHeight, maxScrollHeight)
        add(scrollPane).width(contentWidth).height(scrollHeight).growX()
        pack()
    }

    fun updateVisibilityAndPosition(uiEnabled: Boolean, tutorialVisible: Boolean = false, tutorialBottomY: Float? = null) {
        val entries = worldScreen.turnRecapEntries
        val suppressedByTutorial = tutorialVisible && !manuallyOpened
        val shouldShow = uiEnabled
            && !dismissed
            && !suppressedByTutorial
            && entries.isNotEmpty()
            && worldScreen.isPlayersTurn
            && !worldScreen.viewingCiv.isSpectator
            && !worldScreen.autoPlay.isAutoPlaying()
            && !worldScreen.hasOpenPopups()
        if (!shouldShow) {
            isVisible = false
            return
        }
        val bounds = computeAvailableBounds()
        if (bounds == null) {
            isVisible = false
            return
        }
        val (leftBound, rightBound, targetWidth) = bounds
        rebuild(targetWidth)
        isVisible = true
        val topAnchor = if (tutorialVisible && tutorialBottomY != null)
            tutorialBottomY - HudLayout3D.GAP
        else
            worldScreen.topBar.y - HudLayout3D.GAP
        val centeredInFree = leftBound + ((rightBound - leftBound) - width) / 2f
        val xPos = centeredInFree.coerceIn(leftBound, max(leftBound, rightBound - width))
        setPosition(xPos, topAnchor, Align.topLeft)
    }

    private companion object {
        const val MIN_RECAP_WIDTH = 180f
    }
}
