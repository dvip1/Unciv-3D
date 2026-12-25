package com.unciv.ui.popups.options

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.AppInfo
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.ui.screens.civilopediascreen.FormattedLine
import com.unciv.ui.screens.civilopediascreen.MarkupRenderer

/** The version and links to find out more */
internal object AboutTab {
    fun asTable() = Table().apply { renderTo(this) }

    private fun renderTo(table: Table) {
        table.pad(20f)
        val lines = sequence {
            yield(FormattedLine(extraImage = "banner", imageSize = 240f, centered = true))
            yield(FormattedLine())
            yield(FormattedLine("{Version}: ${AppInfo.version}", link = "${AppInfo.repoURL}releases"))
            yield(FormattedLine("See online Readme", link = "${AppInfo.repoURL}#readme"))
            yield(FormattedLine("Visit repository", link = AppInfo.repoURL))
            yield(FormattedLine())
            yield(FormattedLine("Based on Unciv [${UncivGame.VERSION.text}]", link = Constants.uncivRepoURL))
            yield(FormattedLine("Visit Unciv's wiki", link = Constants.wikiURL))
        }
        MarkupRenderer.renderTo(table, lines.asIterable())
    }
}
