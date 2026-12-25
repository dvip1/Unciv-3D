package com.unciv.ui.popups.options

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.models.metadata.GameSettings
import com.unciv.ui.components.extensions.center
import com.unciv.ui.components.extensions.enableUnless
import com.unciv.ui.components.extensions.getCloseButton
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onChange
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.AutoScrollPane
import com.unciv.ui.components.widgets.TabbedPager
import com.unciv.ui.components.widgets.UncivTextField
import com.unciv.ui.images.IconTextButton
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.mainmenuscreen.MainMenuScreen
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D

/**
 * The Options (Settings) Popup
 *
 * Where there is room, a list of the pages is at the left, and an explanation of the option under the mouse at the right.
 * Small and upright screens get tabs at the top, and explanations below the options.
 *
 * @param screen The caller - note if this is a [WorldScreen] or [MainMenuScreen] they will be rebuilt when major options change.
 */
//region Fields
class OptionsPopup(
    screen: BaseScreen,
    private val selectPage: OptionsPopupPages = defaultPage,
    internal val withDebug: Boolean = false,
    private val onClose: () -> Unit = {},
    private val subSelect: String? = null
) : Popup(screen.stage, /** [TabbedPager] handles scrolling */ scrollable = Scrollability.None, maxSizePercentage = 0.96f), OptionsPopupHelpers {

    val game = screen.game
    val settings = screen.game.settings
    /** What all options are before anyone changes them */
    internal val defaultSettings by lazy { GameSettings() }
    val tabs: TabbedPager
    private val pageIndex = LinkedHashMap<OptionsPopupPages, OptionsPopupTab>()
    override val activePage get() = pageIndex.keys.elementAtOrNull(tabs.activePage) ?: pageBeforeSearch
    override val rightWidgetMinWidth: Float
    override val explanationsInRows: Boolean
    internal val tabMinWidth: Float

    private val hasSideList: Boolean
    private val pageButtons = LinkedHashMap<OptionsPopupPages, Button>()
    private val explanationTable = Table()
    private var explainedRow: OptionRow? = null
    private val resetButton = "Reset this page".toTextButton()

    private val searchField = UncivTextField("Search")
    private val searchResults = OptionsSearchResults(this)
    private var pageBeforeSearch = selectPage

    /** While `true`, only remember that a [reload][reloadWorldAndOptions] is due */
    internal var isResetting = false
    internal var needsReload = false

    //endregion

    /** To look the same after a [reload][reloadWorldAndOptions] */
    private class Position(val page: OptionsPopupPages, val scrollY: Float, val searchText: String)

    companion object {
        val defaultPage = OptionsPopupPages.Gameplay
        private var rememberedPosition: Position? = null

        private const val SIDE_LIST_WIDTH = 190f
        private const val EXPLANATION_WIDTH = 280f
    }

    init {
        clickBehindToClose = true

        if (settings.addCompletedTutorialTask("Open the options table"))
            (screen as? WorldScreen)?.shouldUpdate = true

        innerTable.pad(0f)

        val stageWidth = screen.stage.width
        val stageHeight = screen.stage.height
        hasSideList = !screen.isPortrait() && stageWidth >= 760f
        val hasExplanations = hasSideList && stageWidth >= 1000f
        explanationsInRows = !hasExplanations
        rightWidgetMinWidth = if (stageWidth < 600f) 200f else 240f

        val height: Float
        if (hasSideList) {
            val width = (stageWidth * 0.94f).coerceAtMost(1140f)
            height = (stageHeight * 0.9f).coerceAtMost(690f) - 110f // title and buttons
            tabMinWidth = width - SIDE_LIST_WIDTH - (if (hasExplanations) EXPLANATION_WIDTH else 0f) - 50f
        } else {
            height = 0.8f * stageHeight
            tabMinWidth = if (screen.isPortrait()) stageWidth - 20f else 0.8f * stageWidth
        }
        // Since all pages now initialize their content late, on activation, we can't measure their preferred size anymore -> use fixed sizes
        tabs = TabbedPager(
            tabMinWidth, tabMinWidth, height, height,
            headerFontSize = 21, backgroundColor = Color.CLEAR, capacity = OptionsPopupPages.entries.size,
            showHeader = !hasSideList
        )

        for (page in OptionsPopupPages.entries) {
            if (!page.visible(withDebug)) continue
            val content = page.getContent(this)
            tabs.addPage(page.label, content, page.getIcon(settings.language), 24f)
            pageIndex[page] = content
        }

        if (hasSideList) buildWithSideList(height, hasExplanations)
        else {
            add(tabs).pad(0f).grow().row()
            tabs.decorateHeader(getCloseButton { close() })
        }

        pack() // Needed to show the background.
        center(screen.stage)
    }

    private fun buildWithSideList(height: Float, hasExplanations: Boolean) {
        // Not one of the pages to choose, but shown like one
        tabs.addPage("Search", searchResults)

        val title = Table()
        title.add("Options".toLabel(Hud3D.brightGold, 24)).expandX().left().padLeft(10f)
        title.add(searchField).width(260f).padRight(16f)
        title.add(getCloseButton { close() })
        add(title).growX().pad(8f, 14f, 6f, 10f).row()
        addSeparator(Hud3D.line, height = 1f).pad(0f)

        val sideList = Table()
        sideList.top().defaults().growX().padBottom(4f)
        for (page in pageIndex.keys) {
            // Those for tinkering with the game itself
            if (page == OptionsPopupPages.ModCheck || page == OptionsPopupPages.Debug && OptionsPopupPages.ModCheck !in pageIndex)
                sideList.add(ImageGetter.getDot(Hud3D.line)).height(1f).pad(6f, 4f, 10f, 4f).row()
            val button = IconTextButton(page.label, page.getIcon(settings.language), 18)
            button.iconCell.size(22f).padLeft(4f).padRight(10f)
            button.labelCell.expandX().left()
            button.left()
            button.onClick {
                // Clears the search, unless it is what we are leaving anyway
                searchField.text = ""
                leaveSearch(page)
            }
            pageButtons[page] = button
            sideList.add(button).row()
        }

        val main = Table()
        main.add(AutoScrollPane(sideList).apply { setOverscroll(false, false) }).width(SIDE_LIST_WIDTH).growY().padRight(8f)
        main.add(ImageGetter.getDot(Hud3D.line)).width(1f).growY().padRight(8f)
        main.add(tabs).width(tabMinWidth).height(height)
        if (hasExplanations) {
            main.add(ImageGetter.getDot(Hud3D.line)).width(1f).growY().padLeft(8f)
            explanationTable.top().left()
            main.add(explanationTable).width(EXPLANATION_WIDTH - 24f).growY().pad(6f, 16f, 6f, 8f)
        }
        add(main).pad(8f, 10f, 8f, 10f).row()

        addSeparator(Hud3D.line, height = 1f).pad(0f)
        val buttons = Table()
        resetButton.onClick(::askToReset)
        buttons.add(resetButton).height(36f).minWidth(160f).expandX().left()
        buttons.add("Done".toTextButton().onClick { close() }).height(36f).minWidth(160f)
        add(buttons).growX().pad(8f, 14f, 10f, 14f)

        tabs.onSelection { index, _, _ -> onPageSelected(index) }
        searchField.onChange { onSearchChanged() }
    }

    //region Pages

    private fun onPageSelected(index: Int) {
        val selected = pageIndex.keys.elementAtOrNull(index)
        for ((page, button) in pageButtons) Hud3D.markSelected(button, page == selected)
        val rows = getShownRows()
        resetButton.enableUnless(when {
            selected == null -> "Choose a page first"
            rows.none { it.default != null } -> "There is nothing to reset on this page"
            else -> null
        })
        showPageExplanation(selected)
    }

    /** Rebuilds a page to show current values */
    internal fun refreshPage(page: OptionsPopupPages) {
        val index = pageIndex.keys.indexOf(page)
        if (index < 0) return
        val content = page.getContent(this)
        pageIndex[page] = content
        tabs.replacePage(index, content)
    }

    private fun getShownRows() = pageIndex[pageIndex.keys.elementAtOrNull(tabs.activePage)]?.getOptionRows() ?: emptyList()

    private fun askToReset() {
        val rows = getShownRows().filter { it.default != null }
        ConfirmPopup(
            stageToShowOn, "Do you want to set all options on this page back to their defaults?", "Reset"
        ) { resetRows(rows) }.open(true)
    }

    internal fun resetRows(rows: List<OptionRow>) {
        isResetting = true
        needsReload = false
        try {
            for (row in rows) {
                val default = row.default ?: continue
                if (default.isChanged()) default.restore()
            }
        } finally { isResetting = false }
        settings.save()
        if (needsReload) reloadWorldAndOptions()
    }

    internal fun rememberPosition() {
        rememberedPosition = Position(activePage, tabs.pageScrollY, searchField.text)
    }

    //endregion
    //region Search

    /** New ones, independent of the pages */
    internal fun createSearchableRows(): Map<OptionsPopupPages, List<OptionRow>> =
        pageIndex.keys.filter { it.isSearchable }.associateWith { it.getContent(this).getRowsForSearch() }

    private fun isSearching() = hasSideList && tabs.activePage == pageIndex.size

    private fun onSearchChanged() {
        val words = searchField.text.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return leaveSearch(pageBeforeSearch)
        if (!isSearching()) {
            pageBeforeSearch = activePage
            searchResults.rowsByPage = createSearchableRows()
            tabs.selectPage(pageIndex.size)
        }
        searchResults.show(words)
        explainedRow = null
        showPageExplanation(null)
    }

    private fun leaveSearch(page: OptionsPopupPages) {
        // The rows of the results are other widgets than those of the pages, which show outdated values now
        if (isSearching()) pageIndex.keys.filter { it.isSearchable }.forEach(::refreshPage)
        pageBeforeSearch = page
        tabs.selectPage(pageIndex.keys.indexOf(page))
    }

    //endregion
    //region Explanations

    /** @param onlyIfShown Set to only update what is there already */
    internal fun showExplanation(row: OptionRow, onlyIfShown: Boolean = false) {
        if (onlyIfShown && row != explainedRow) return
        if (explanationsInRows) return
        explainedRow = row
        explanationTable.clear()
        addExplanationLine(row.text, Hud3D.brightGold, 20)
        val reason = row.blockedReason
        if (reason != null) addExplanationLine(reason, Color.valueOf("#e8a04c"))
        if (row.explanation.isNotEmpty()) addExplanationLine(row.explanation)
        val default = row.default
        if (default != null) addExplanationLine("{Default}: {${default.text}}", Hud3D.gold)
        if (row.note != null) addExplanationLine(row.note, Hud3D.gold)
    }

    private fun showPageExplanation(page: OptionsPopupPages?) {
        if (explanationsInRows) return
        explainedRow = null
        explanationTable.clear()
        addExplanationLine(page?.label ?: "Search", Hud3D.brightGold, 20)
        addExplanationLine(page?.explanation ?: "Finds options on all pages by their names and explanations.")
    }

    private fun addExplanationLine(text: String, color: Color = Hud3D.ivory, size: Int = 16) {
        val label = text.toLabel(color, size, hideIcons = true)
        label.wrap = true
        label.setAlignment(Align.topLeft)
        explanationTable.add(label).growX().padBottom(12f).row()
    }

    //endregion

    override fun close() {
        game.musicController.onChange(null)
        center(stageToShowOn)
        tabs.selectPage(-1, false)
        settings.save()
        onClose() // activate the passed 'on close' callback
        super.close()
    }

    override fun setVisible(visible: Boolean) {
        super.setVisible(visible)
        if (!visible) return
        if (tabs.activePage >= 0) return
        val position = rememberedPosition
        rememberedPosition = null
        pageIndex[selectPage]?.subSelect(subSelect)
        tabs.selectPage(pageIndex.keys.indexOf(selectPage).coerceAtLeast(0))
        if (position == null || position.page != selectPage) return
        if (position.searchText.isNotEmpty() && hasSideList) {
            searchField.text = position.searchText
            onSearchChanged()
        }
        validate()
        tabs.pageScrollY = position.scrollY
    }
}

/** All rows below this, no matter how deep */
internal fun Group.collectOptionRows(): List<OptionRow> {
    val result = ArrayList<OptionRow>()
    fun visit(actor: Actor) {
        if (actor is OptionRow) result.add(actor)
        else if (actor is Group) actor.children.forEach(::visit)
    }
    visit(this)
    return result
}

/** Shows rows of all pages that contain what the user is looking for */
internal class OptionsSearchResults(private val optionsPopup: OptionsPopup) : Table() {
    var rowsByPage: Map<OptionsPopupPages, List<OptionRow>> = emptyMap()

    init { top().pad(2f, 0f, 10f, 10f) }

    fun show(words: List<String>) {
        clearChildren()
        for ((page, rows) in rowsByPage) {
            val matching = rows.filter { it.matches(words) }
            if (matching.isEmpty()) continue
            optionsPopup.run { this@OptionsSearchResults.addHeader(page.label) }
            for (row in matching) add(row).growX().row()
        }
        if (!hasChildren()) add("No option found".toLabel(Color.LIGHT_GRAY)).pad(40f)
    }
}
