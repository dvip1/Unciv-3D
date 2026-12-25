package com.unciv.ui.screens.cityscreen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Cell
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.utils.Align
import com.unciv.models.UncivSound
import com.unciv.models.ruleset.Building
import com.unciv.models.ruleset.Building.BuildingType
import com.unciv.models.ruleset.IConstruction
import com.unciv.models.ruleset.INonPerpetualConstruction
import com.unciv.models.ruleset.PerpetualConstruction
import com.unciv.models.ruleset.RejectionReasonType
import com.unciv.models.ruleset.unit.BaseUnit
import com.unciv.models.translations.tr
import com.unciv.ui.audio.SoundPlayer
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.AutoScrollPane
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.AnimatedMenuPopup.Companion.addContextMenu
import com.unciv.ui.popups.CityScreenConstructionMenu
import com.unciv.ui.popups.ToastPopup
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.unciv.ui.screens.worldscreen.hud3d.PanelShape
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread
import kotlin.math.abs

/**
 *  Replaces the [CityConstructionsTable] while the interface is that of [Hud3D], and is made for a mouse:
 *  - A click builds something, pointing at it tells everything about it, a right click offers more.
 *  - The queue is always open, and reordered by dragging.
 *  - Whatever can't be built says why. If only another building is missing, a click queues both.
 */
internal class CityProductionPanel(private val cityScreen: CityScreen) : Table(), CityConstructionsWidget {
    override var selectedQueueEntry = -1
    override var isShown: Boolean
        get() = isVisible
        set(value) { isVisible = value }

    private val cityView get() = cityScreen.cityView
    private val constructions get() = cityView.constructions
    private val choices = CityConstructionChoices(cityScreen)
    private val buyButtons = BuyButtonFactory(cityScreen)

    private val title = Table()
    private val queueTable = Table()
    private val queuePane = AutoScrollPane(queueTable)
    private val choicesTable = Table()
    private val choicesPane = AutoScrollPane(choicesTable)
    private val queueCell: Cell<AutoScrollPane>
    private val infoCard = ConstructionInfoCard(cityScreen)
    /** The queue entry being dragged, whose place in the layout must not change meanwhile */
    private var dragged: QueueRow? = null
    /** Counts the requests for new choices, as they are gathered in the background and only the last one matters */
    private var requests = 0

    init {
        background = PanelShape.Panel.create(PADDING, PADDING)
        touchable = Touchable.enabled // Clicks must not reach the map behind
        top()
        queueTable.top()
        choicesTable.top()
        for (pane in listOf(queuePane, choicesPane)) {
            pane.setOverscroll(false, false)
            pane.setScrollingDisabled(true, false)
            pane.setFlickScroll(false) // Dragging is for the queue, and there's a mouse wheel
        }
        add(title).growX().row()
        addSeparator(Hud3D.line).padTop(4f).padBottom(4f)
        queueCell = add(queuePane).growX()
        row()
        addSeparator(Hud3D.line).padTop(4f).padBottom(4f)
        add(choicesPane).grow().row()
        keyShortcuts.add(KeyboardBinding.RaisePriority) { moveQueueEntry(selectedQueueEntry, selectedQueueEntry - 1) }
        keyShortcuts.add(KeyboardBinding.LowerPriority) { moveQueueEntry(selectedQueueEntry, selectedQueueEntry + 1) }
    }

    override fun getUpperWidth() = width
    override fun getLowerWidth() = width

    override fun addActorsToStage() {
        cityScreen.stage.addActor(this)
        setSize(CONTENT_WIDTH + 2 * PADDING, cityScreen.stage.height - 2 * CityScreen.GAP_3D)
        setPosition(CityScreen.GAP_3D, CityScreen.GAP_3D)
    }

    override fun update(selectedConstruction: IConstruction?) {
        updateTitle()
        if (dragged == null) updateQueue()
        val request = ++requests
        Concurrency.run("Construction info gathering - ${cityView.name}") {
            val gathered = choices.gather()
            launchOnGLThread { if (request == requests && stage != null) updateChoices(gathered) }
        }
    }

