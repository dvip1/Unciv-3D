package com.unciv.ui.popups.options

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.ui.components.widgets.TabbedPager
import com.unciv.ui.screens.basescreen.BaseScreen.Companion.skin

/**
 *  Common base for the page content Tables.
 *
 *  Provides the [OptionsPopupHelpers] functions and adds some shortcut accessors.
 *
 *  Shortcuts: [settings], [defaults], [game], [activePage]
 */
internal abstract class OptionsPopupTab(
    internal val optionsPopup: OptionsPopup,
) : Table(skin), TabbedPager.IPageExtensions, OptionsPopupHelpers {
    override val rightWidgetMinWidth by optionsPopup::rightWidgetMinWidth
    override val explanationsInRows by optionsPopup::explanationsInRows
    override val activePage by optionsPopup::activePage

    val settings by optionsPopup::settings
    /** For the `default` parameter of all functions adding options */
    val defaultSettings by optionsPopup::defaultSettings
    val game by optionsPopup::game

    private var isInitialized = false

    init {
        top().pad(2f, 0f, 10f, 10f)
        defaults().pad(5f)
    }

    /** Adds all content. Called when the page is shown for the first time, or while it is not on any stage to search in it. */
    open fun lateInitialize() {
        isInitialized = true
    }

    override fun activated(index: Int, caption: String, pager: TabbedPager) {
        if (!isInitialized) lateInitialize()
    }

    /** The options that belong to this page and thus are reset together */
    open fun getOptionRows(): List<OptionRow> = collectOptionRows()

    fun getRowsForSearch(): List<OptionRow> {
        if (!isInitialized) lateInitialize()
        return getOptionRows()
    }

    open fun subSelect(select: String?) {}
}
