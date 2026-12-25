package com.unciv.ui.screens.worldscreen.topbar

import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Cell
import com.badlogic.gdx.scenes.scene2d.ui.Container
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.logic.civilization.Civilization
import com.unciv.models.UncivSound
import com.unciv.models.translations.tr
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.extensions.center
import com.unciv.ui.components.extensions.darken
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.setFontSize
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.ClickableCircle
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.input.onRightClick
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.AnimatedMenuPopup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.diplomacyscreen.DiplomacyScreen
import com.unciv.ui.screens.espionage.EspionageScreen
import com.unciv.ui.screens.overviewscreen.EmpireOverviewCategories
import com.unciv.ui.screens.pickerscreens.PolicyPickerScreen
import com.unciv.ui.screens.worldscreen.BackgroundActor
import com.unciv.ui.screens.worldscreen.UndoHandler.Companion.canUndo
import com.unciv.ui.screens.worldscreen.UndoHandler.Companion.restoreUndoCheckpoint
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.mainmenu.WorldScreenMenuPopup
import kotlin.math.max


/**
 * Table consisting of the menu button, current civ, some stats and the overview button for the top of [WorldScreen].
 *
 * Calling [update] will refresh content and layout, and place the Table on the top edge of the stage, filling its width.
 *
 * [update] will also attempt geometry optimization:
 *  * When there's enough room, the top bar has the stats row ([WorldScreenTopBarStats]) and the resources
 *      row ([WorldScreenTopBarResources]), and the selected-civ ([SelectedCivilizationTable]) and overview
 *      ([OverviewAndSupplyTable]) button elements are overlaid (floating, not in a Cell) to the left and right.
 *  * When screen space gets cramped (low resolution or portrait mode) and one of the overlaid elements would
 *      cover parts of the stats and/or resources lines, we move them down accordingly - below the stats line
 *      if the resources still have enough room, below both otherwise.
 *  * But the elements should have a background - this is done with "filler cells". This Table is now 3x3,
 *      with the stats line as colspan(3) in the top row, resources also colspan(3) in the second row,
 *      and the third row is filler - empty - filler. These fillers do a background with just one rounded
 *      corner - bottom and to the screen center. The middle cell of that row has no actor and expands,
 *      and since the entire Table is Touchable.childrenOnly, completely transparent to the map below.
 *
 * Table layout in the "cramped" case:
 * ```
 * +----------------------------------------+
 * | WorldScreenTopBarStats      colspan(3) |
 * +----------------------------------------+
 * | WorldScreenTopBarResources  colspan(3) |
 * +----------------------------------------+
 * | Filler |    transparent!!!    | Filler |
 * +--------╝                      ╚--------+
 * ```
 * Reminder: Not the `Table`, the `Cell` actors (all except the transparent one) have the background.
 * To avoid gaps, _no_ padding except inside the cell actors, and all actors need to _fill_ their cell.
 */

//region Fields
class WorldScreenTopBar(internal val worldScreen: WorldScreen) : Table() {

    private val statsTable = WorldScreenTopBarStats(this)
    private val resourceTable = WorldScreenTopBarResources(this)
    private val selectedCivTable = SelectedCivilizationTable(worldScreen)
    private val overviewButton = OverviewAndSupplyTable(worldScreen)
    private val commands3D = TopBarCommands3D(worldScreen)
    private val leftFiller: BackgroundActor
    private val rightFiller: BackgroundActor
    private var baseHeight = 0f

    companion object {
        /** When the "fillers" are used, this is added to the required height, alleviating the "gap" problem a little. */
        const val gapFillingExtraHeight = 1f
        /** Height of the bar if everything fits into one row, only for [Hud3D] */
        const val slimHeight = 42f
    }
    //endregion

