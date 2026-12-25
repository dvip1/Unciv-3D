package com.unciv.ui.screens.worldscreen.unit.actions

import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Actor
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.components.input.KeyboardBindings
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.UncivTooltip.Companion.showReasonTooltip
import com.unciv.models.translations.tr
import com.unciv.GUI
import com.badlogic.gdx.utils.Align
import kotlin.math.ceil
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.UncivGame
import com.unciv.models.UnitActionType
import com.unciv.ui.components.extensions.brighten
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.setBlockedReason
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.images.IconTextButton
import com.unciv.ui.popups.AnimatedMenuPopup.Companion.addContextMenu
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.popups.UnitUpgradeMenu
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.view.MapUnitView
import com.unciv.view.hasMovement
import com.unciv.view.isMoving
import yairm210.purity.annotations.Readonly

class UnitActionsTable(val worldScreen: WorldScreen) : Table() {
    /** Distribute UnitActions on "pages" */
    private var currentPage = 0
    private var buttonsPerPage = Int.MAX_VALUE
    private var numPages = 2
    private var shownForUnitHash = 0
    private var animationNotFinished = false

    companion object {
        /** Maximum for how many pages there can be. ([minButtonsPerPage]-1)*[maxAllowedPages]
         *  is the upper bound for how many actions a unit can display. */
        private const val maxAllowedPages = 10
        /** Lower bound for how many buttons to distribute per page, including navigation buttons.
         *  Affects really cramped displays. */
        // less than navigation buttons + 2 makes little sense, and setting it to 4 isn't necessary.
        private const val minButtonsPerPage = 3
        /** Upper bound for how many buttons to distribute per page, including navigation buttons.
         *  Affects large displays, resulting in more map visible between the actions and tech/diplo/policy buttons. */
        private const val maxButtonsPerPage = 7
        /** Maximum number of buttons to present without paging, overriding page preferences (implementation currently limited to merging two pages) */
        private const val maxSinglePageButtons = 5
        /** Padding between and to the left of the Buttons */
        private const val padBetweenButtons = 2f
        // Only for [showAsIcons]
        private const val padBetweenIcons = 5f
        private const val iconButtonSize = 46f
        private const val iconsPerRow = 7
    }

    init {
        defaults().left().padLeft(padBetweenButtons).padBottom(padBetweenButtons)
    }

    fun changePage(delta: Int, unit: MapUnitView) {
        if (delta == 0 || numPages <= 1) return
        currentPage = (currentPage + delta) % numPages
        update(unit)
    }

    fun update(unit: MapUnitView?) {
        val newUnitHash = unit?.hashCode() ?: 0
        var unitChanged = false
        if (shownForUnitHash != newUnitHash) {
            unitChanged = true
            currentPage = 0
            shownForUnitHash = newUnitHash
        }

        clear()
        keyShortcuts.clear()
        if (unit == null) return
        if (!worldScreen.canChangeState) return // No actions when it's not your turn or spectator!

        if (Hud3D.isActive) return showAsIcons(unit)

        numPages = 0
        val pageActionBuckets = Array<ArrayDeque<UiUnitAction>>(maxAllowedPages) { ArrayDeque() }
        
        @Readonly
        fun freeSlotsOnPage(page: Int) = buttonsPerPage -
            pageActionBuckets[page].size -
            (if (numPages > 1) 1 else 0) // room for the navigation buttons

        val (nextPageAction, previousPageAction) = UiUnitActions.getPagingActions(unit, this)
        val nextPageButton = getUnitActionButton(unit, nextPageAction)
        val previousPageButton = getUnitActionButton(unit, previousPageAction)
        updateButtonsPerPage(nextPageButton)

        val sortedUnitActions = UiUnitActions.getUnitActions(unit).sortedByDescending { it.useFrequency }
        // Distribute sequentially into the buckets
        for (unitAction in sortedUnitActions) {
            var actionPage = UiUnitActions.getActionDefaultPage(unit, unitAction.uiType)
            while (actionPage < maxAllowedPages && freeSlotsOnPage(actionPage) <= 0)
                actionPage++
            if (actionPage >= maxAllowedPages) break
            if (actionPage >= numPages) numPages = actionPage + 1
            pageActionBuckets[actionPage].addLast(unitAction)
        }
        // Due to room reserved for paging buttons changing, buckets may now be too full
        for (page in 0 until maxAllowedPages - 1) {
            while (freeSlotsOnPage(page) < 0) {
                val element = pageActionBuckets[page].removeLast()
                pageActionBuckets[page + 1].addFirst(element)
                if (numPages < page + 2) numPages = page + 2
            }
        }
        // Special case: Only the default two pages used and all actions would fit in one
        if (numPages == 2 && buttonsPerPage >= maxSinglePageButtons && pageActionBuckets[0].size + pageActionBuckets[1].size <= maxSinglePageButtons) {
            pageActionBuckets[0].addAll(pageActionBuckets[1])
            pageActionBuckets[1].clear()
            numPages = 1
        }

        // clamp currentPage
        if (currentPage !in 0 until numPages) currentPage = 0
        // actually show the buttons of the currentPage
        for (unitAction in pageActionBuckets[currentPage]) {
            val button = getUnitActionButton(unit, unitAction)
            addUpgradeMenu(button, unit, unitAction)
            add(button).colspan(2).row()
        }

        // show page navigation
        if (currentPage > 0)
            add(previousPageButton)
        if (currentPage < numPages - 1)
            add(nextPageButton)
        
        // Animate buttons
        if (UncivGame.Current.settings.unitActionsTableAnimation) {
            if (unitChanged || animationNotFinished) {
                val buttons = children.filterIsInstance<Button>()
                var delay = 0f
                for (button in buttons) {
                    animateButton(button, delay)
                    delay += 0.05f
                }
            }
        }

        pack()

        // Bind all currently invisible actions to their keys
        for (page in pageActionBuckets.indices) {
            if (page == currentPage) continue // these are already done
            for (unitAction in pageActionBuckets[page]) {
                if (unitAction.action == null) continue
                keyShortcuts.add(unitAction.uiType.binding) {
                    activateAction(unitAction, unit)
                }
            }
        }
    }