    private fun updateTitle() {
        title.clear()
        title.add("Production".toLabel(Hud3D.gold, TITLE_SIZE, hideIcons = true)).left().expandX()
        title.add(("+" + cityView.getCurrentCityStats().production.toInt()).toLabel(Hud3D.ivory)).right()
    }

    //region Queue

    private fun updateQueue() {
        val scrollY = queuePane.scrollY
        queueTable.clear()
        val queue = constructions.constructionQueue
        val current = queue.firstOrNull()
        if (current == null || current == PerpetualConstruction.Idle.name && queue.size == 1) {
            queueTable.add("Pick a construction".toLabel(Hud3D.brightGold, NAME_SIZE)).pad(10f).left().growX().row()
            if (selectedQueueEntry >= 0) selectedQueueEntry = -1
        } else {
            var cumulativeTurns = 0
            for ((index, name) in queue.withIndex()) {
                val itemConstruction = constructions.getConstruction(name)
                val itemTurns = if (itemConstruction is PerpetualConstruction) Int.MAX_VALUE
                else constructions.turnsToConstruction(
                    name,
                    useStoredProduction = constructions.isFirstConstructionOfItsKind(queue, index, name),
                    includeOverflow = (index == 0)
                )
                if (cumulativeTurns != Int.MAX_VALUE && itemTurns != Int.MAX_VALUE) cumulativeTurns += itemTurns
                else cumulativeTurns = Int.MAX_VALUE
                queueTable.add(QueueRow(queue, index, name, itemTurns, cumulativeTurns)).growX().row()
            }
        }
        queueTable.pack()
        queueCell.height(queueTable.prefHeight.coerceAtMost(cityScreen.stage.height * 0.42f))
        invalidateHierarchy()
        validate()
        queuePane.scrollY = scrollY
        queuePane.updateVisualScroll()
    }

    private inner class QueueRow(
        queue: List<String>,
        val index: Int,
        val constructionName: String,
        private val itemTurns: Int,
        private val cumulativeTurns: Int
    ) : Table() {
        private val construction = constructions.getConstruction(constructionName)
        private val canChange = cityScreen.canCityBeChanged()
        var wasDragged = false

        init {
            touchable = Touchable.enabled
            pad(3f, 4f, 3f, 4f)
            val isCurrent = index == 0
            val grip = if (canChange && queue.size > 1) getGrip() else null
            val portraitSize = if (isCurrent) 40f else 24f
            val removeButton = if (canChange) getRemoveButton() else null
            if (grip != null) add(grip).padRight(6f)
            add(ImageGetter.getConstructionPortrait(constructionName, portraitSize)).padRight(8f)
            val text = Table()
            text.add(constructionName.toLabel(Hud3D.ivory, if (isCurrent) TITLE_SIZE else NAME_SIZE, hideIcons = true).apply { setEllipsis(true) }).growX().minWidth(0f).left()
            text.add(getTurns(queue).toLabel(Hud3D.ivory, NAME_SIZE)).right()
            if (isCurrent && construction is INonPerpetualConstruction) {
                val done = constructions.getWorkDone(constructionName)
                val cost = cityView.getConstructionProductionCost(construction)
                text.row()
                val progress = "$done/$cost".toLabel(MUTED, SMALL_SIZE)
                // Bars can't shrink, so this takes what all the others leave
                val barWidth = CONTENT_WIDTH - padLeft - padRight - portraitSize - 8f - progress.prefWidth - 8f -
                    (if (grip == null) 0f else grip.prefWidth + 6f) - (if (removeButton == null) 0f else removeButton.prefWidth + 6f)
                text.add(getBar(barWidth, 7f, done / cost.coerceAtLeast(1).toFloat(), Hud3D.gold)).left().padTop(3f)
                text.add(progress).right().padTop(2f)
            }
            add(text).growX()
            if (removeButton != null) add(removeButton).padLeft(6f)

            val isSelected = index == selectedQueueEntry
            background = if (isSelected) SELECTED() else EMPTY()
            addListener(HoverListener(this, isSelected))
            onClick {
                if (wasDragged) return@onClick
                cityScreen.selectConstructionFromQueue(index)
                selectedQueueEntry = index
                cityScreen.updateAsync()
            }
            if (canChange) {
                addContextMenu { getMenu(this, construction) }
                if (queue.size > 1 && construction !is PerpetualConstruction) addListener(DragToReorder(this))
            }
        }

        private fun getTurns(queue: List<String>): String {
            if (construction is PerpetualConstruction) return Fonts.infinity.toString()
            val own = formatTurns(itemTurns)
            return if (index > 0 && cumulativeTurns != Int.MAX_VALUE && cumulativeTurns != itemTurns)
                "$own (${formatTurns(cumulativeTurns)})"
            else own
        }

        private fun getRemoveButton() = ImageGetter.getImage("OtherIcons/Close").run {
            color = MUTED
            val button = Table()
            button.add(this).size(11f).pad(6f)
            button.touchable = Touchable.enabled
            button.addListener(object : InputListener() {
                override fun enter(event: InputEvent?, x: Float, y: Float, pointer: Int, fromActor: Actor?) { this@run.color = WARNING }
                override fun exit(event: InputEvent?, x: Float, y: Float, pointer: Int, toActor: Actor?) { this@run.color = MUTED }
                // Neither select nor drag the row
                override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean { event.stop(); return true }
                override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, mouseButton: Int) {
                    event.stop()
                    if (button.hit(x, y, true) != null && mouseButton == 0) removeFromQueue()
                }
            })
            button
        }