    init {
        // init only prepares, the cells are created by update()

        defaults().center()
        setRound(false) // Prevent Table from doing internal rounding which would provoke gaps

        val backColor = BaseScreen.skinStrings.skinConfig.baseColor.darken(0.5f)
        statsTable.background = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/StatsTable", tintColor = backColor)
        resourceTable.background = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/ResourceTable", tintColor = backColor)

        val leftFillerBG = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/LeftAttachment", BaseScreen.skinStrings.roundedEdgeRectangleShape, backColor)
        leftFiller = BackgroundActor(leftFillerBG, Align.topLeft)
        val rightFillerBG = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/RightAttachment", BaseScreen.skinStrings.roundedEdgeRectangleShape, backColor)
        rightFiller = BackgroundActor(rightFillerBG, Align.topRight)
    }

    internal fun update(civInfo: Civilization) {
        // Labels must invalidate their preferred sizes before updateLayout measures the rows.
        statsTable.update(civInfo)
        resourceTable.update(civInfo)
        selectedCivTable.update(worldScreen)
        overviewButton.update(worldScreen)
        if (Hud3D.isActive) commands3D.update()
        updateLayout()
    }

    internal fun getYForTutorialTask(): Float = y + height - baseHeight

    /** Performs the layout tricks mentioned in the class Kdoc */
    private fun updateLayout() {
        if (Hud3D.isActive) {
            if (updateSlimLayout()) return
            background = null
            statsTable.background = barBackground
            resourceTable.background = barBackground
        }

        val targetWidth = stage.width
        val statsWidth = statsTable.prefWidth
        val resourceWidth = resourceTable.prefWidth
        val overviewWidth = overviewButton.minWidth
        val overviewHeight = overviewButton.minHeight
        val selectedCivWidth = selectedCivTable.minWidth
        val selectedCivHeight = selectedCivTable.minHeight
        // Since stats/resource lines are centered, the max decides when to snap the overlaid elements down
        val leftRightNeeded = max(
            selectedCivWidth,
            overviewWidth + if (Hud3D.isActive && commands3D.hasCommands) commands3D.prefWidth + 6f else 0f
        )
        // Height of the two "overlay" elements should be equal, but just in case:
        val overlayHeight = max(overviewHeight, selectedCivHeight)

        clear()
        // Without the explicit cell width, a 'stats' line wider than the stage can force the Table to
        // misbehave and place the filler actors out of bounds, even if Table.width is correct.
        add(statsTable).colspan(3).growX().width(targetWidth).row()
        // Probability of a too-wide resources line is low in Vanilla, but mods may have lots more...
        add(resourceTable).colspan(3).growX().width(targetWidth).row()
        layout()  // force rowHeight calculation - validate is not enough - Table quirks
        val statsRowHeight = getRowHeight(0)
        baseHeight = statsRowHeight + getRowHeight(1)

        fun addFillers(fillerHeight: Float) {
            add(leftFiller).size(selectedCivWidth, fillerHeight + gapFillingExtraHeight)
            add().growX()
            add(rightFiller).size(overviewWidth, fillerHeight + gapFillingExtraHeight)
        }

        // Check whether it gets cramped on narrow aspect ratios
        val centerButtonsToHeight = when {
            leftRightNeeded * 2f > targetWidth - resourceWidth -> {
                // Need to shift buttons down to below both stats and resources
                addFillers(overlayHeight)
                overlayHeight
            }
            leftRightNeeded * 2f > targetWidth - statsWidth -> {
                // Shifting buttons down to below stats row is enough
                addFillers(statsRowHeight)
                overlayHeight
            }
            else -> {
                // Enough space to keep buttons to the left and right of stats and resources - no fillers
                baseHeight
            }
        }

        // Don't use align with setPosition as we haven't pack()ed and element dimensions might not be final
        setSize(targetWidth, prefHeight)  // sizing to prefHeight is half a pack()
        setPosition(0f, stage.height - prefHeight)

        selectedCivTable.setPosition(0f, (centerButtonsToHeight - selectedCivHeight) / 2f)
        overviewButton.setPosition(targetWidth - overviewWidth, (centerButtonsToHeight - overviewHeight) / 2f)
        addActor(selectedCivTable) // needs to be after size
        addActor(overviewButton)
        if (Hud3D.isActive && commands3D.hasCommands) {
            commands3D.setCollapsed(true)
            commands3D.setPosition(
                (overviewButton.x - commands3D.prefWidth - 6f).coerceAtLeast(selectedCivWidth + 6f),
                (centerButtonsToHeight - commands3D.prefHeight) / 2f
            )
            addActor(commands3D)
        }
    }