    /** Upgrades offer a menu, too */
    private fun addUpgradeMenu(button: Button, unit: MapUnitView, unitAction: UiUnitAction) {
        val upgradeActionView = unitAction.unitAction
        val upgrade = if (upgradeActionView != null && upgradeActionView.type == UnitActionType.Upgrade) {
            unit.getPossibleUpgrades().firstOrNull { it.upgradedUnit.name == upgradeActionView.id }
        } else null
        if (upgrade != null) {
            // Keep button properly disabled (preserving disabled style & reason tooltip) while allowing context menu access
            if (unitAction.action == null) {
                button.touchable = Touchable.enabled
                button.showReasonTooltip(getBlockedText(unitAction))
            }
            button.addContextMenu(allowWhenDisabled = true) {
                UnitUpgradeMenu(worldScreen.stage, button, unit, upgrade, enable = unitAction.action != null, callbackAfterAnimation = true) {
                    worldScreen.shouldUpdate = true
                }
            }
        }
    }

    /** Icons come in a fixed size */
    private fun enlarge(icon: Actor, size: Float) = Group().apply {
        setSize(size, size)
        if (icon is Group) icon.isTransform = true
        icon.setOrigin(0f, 0f)
        icon.setPosition(0f, 0f)
        icon.setScale(size / icon.width)
        addActor(icon)
    }

    /** Grouped rows of icons: secondary/manage actions on top, primary tactical actions on bottom right above the unit card. */
    private fun showAsIcons(unit: MapUnitView) {
        numPages = 1
        val actions = UiUnitActions.getUnitActions(unit)
            .sortedWith(compareBy({ UiUnitActions.getActionDefaultPage(unit, it.uiType) }, { -it.useFrequency })).toList()
        if (actions.isEmpty()) return pack()
        val primary = actions.filter { UiUnitActions.getActionDefaultPage(unit, it.uiType) == 0 }
        val secondary = actions.filter { UiUnitActions.getActionDefaultPage(unit, it.uiType) > 0 }

        fun addGroupRows(groupActions: List<UiUnitAction>) {
            if (groupActions.isEmpty()) return
            val columns = ceil(groupActions.size / ceil(groupActions.size / iconsPerRow.toFloat())).toInt()
            // Incomplete rows go to the top, as the table sits above the unit card
            for (rowActions in groupActions.reversed().chunked(columns).reversed().map { it.reversed() }) {
                val row = Table()
                for (unitAction in rowActions) {
                    val button = getUnitActionButton(unit, unitAction)
                    addUpgradeMenu(button, unit, unitAction)
                    row.add(button).size(iconButtonSize).padLeft(padBetweenIcons)
                }
                add(row).right().padBottom(padBetweenIcons).padLeft(0f).row()
            }
        }

        addGroupRows(secondary)
        if (secondary.isNotEmpty() && primary.isNotEmpty()) {
            add(com.unciv.ui.images.ImageGetter.getDot(Hud3D.line)).height(1f).growX().pad(1f, padBetweenIcons, padBetweenIcons + 1f, 0f).row()
        }
        addGroupRows(primary)
        pack()
    }

