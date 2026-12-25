package com.unciv.ui.screens.worldscreen.hud3d

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.getCloseButton
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.widgets.AutoScrollPane
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import kotlin.math.min

/**
 * Reusable docked side drawer following [Hud3D] / [MenuFrame] visual rules for map-bound contextual
 * pickers (worker improvements, unit promotions). Falls back cleanly to full screens in 2D and narrow
 * or upright windows via [isSupported].
 */
open class ContextualDrawer(
    protected val worldScreen: WorldScreen,
    title: String,
    private val preferredWidth: Float = 380f
) : Table(BaseScreen.skin) {

    protected val bodyTable = Table(BaseScreen.skin).apply { top().left() }
    protected val footerTable = Table(BaseScreen.skin)
    private val bodyScroll = AutoScrollPane(bodyTable).apply {
        setScrollingDisabled(true, false)
        setOverscroll(false, false)
    }

    init {
        touchable = Touchable.enabled
        background = PanelShape.Panel.create()
        pad(0f)

        val header = Table()
        header.add(title.toLabel(Hud3D.brightGold, 20)).expandX().left().padLeft(10f)
        val closeBtn = getCloseButton(26f, 12f, Color.CLEAR) {
            closeDrawer()
        }
        // WorldScreen.backButtonAndESCHandler handles ESC in one place so BACK never fires twice
        closeBtn.keyShortcuts.clear()
        header.add(closeBtn).right()
        add(header).growX().pad(8f, 10f, 6f, 8f).row()
        addSeparator(Hud3D.line, height = 1f).pad(0f)

        add(bodyScroll).grow().minSize(0f).pad(6f, 10f, 6f, 10f).row()
        addSeparator(Hud3D.line, height = 1f).pad(0f)
        add(footerTable).growX().pad(8f, 10f, 8f, 10f)
    }

    fun setFooterButtons(left: List<Actor> = emptyList(), right: List<Actor> = emptyList()) {
        footerTable.clearChildren()
        for (actor in left) footerTable.add(actor).height(34f).padRight(8f)
        footerTable.add().growX()
        for (actor in right) footerTable.add(actor).height(34f).padLeft(8f)
    }

    /** Override in subclasses to auto-close when underlying unit/tile/turn state is no longer valid. */
    open fun isStillValid(): Boolean = worldScreen.canChangeState

    fun positionOnStage() {
        val drawerWidth = min(preferredWidth, worldScreen.stage.width * 0.40f).coerceAtLeast(320f)
        val topY = worldScreen.topBar.y - HudLayout3D.GAP
        val unitActionsTop = if (worldScreen.unitActionsTable.isVisible && worldScreen.unitActionsTable.hasChildren())
            worldScreen.unitActionsTable.y + worldScreen.unitActionsTable.height + HudLayout3D.GAP
        else 0f
        val battleTop = if (worldScreen.battleTable.isVisible && worldScreen.battleTable.x + worldScreen.battleTable.width > worldScreen.stage.width - drawerWidth - HudLayout3D.GAP)
            worldScreen.battleTable.y + worldScreen.battleTable.height + HudLayout3D.GAP
        else 0f
        val bottomClearance = maxOf(
            worldScreen.statusButtons.y + worldScreen.statusButtons.height + HudLayout3D.GAP,
            worldScreen.bottomUnitTable.y + worldScreen.bottomUnitTable.height + HudLayout3D.GAP,
            unitActionsTop,
            battleTop,
            HudLayout3D.GAP
        )
        val availableHeight = (topY - bottomClearance).coerceAtLeast(180f)
        setSize(drawerWidth, availableHeight)
        setPosition(worldScreen.stage.width - HudLayout3D.GAP, topY, Align.topRight)
        invalidateHierarchy()
    }

    fun closeDrawer() {
        worldScreen.closeContextualDrawer()
        worldScreen.shouldUpdate = true
    }

    companion object {
        /** Docked contextual drawers activate only in 3D on landscape windows wide enough to keep the map visible. */
        fun isSupported(worldScreen: WorldScreen): Boolean =
            MenuFrame.isFor(worldScreen)
    }
}