    private val barBackground = statsTable.background

    /** Everything in a single row, collapsing secondary commands to a labeled overflow menu if needed.
     *  @return `false` if even collapsed controls cannot fit on one row (preserving multi-row fallback). */
    private fun updateSlimLayout(): Boolean {
        statsTable.background = null
        resourceTable.background = null
        val gap = 14f

        fun tryPlace(collapsed: Boolean): Boolean {
            if (commands3D.hasCommands) commands3D.setCollapsed(collapsed)
            val cmdWidth = if (commands3D.hasCommands) commands3D.prefWidth else 0f
            val baseWidths = listOf(selectedCivTable.minWidth, statsTable.prefWidth, resourceTable.prefWidth, overviewButton.minWidth)
            val totalNeeded = baseWidths.sum() + (if (cmdWidth > 0f) cmdWidth + gap else 0f) + 3 * gap
            if (totalNeeded > stage.width) return false

            clear()
            background = barBackground
            baseHeight = slimHeight
            setSize(stage.width, slimHeight)
            setPosition(0f, stage.height - slimHeight)

            val overviewX = stage.width - baseWidths[3]
            val cmdX = if (cmdWidth > 0f) overviewX - cmdWidth - gap / 2f else overviewX
            val resourcesX = cmdX - baseWidths[2] - gap
            val statsX = baseWidths[0] + gap

            selectedCivTable.setSize(baseWidths[0], slimHeight)
            selectedCivTable.setPosition(0f, 0f)
            addActor(selectedCivTable)

            statsTable.setSize(baseWidths[1], slimHeight)
            statsTable.setPosition(statsX, 0f)
            addActor(statsTable)

            resourceTable.setSize(baseWidths[2], slimHeight)
            resourceTable.setPosition(resourcesX, 0f)
            addActor(resourceTable)

            if (cmdWidth > 0f) {
                commands3D.setSize(cmdWidth, slimHeight)
                commands3D.setPosition(cmdX, 0f)
                addActor(commands3D)
            }

            overviewButton.setSize(baseWidths[3], slimHeight)
            overviewButton.setPosition(overviewX, 0f)
            addActor(overviewButton)
            return true
        }

        if (tryPlace(collapsed = false)) return true
        if (commands3D.hasCommands && tryPlace(collapsed = true)) return true
        return false
    }

    /** Compact global screen commands for the 3D top bar (fits inside [slimHeight], collapses into a labeled More menu when tight). */
    private class TopBarCommands3D(private val worldScreen: WorldScreen) : Table(BaseScreen.skin) {
        private data class CommandEntry(
            val label: String,
            val iconPath: String,
            val binding: KeyboardBinding?,
            val sound: UncivSound = UncivSound.Click,
            val onActivate: () -> Unit
        )

        private var activeCommands: List<CommandEntry> = emptyList()
        private var isCollapsed = false
        val hasCommands get() = activeCommands.isNotEmpty()

