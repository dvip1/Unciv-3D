package com.unciv.ui.screens.worldscreen.bottombar

import com.unciv.ui.screens.worldscreen.hud3d.HudLayout3D
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.DragListener
import com.badlogic.gdx.utils.Align
import com.unciv.GUI
import com.unciv.models.metadata.GameSettings
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.widgets.BasicTileInfo
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.utils.DebugUtils
import com.unciv.view.CivView
import com.unciv.view.TileView
import kotlin.math.roundToInt

class TileInfoTable(
    private val worldScreen: WorldScreen,
    override var civView: CivView = worldScreen.selectedGameView.civView
) : BasicTileInfo(
    worldScreen,
    civView,
    null,
    false,
    "WorldScreen/TileInfoTable", 1f, "WorldScreen/TileInfoTableBorder"
) {
    // For pick-up by UiElementDocsWriter
    // skinStrings.getUiBackground("WorldScreen/TileInfoTable")
    // skinStrings.getUiBackground("WorldScreen/TileInfoTableBorder")

    var position by worldScreen.game.settings::tileInfoPosition
    val showMinimap by worldScreen.game.settings::showMinimap

    init {
        touchable = Touchable.enabled
        if (!Hud3D.isActive) addListener(MoveDragListener())
    }

    override fun shouldBeVisible(tileView: TileView) = DebugUtils.VISIBLE_MAP || civView.hasExplored(tileView)

    override fun Table.addAdditionalContent(tileView: TileView) {
        val selectedUnit = worldScreen.bottomUnitTable.selectedUnit
        // Pure terrain/road/river movement preview on visible tiles (never inspects live unit occupancy or enemy ZoC, so invisible units cannot leak)
        if (selectedUnit != null && tileView.isShownVisible() && selectedUnit.getTile() != tileView && selectedUnit.getTile().aerialDistanceTo(tileView) == 1) {
            val isImpassableTerrain = tileView.isImpassible()
                || (selectedUnit.getBaseUnit().isWaterUnit && tileView.isLand && !tileView.isCityCenter())
            val costText = if (isImpassableTerrain) "Impassable for [${selectedUnit.name}]".tr()
            else {
                val fromTile = selectedUnit.getTile()
                val bothRoads = fromTile.getShownRoadStatus() != com.unciv.logic.map.tile.RoadStatus.None
                    && !fromTile.isShownRoadPillaged()
                    && tileView.getShownRoadStatus() != com.unciv.logic.map.tile.RoadStatus.None
                    && !tileView.isShownRoadPillaged()
                val cost = if (bothRoads) {
                    if (fromTile.getShownRoadStatus() == com.unciv.logic.map.tile.RoadStatus.Railroad
                        && tileView.getShownRoadStatus() == com.unciv.logic.map.tile.RoadStatus.Railroad) 1f / 3f
                    else 0.5f
                } else {
                    (tileView.getAllTerrains().maxOfOrNull { it.movementCost } ?: 1).toFloat()
                }
                val formatted = if (kotlin.math.abs(cost - cost.roundToInt()) < 0.05f) cost.roundToInt().toString() else "%.1f".format(cost)
                "${"Movement cost".tr()}: $formatted${Fonts.movement}"
            }
            add(costText.toLabel(fontSize = 15, hideIcons = true)).colspan(2).padTop(3f).row()
        }
        if (DebugUtils.VISIBLE_MAP)
            add(tileView.position().toPrettyString().toLabel()).colspan(2).pad(5f)
        if (DebugUtils.SHOW_TILE_IMAGE_LOCATIONS){
            val imagesString = "Images: " + worldScreen.mapHolder.tileGroups[tileView]!!.layerTerrain.tileBaseImages.joinToString{"\n"+it.name}
            add(imagesString.toLabel())
        }
    }

    internal fun setPosition() {
        if (Hud3D.isActive) return HudLayout3D(worldScreen).placeMinimapAndTileInfo()
        val x: Float
        val y: Float
        val isBottom = position == GameSettings.WidgetPosition.Bottom
        if (showMinimap) {
            x = stage.width - (if (isBottom) worldScreen.minimapWrapper.width + 5f else 0f)
            y = if (isBottom) 0f else worldScreen.minimapWrapper.height + 5f
        } else {
            x = stage.width
            y = 0f
        }
        setPosition(x, y, Align.bottomRight)
    }

    internal fun getCoveredNotificationsBottom() = when {
        position == GameSettings.WidgetPosition.Right -> height + y
        showMinimap -> worldScreen.minimapWrapper.height
        else -> height
    }

    override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, parentAlpha)

    private inner class MoveDragListener : DragListener() {
        private var dragged = false
        override fun touchDragged(event: InputEvent, x: Float, y: Float, pointer: Int) {
            super.touchDragged(event, x, y, pointer)
            if (!isDragging) return
            dragged = true
            this@TileInfoTable.setPosition(event.stageX, event.stageY, Align.center)
        }
        override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) {
            if (dragged) event.stop()
            super.touchUp(event, x, y, pointer, button)
            if (dragged) {
                position = if (event.stageY > stage.width - event.stageX) GameSettings.WidgetPosition.Right
                    else GameSettings.WidgetPosition.Bottom
                setPosition()
                worldScreen.shouldUpdate = true  // full update so the notification scroll can adapt
            }
        }
    }
}
