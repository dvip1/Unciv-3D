package com.unciv.ui.screens.cityscreen

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.math.Vector2
import com.unciv.models.ruleset.Building
import com.unciv.models.ruleset.IConstruction
import com.unciv.models.ruleset.INonPerpetualConstruction
import com.unciv.models.ruleset.PerpetualConstruction
import com.unciv.models.ruleset.unit.BaseUnit
import com.unciv.models.stats.Stat
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.unciv.ui.screens.worldscreen.hud3d.PanelShape
import com.unciv.view.CityView

/** Everything about a construction, shown beside the [CityProductionPanel] while the mouse is over it */
internal class ConstructionInfoCard(private val cityScreen: CityScreen) : Table() {
    private val cityView get() = cityScreen.cityView

    init {
        background = PanelShape.Popup.create(14f, 12f)
        touchable = Touchable.disabled
    }

    /** @param hint What a click does, may be empty */
    fun show(construction: IConstruction, panel: Actor, row: Actor, hint: String) {
        clear()
        val header = Table()
        header.add(ImageGetter.getConstructionPortrait(construction.name, 44f)).padRight(10f)
        val title = Table()
        title.add(construction.name.toLabel(Hud3D.brightGold, 20, hideIcons = true)).left().row()
        title.add(getCosts(construction).toLabel(Hud3D.ivory, 15)).left()
        header.add(title).growX().left()
        add(header).growX().row()
        addSeparator(Hud3D.line).pad(8f, 0f, 8f, 0f)
        addText(getDescription(cityView, construction), Hud3D.ivory)
        val queue = cityView.constructions.constructionQueue
        if (construction is INonPerpetualConstruction && !cityView.constructions.canAddToQueue(construction, queue)) {
            val problems = cityView.constructions.getRejectionReasons(construction, queue).filter { it.isImportantRejection() }.map { it.errorMessage }.toSet()
            for (problem in problems) addText(problem.tr(), CityProductionPanel.WARNING)
        }
        if (hint.isNotEmpty()) addText(hint.tr(), Hud3D.gold)
        pack()

        val stage = cityScreen.stage
        stage.addActor(this)
        val top = row.localToStageCoordinates(Vector2(0f, row.height)).y
        setPosition(panel.x + panel.width + CityScreen.GAP_3D,
            (top - height).coerceAtMost(stage.height - CityScreen.GAP_3D - height).coerceAtLeast(CityScreen.GAP_3D))
    }

    /** @param text Already translated */
    private fun addText(text: String, color: com.badlogic.gdx.graphics.Color) {
        if (text.isBlank()) return
        val label = "".toLabel(color, 15)
        label.setText(text)
        label.wrap = true
        add(label).width(WIDTH).left().padBottom(6f).row()
    }

    private fun getCosts(construction: IConstruction): String {
        if (construction !is INonPerpetualConstruction) return cityView.getProductionTooltip(construction as PerpetualConstruction).trim()
        val parts = arrayListOf("${cityView.getConstructionProductionCost(construction)}${Fonts.production}")
        parts += CityProductionPanel.formatTurns(cityView.constructions.turnsToConstruction(construction.name))
        for (stat in Stat.statsUsableToBuy) if (cityView.canBePurchasedWithStat(construction, stat))
            cityView.constructions.getStatBuyCost(construction, stat)?.let { parts += "${it}${stat.character}" }
        return parts.joinToString("   ")
    }

    companion object {
        private const val WIDTH = 340f

        /** @return Already translated */
        fun getDescription(cityView: CityView, construction: IConstruction): String = when (construction) {
            is BaseUnit -> cityView.getUnitDescription(construction)
            is Building -> cityView.getBuildingDescription(construction)
            is PerpetualConstruction.StatConversion -> construction.description.replace("[rate]", "[${cityView.getConversionRate(construction)}]").tr()
            is PerpetualConstruction -> construction.description.tr()
            else -> ""
        }
    }
}