        fun update() {
            val civView = worldScreen.selectedGameView.civView
            val list = ArrayList<CommandEntry>(6)
            // Gate spectator Fog of War on viewingCiv so inspecting another civ does not hide it
            if (worldScreen.viewingCiv.isSpectator) {
                list += CommandEntry("Fog of War", "UnitPromotionIcons/Scouting", null, UncivSound.Paper) {
                    worldScreen.fogOfWar = !worldScreen.fogOfWar
                    worldScreen.shouldUpdate = true
                }
            }
            if (civView.hasAdoptedPolicies() || civView.canAdoptPolicy()) {
                list += CommandEntry("Policies", "OtherIcons/Policies", KeyboardBinding.SocialPolicies) {
                    worldScreen.game.pushScreen { PolicyPickerScreen(worldScreen.selectedCiv, worldScreen.canChangeState) }
                }
            }
            if (!civView.isDefeated() && !civView.isSpectator()
                && civView.getKnownCivs().any { it != civView && !it.isBarbarian() }) {
                list += CommandEntry("Diplomacy", "OtherIcons/DiplomacyW", KeyboardBinding.Diplomacy) {
                    worldScreen.game.pushScreen { DiplomacyScreen(worldScreen.selectedGameView.civView) }
                }
            }
            if (worldScreen.gameInfo.isEspionageEnabled() && worldScreen.selectedCiv.espionageManager.spyList.isNotEmpty()) {
                list += CommandEntry("Espionage", "OtherIcons/Espionage", KeyboardBinding.Espionage) {
                    if (worldScreen.bottomUnitTable.selectedSpy != null)
                        worldScreen.bottomUnitTable.selectSpy(null)
                    worldScreen.game.pushScreen { EspionageScreen(worldScreen.selectedCiv, worldScreen) }
                }
            }
            if (worldScreen.canUndo()) {
                list += CommandEntry("Undo", "OtherIcons/Undo", KeyboardBinding.Undo) {
                    worldScreen.restoreUndoCheckpoint()
                }
            }
            // WorldScreen.kt already binds KeyboardBinding.Civilopedia globally; do not double-bind F1 here
            list += CommandEntry("Civilopedia", "OtherIcons/Question", null) {
                worldScreen.openCivilopedia()
            }
            activeCommands = list
            rebuild()
        }

        fun setCollapsed(collapsed: Boolean) {
            if (isCollapsed != collapsed) {
                isCollapsed = collapsed
                rebuild()
            }
        }

        private fun rebuild() {
            clear()
            keyShortcuts.clear()
            if (activeCommands.isEmpty()) {
                pack()
                return
            }
            if (isCollapsed) {
                val moreButton = "More".toTextButton()
                moreButton.pad(4f, 10f, 2f, 10f)
                moreButton.onClick {
                    object : AnimatedMenuPopup(worldScreen.stage, moreButton) {
                        override fun createContentTable(): Table {
                            val table = super.createContentTable()!!
                            for (cmd in activeCommands) {
                                table.add(getButton(cmd.label, cmd.binding ?: KeyboardBinding.None) { cmd.onActivate() }).row()
                            }
                            return table
                        }
                    }
                }
                // Keep all command keyboard shortcuts active even while collapsed in the More menu
                for (cmd in activeCommands) {
                    if (cmd.binding != null) {
                        keyShortcuts.add(cmd.binding) {
                            com.unciv.ui.audio.SoundPlayer.play(cmd.sound)
                            cmd.onActivate()
                        }
                    }
                }
                add(moreButton).center().pad(4f, 2f, 4f, 2f)
            } else {
                for (cmd in activeCommands) {
                    val btn = Button(BaseScreen.skin)
                    btn.add(ImageGetter.getImage(cmd.iconPath)).size(20f).pad(4f)
                    if (cmd.binding != null) btn.onActivation(cmd.sound, cmd.binding) { cmd.onActivate() }
                    else btn.onActivation(cmd.sound) { cmd.onActivate() }
                    // Attach descriptive tooltip AFTER onActivation so binding tooltip doesn't overwrite it
                    btn.addTooltip(cmd.label, 24f, always = true, targetAlign = Align.bottom, tipAlign = Align.top, hideIcons = true)
                    add(btn).size(32f).pad(4f, 2f, 4f, 2f)
                }
            }
            pack()
        }
    }

    private class OverviewAndSupplyTable(worldScreen: WorldScreen) : Table(BaseScreen.skin) {
        val unitSupplyImage = ImageGetter.getImage("OtherIcons/ExclamationMark")
            .apply { color = Color.FIREBRICK }
        val unitSupplyCell: Cell<Actor?>