    private fun updateButtonsPerPage(button: Button) {
        val upperLimit = worldScreen.techPolicyAndDiplomacy.y
        val lowerLimit = this.y
        val availableHeight = upperLimit - lowerLimit - padBetweenButtons
        val buttonHeight = button.height + padBetweenButtons
        buttonsPerPage = (availableHeight / buttonHeight).toInt().coerceIn(minButtonsPerPage, maxButtonsPerPage)
    }

    private fun getUnitActionButton(unit: MapUnitView, unitAction: UiUnitAction): Button {
        val icon = unitAction.getIcon()
        // If peripheral keyboard not detected, hotkeys will not be displayed
        val binding = unitAction.uiType.binding

        val fontColor = if (unitAction.isCurrentAction) Color.YELLOW else Color.WHITE
        val actionButton = if (Hud3D.isActive) Button(BaseScreen.skin).apply { pad(0f); add(enlarge(icon, iconButtonSize - 14f)) }
            else IconTextButton(unitAction.title, icon, fontColor = fontColor).apply { labelCell.padTop(0f) } // aligned with icon
        if (Hud3D.isActive && unitAction.isCurrentAction) actionButton.style = Hud3D.getSelectedButtonStyle()

        if (unitAction.uiType == UiUnitActionType.Promote && unitAction.action != null)
            actionButton.color = Color.GREEN.brighten(0.5f)

        actionButton.pack()

        if (unitAction.action == null) {
            val reason = getBlockedText(unitAction)
            if (reason == null) actionButton.disable() else actionButton.disable(reason)
        } else {
            actionButton.onActivation(unitAction.uncivSound, binding) {
                activateAction(unitAction, unit)
            }
        }

        if (Hud3D.isActive) {
            if (unitAction.action == null) icon.color.a = 0.35f
            val key = KeyboardBindings[binding].toString().tr()
            val title = unitAction.title.tr()
            actionButton.addTooltip(if (key.isEmpty() || !GUI.keyboardAvailable) title else "$title [$key]".replace("[", "(").replace("]", ")"),
                30f, always = true, targetAlign = Align.top, tipAlign = Align.bottom, hideIcons = true)
        }
        return actionButton
    }

    /** Icons have no text, so there this needs to include the name of the action */
    private fun getBlockedText(unitAction: UiUnitAction): String? {
        val reason = unitAction.blockedReason ?: return null
        return if (Hud3D.isActive) "${unitAction.title.tr()}\n${reason.tr()}" else reason
    }

    private fun activateAction(unitAction: UiUnitAction, unit: MapUnitView) {
        val confirmation = unitAction.confirmation
        if (confirmation == null) {
            invokeAction(unitAction, unit)
            return
        }
        ConfirmPopup(worldScreen, confirmation.question, confirmation.confirmText) {
            invokeAction(unitAction, unit)
        }.open()
    }

    private fun invokeAction(unitAction: UiUnitAction, unit: MapUnitView) {
        unitAction.action!!.invoke()
        worldScreen.shouldUpdate = true
        // We keep the unit action/selection overlay from the previous unit open even when already selecting another unit
        // so you need less clicks/touches to do things, but once we do an action with the new unit, we want to close this
        // overlay, since the user definitely wants to interact with the new unit.
        worldScreen.mapHolder.removeUnitActionOverlay()
        // Skip always moves on to the next unit, regardless of the "Auto Unit Cycle" setting
        if (unitAction.uiType == UiUnitActionType.Skip && !unit.due) {
            worldScreen.switchToNextUnit()
            return
        }
        if (!UncivGame.Current.settings.autoUnitCycle) return
        if (unit.isDestroyed() || 
            unitAction.uiType.isSkippingToNextUnit && !unit.isIdle())
            worldScreen.switchToNextUnit()
        else worldScreen.bottomUnitTable.shouldUpdate = true
    }

    private fun animateButton(button: Button, delay: Float) {
        button.color.a = 0f
        button.addAction(Actions.sequence(
            Actions.run { animationNotFinished = true },
            Actions.run {
                button.addAction(Actions.moveBy(-150f, 0f))
                button.addAction(Actions.alpha(1f, 0.15f))
                button.addAction(Actions.delay(delay, Actions.moveBy(150f, 0f, 0.15f, Interpolation.smooth)))
            },
            Actions.run { animationNotFinished = false }
        ))
    }
}