        private fun removeFromQueue() {
            SoundPlayer.play(UncivSound.Click)
            if (constructions.constructionQueue.getOrNull(index) == constructionName && cityView.tryRemoveFromQueue(index, false))
                cityView.tryReassignPopulation()
            selectedQueueEntry = -1
            cityScreen.clearSelection()
            cityScreen.updateAsync()
        }
    }

    /** Three short lines, the usual sign for something that can be dragged */
    private fun getGrip() = Table().apply {
        repeat(3) { add(ImageGetter.getDot(MUTED)).size(9f, 1.5f).pad(1.2f).row() }
        color.a = 0.7f
    }

    private inner class DragToReorder(private val row: QueueRow) : InputListener() {
        private var startY = 0f
        private var grabbedAt = 0f
        private var rows = emptyList<QueueRow>()

        override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean {
            row.wasDragged = false
            startY = event.stageY
            grabbedAt = y
            return pointer == 0 && button == 0
        }

        override fun touchDragged(event: InputEvent, x: Float, y: Float, pointer: Int) {
            if (dragged == null) {
                if (abs(event.stageY - startY) < DRAG_THRESHOLD) return
                dragged = row
                row.wasDragged = true
                rows = queueTable.children.filterIsInstance<QueueRow>().sortedBy { it.index }
                row.background = SELECTED()
                row.toFront()
                infoCard.remove()
            }
            val pointerY = queueTable.stageToLocalCoordinates(Vector2(event.stageX, event.stageY)).y
            row.y = (pointerY - grabbedAt).coerceIn(-row.height / 2, queueTable.height - row.height / 2)
            // The others make room
            var top = queueTable.height
            for (other in getOrder()) {
                top -= other.height
                if (other !== row) other.y = top
            }
        }

        /** With the dragged row where it would be dropped now */
        private fun getOrder(): List<QueueRow> {
            val others = rows.filter { it !== row }
            val center = row.y + row.height / 2
            var top = queueTable.height
            val above = others.takeWhile { other ->
                top -= other.height
                // As if the dragged one wasn't there, or it would flicker between two places
                top + other.height / 2 > center + if (other.index > row.index) 0f else row.height / 2
            }
            return above + row + others.drop(above.size)
        }

        override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) {
            if (dragged !== row) return
            val target = getOrder().indexOf(row)
            dragged = null
            if (constructions.constructionQueue.getOrNull(row.index) != row.constructionName || target == row.index) updateQueue()
            else moveQueueEntry(row.index, target)
        }
    }

    private fun moveQueueEntry(from: Int, to: Int) {
        val queue = constructions.constructionQueue
        if (!cityScreen.canCityBeChanged() || from !in queue.indices || to !in queue.indices) return
        if (cityView.tryMoveEntry(from, to)) {
            SoundPlayer.play(UncivSound.Click)
            selectedQueueEntry = to
            cityScreen.selectConstructionFromQueue(to)
            cityView.tryReassignPopulation()
        } else ToastPopup(getMoveProblem(queue, from, to), cityScreen)
        updateQueue()
        cityScreen.updateAsync()
    }

    private fun getMoveProblem(queue: List<String>, from: Int, to: Int): String {
        val moved = queue.toMutableList().apply { add(to, removeAt(from)) }
        for ((index, name) in moved.withIndex()) {
            val needed = (constructions.getConstruction(name) as? Building)?.requiredBuilding ?: continue
            val neededLater = moved.drop(index + 1).firstOrNull { it == needed || (constructions.getConstruction(it) as? Building)?.replaces == needed } ?: continue
            return "[$name] can only be built after [$neededLater]"
        }
        return "[${queue.last()}] never ends, so nothing can come after it"
    }

    //endregion
    //region Choices

    private class Category(val title: String, val key: KeyboardBinding) { val rows = ArrayList<Table>() }

    private fun updateChoices(gathered: List<ConstructionButtonDTO>) {
        val scrollY = choicesPane.scrollY
        infoCard.remove()
        choicesTable.clear()
        val units = Category("Units", KeyboardBinding.BuildUnits)
        val buildings = Category("Buildings", KeyboardBinding.BuildBuildings)
        val wonders = Category("Wonders", KeyboardBinding.BuildWonders)
        val nationalWonders = Category("National Wonders", KeyboardBinding.BuildNationalWonders)
        val projects = Category("International Projects", KeyboardBinding.BuildInternationalProjects)
        val other = Category("Other", KeyboardBinding.BuildOther)
        val disabled = Category("Disabled", KeyboardBinding.BuildDisabled)
        val disabledNames = cityView.getDisabledConstructions()
        val queue = constructions.constructionQueue
        // What can be built comes first
        for (choice in gathered.map { Choice(it, queue) }.sortedBy { it.isBlocked }) {
            val construction = choice.construction
            val category = when {
                construction.name in disabledNames -> disabled
                construction is BaseUnit -> units
                construction is Building -> when (construction.type) {
                    BuildingType.Wonder -> wonders
                    BuildingType.NationalWonder -> nationalWonders
                    BuildingType.InternationalProject -> projects
                    else -> buildings
                }
                else -> other
            }
            category.rows += getChoiceRow(choice)
        }
        for (category in listOf(units, buildings, wonders, nationalWonders, projects, other, disabled)) addCategory(category)
        choicesTable.pack()
        choicesPane.validate()
        choicesPane.scrollY = scrollY
        choicesPane.updateVisualScroll()
    }

    private fun addCategory(category: Category) {
        if (category.rows.isEmpty()) return
        val isOpen = isCategoryOpen[category.title] ?: (category.title != "Disabled")
        val header = Table()
        header.touchable = Touchable.enabled
        val arrow = ImageGetter.getImage("OtherIcons/BackArrow").apply {
            color = Hud3D.gold
            setSize(9f, 9f)
            setOrigin(Align.center)
            rotation = if (isOpen) 90f else 180f
        }
        header.add(category.title.toLabel(Hud3D.gold, NAME_SIZE, hideIcons = true)).left().padRight(8f)
        header.add(ImageGetter.getDot(Hud3D.line)).height(1f).growX().padRight(8f)
        if (!isOpen) header.add(category.rows.size.tr().toLabel(MUTED, SMALL_SIZE)).padRight(6f)
        header.add(arrow).size(9f)
        header.onActivation {
            isCategoryOpen[category.title] = !isOpen
            cityScreen.updateAsync()
        }
        header.keyShortcuts.add(category.key)
        choicesTable.add(header).growX().pad(6f, 4f, 3f, 4f).row()
        if (isOpen) for (row in category.rows) choicesTable.add(row).growX().row()
    }

    /** @property before What else has to be queued first */
    private inner class Choice(dto: ConstructionButtonDTO, queue: List<String>) {
        val construction = dto.construction
        val resources = dto.resourcesRequired.orEmpty() + cityView.getStockpiledResourceRequirements(construction)
        val canBeAdded = choices.canAddToQueue(construction)
        val before: List<Building> = if (canBeAdded || construction !is Building || !cityScreen.canCityBeChanged()) emptyList()
            else constructions.getBuildingsToQueueBefore(construction, queue).orEmpty()
        val rejection = dto.rejectionReason?.takeIf { !canBeAdded && before.isEmpty() }
        val isBlocked = !canBeAdded && before.isEmpty()
        val problem = when {
            !isBlocked -> null
            construction.name in queue && construction !is BaseUnit -> "Already in the queue"
            rejection != null -> rejection.errorMessage
            else -> cityScreen.getProblemWithChanges() ?: "The queue is full".takeIf { constructions.isQueueFull() }
        }
    }

    private fun getChoiceRow(choice: Choice): Table {
        val construction = choice.construction
        val row = Table()
        row.touchable = Touchable.enabled
        row.background = EMPTY()
        row.pad(3f, 4f, 3f, 4f)
        val icon = ImageGetter.getConstructionPortrait(construction.name, 30f)
        if (choice.isBlocked) icon.color.a = 0.45f
        row.add(icon).padRight(8f)

        val text = Table()
        text.add(construction.name.toLabel(if (choice.isBlocked) MUTED else Hud3D.ivory, NAME_SIZE, hideIcons = true).apply { setEllipsis(true) }).growX().minWidth(0f).left().row()
        val (line, lineColor) = when {
            choice.problem != null -> choice.problem.tr() to WARNING
            choice.before.isNotEmpty() -> "Together with [${choice.before.joinToString { it.name.tr() }}]".tr() to Hud3D.gold
            else -> getGains(construction) to MUTED
        }
        if (line.isNotEmpty())
            text.add("".toLabel(lineColor, SMALL_SIZE).apply { setText(line); wrap = choice.problem != null; if (!wrap) setEllipsis(true) })
                .growX().minWidth(0f).left()
        row.add(text).growX()

        for ((resource, amount) in choice.resources) {
            row.add(amount.tr().toLabel(if (choice.rejection?.type == RejectionReasonType.ConsumesResources) WARNING else MUTED, SMALL_SIZE)).padLeft(4f)
            row.add(ImageGetter.getResourcePortrait(resource, 14f)).padLeft(1f)
        }
        if (construction is INonPerpetualConstruction) {
            if (choice.rejection?.type != RejectionReasonType.CanOnlyBePurchased && !choice.isBlocked)
                row.add(formatTurns(constructions.turnsToConstruction(construction.name)).toLabel(Hud3D.ivory, NAME_SIZE)).padLeft(6f).right()
            for (button in buyButtons.getSmallBuyButtons(construction)) row.add(button).padLeft(6f).width(66f)
        }

        val listener = HoverListener(row, false) { isOver ->
            if (isOver && dragged == null) infoCard.show(construction, this, row, getHint(choice)) else infoCard.remove()
        }
        row.addListener(listener)
        row.onClick(UncivSound.Silent) { build(choice) }
        if (cityScreen.canCityBeChanged()) row.addContextMenu { infoCard.remove(); getMenu(row, construction) }
        return row
    }

    private fun build(choice: Choice) {
        infoCard.remove()
        selectedQueueEntry = -1
        val construction = choice.construction
        if (choice.canBeAdded) choices.addToQueue(construction)
        else if (choice.before.isNotEmpty()) {
            val building = construction as Building
            if (building.hasCreateOneImprovementUnique()) {
                // Start tile-picking mode directly (bypassing canAddToQueue prerequisite check);
                // CityScreen.tileGroupOnClick will atomically queue prerequisites + building
                cityScreen.startPickTileForCreatesOneImprovement(building, com.unciv.models.stats.Stat.Gold, false)
            } else if (cityView.tryAddToQueueWithRequirements(building)) {
                SoundPlayer.play(choices.getSound(building))
                cityView.tryReassignPopulation()
            } else return
        } else return
        cityScreen.updateAsync()
    }

    private fun getHint(choice: Choice): String = when {
        choice.before.isNotEmpty() -> "Click to queue [${(choice.before.map { it.name } + choice.construction.name).joinToString { it.tr() }}]"
        choice.canBeAdded -> "Click to build, right click for more"
        else -> ""
    }

    private fun getGains(construction: IConstruction): String = when (construction) {
        is Building -> {
            val flatStats = cityView.getBuildingStats(construction)
                .filter { kotlin.math.abs(it.value) >= 0.05f }
                .joinToString("  ") {
                    val sign = if (it.value > 0) "+" else ""
                    val num = if (kotlin.math.abs(it.value - it.value.toInt()) < 0.05f) it.value.toInt().toString()
                        else "%.1f".format(it.value)
                    "$sign$num${it.key.character}"
                }
            val pctBonus = cityView.getBuildingStatPercentageBonuses(construction).filter { kotlin.math.abs(it.value) >= 0.05f }
                .joinToString("  ") {
                    val sign = if (it.value > 0) "+" else ""
                    val num = if (kotlin.math.abs(it.value - it.value.toInt()) < 0.05f) it.value.toInt().toString()
                        else "%.1f".format(it.value)
                    "$sign$num%${it.key.character}"
                }
            val combined = listOf(flatStats, pctBonus).filter { it.isNotEmpty() }.joinToString("  ")
            combined.ifEmpty { getFirstEffect(construction) }
        }
        is BaseUnit -> listOfNotNull(
            construction.strength.takeIf { it > 0 }?.let { "$it${Fonts.strength}" },
            construction.rangedStrength.takeIf { it > 0 }?.let { "$it${Fonts.rangedStrength}" },
            construction.movement.takeIf { it > 0 }?.let { "$it${Fonts.movement}" }
        ).joinToString("  ")
        is PerpetualConstruction -> cityView.getProductionTooltip(construction).trim()
        else -> ""
    }

    private val firstEffects = HashMap<String, String>()

    private fun getFirstEffect(building: Building) = firstEffects.getOrPut(building.name) {
        if (building.cityStrength > 0) return@getOrPut "+${building.cityStrength.toInt()}${Fonts.strength}"
        val uninteresting = setOf(building.type.text.tr(), "{Maintenance cost}: ${building.maintenance} {Gold}".tr())
        ConstructionInfoCard.getDescription(cityView, building).lineSequence().firstOrNull { it.isNotBlank() && it !in uninteresting }.orEmpty()
    }

    private fun getMenu(row: Actor, construction: IConstruction) = CityScreenConstructionMenu(cityScreen.stage, row, cityView, construction) {
        cityView.tryReassignPopulation()
        cityScreen.updateAsync()
    }

    //endregion

    private inner class HoverListener(private val row: Table, private val isSelected: Boolean, private val onHover: (Boolean) -> Unit = {}) : InputListener() {
        override fun enter(event: InputEvent, x: Float, y: Float, pointer: Int, fromActor: Actor?) {
            if (pointer != -1 || fromActor != null && fromActor.isDescendantOf(row)) return
            if (!isSelected && dragged == null) row.background = HOVERED()
            onHover(true)
        }
        override fun exit(event: InputEvent, x: Float, y: Float, pointer: Int, toActor: Actor?) {
            if (pointer != -1 || toActor != null && toActor.isDescendantOf(row)) return
            if (!isSelected && dragged == null) row.background = EMPTY()
            onHover(false)
        }
    }

    internal companion object {
        const val CONTENT_WIDTH = 330f
        const val PADDING = 10f
        const val TITLE_SIZE = 18
        const val NAME_SIZE = 16
        const val SMALL_SIZE = 13
        private const val DRAG_THRESHOLD = 8f
        val MUTED: Color = Hud3D.ivory.cpy().apply { a = 0.62f }
        val WARNING: Color = Color.valueOf("#e79a80")
        private val isCategoryOpen = HashMap<String, Boolean>()

        // Tables may change the padding of their background, so each gets its own
        private fun tinted(color: String): Drawable = ImageGetter.getWhiteDotDrawable().tint(Color.valueOf(color))
        private fun EMPTY() = tinted("#00000000")
        private fun HOVERED() = tinted("#f0d48c22")
        private fun SELECTED() = tinted("#c5a56644")

        fun formatTurns(turns: Int) = (if (turns > 999) Fonts.infinity.toString() else turns.tr()) + Fonts.turn

        fun getBar(width: Float, height: Float, fraction: Float, color: Color) = ImageGetter.ProgressBar(width, height, false)
            .setBackground(Color.valueOf("#0b131d")).setProgress(color, fraction.coerceIn(0f, 1f))
    }
}