        init {
            unitSupplyImage.onClick {
                worldScreen.openEmpireOverview(EmpireOverviewCategories.Units)
            }

            val overviewButton = "Overview".toTextButton()
            overviewButton.onActivation(binding = KeyboardBinding.EmpireOverview) {
                worldScreen.openEmpireOverview()
            }

            unitSupplyCell = add()
            if (Hud3D.isActive) {
                overviewButton.pad(5f, 14f, 2f, 14f)
                add(overviewButton).pad(4f, 0f, 5f, 8f)
            } else add(overviewButton).pad(10f)
            pack()
        }

        fun update(worldScreen: WorldScreen) {
            val newVisible = worldScreen.selectedCiv.stats.getUnitSupplyDeficit() > 0
            if (newVisible == unitSupplyCell.hasActor()) return
            val warningSize = if (Hud3D.isActive) 30f else 50f
            if (newVisible) unitSupplyCell.setActor(unitSupplyImage)
                .size(warningSize).padLeft(if (Hud3D.isActive) 6f else 10f)
            else unitSupplyCell.setActor(null).size(0f).pad(0f)
            invalidate()
            pack()
        }
    }

    private class SelectedCivilizationTable(worldScreen: WorldScreen) : Table(BaseScreen.skin) {
        private var selectedCiv = ""
        // Instead of allowing tr() to insert the nation icon - we don't want it scaled with fontSizeMultiplier
        private var selectedCivIcon = Group()
        private val selectedCivIconCell: Cell<Group>
        private val selectedCivLabel = "".toLabel()

        private val menuButton = ImageGetter.getImage("OtherIcons/MenuIcon")
        private val menuButtonWrapper = Container(menuButton)
        private val menuButtonHitArea = ClickableCircle(Constants.headingFontSize * 2.25f)

        init {
            left()
            pad(if (Hud3D.isActive) 3f else 10f, 10f, if (Hud3D.isActive) 3f else 10f, 10f)

            menuButton.touchable = Touchable.disabled
            menuButtonWrapper.size(Constants.headingFontSize * if (Hud3D.isActive) 1.2f else 1.5f)
            menuButtonWrapper.center()
            menuButtonHitArea.onActivation(binding = KeyboardBinding.Menu) { WorldScreenMenuPopup(worldScreen) }
            menuButtonHitArea.onRightClick { WorldScreenMenuPopup(worldScreen, true) }

            val onNationClick = {
                worldScreen.openCivilopedia(worldScreen.selectedCiv.nation.makeLink())
            }
            selectedCivLabel.setFontSize(if (Hud3D.isActive) 20 else Constants.headingFontSize)
            selectedCivLabel.onClick(onNationClick)
            selectedCivIcon.onClick(onNationClick)

            add(menuButtonWrapper)
            addActor(menuButtonHitArea) // Will be positioned over menuButtonWrapper in [update]
            selectedCivIconCell = add(selectedCivIcon).padLeft(Constants.defaultFontSize / 1.5f)
            add(selectedCivLabel).padTop(10f - Fonts.getDescenderHeight(Constants.headingFontSize))
                .padLeft(Constants.defaultFontSize / 2.0f)
            pack()
        }

        fun update(worldScreen: WorldScreen) {
            val newCiv = worldScreen.selectedCiv.civID
            if (this.selectedCiv == newCiv) return
            this.selectedCiv = newCiv

            selectedCivIcon = ImageGetter.getNationPortrait(worldScreen.selectedCiv.nation, 25f)
            selectedCivIconCell.setActor(selectedCivIcon)
            selectedCivLabel.setText(newCiv.tr(hideIcons = true))
            invalidate()
            pack()
            menuButtonHitArea.center(menuButtonWrapper)
            menuButtonHitArea.moveBy(menuButtonWrapper.x, menuButtonWrapper.y)
        }
    }

    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, parentAlpha)
    override fun hit(x: Float, y: Float, touchable: Boolean): Actor? = super.hit(x, y, touchable)
}
