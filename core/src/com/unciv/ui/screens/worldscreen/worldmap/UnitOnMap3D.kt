package com.unciv.ui.screens.worldscreen.worldmap

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.unciv.view.ForeignMapUnitView
import com.unciv.view.isMoving
import com.unciv.view.isCivilian

/**
 *  Takes the place of a unit's 2D image where [WorldMapRenderer3D] has a model for it.
 *
 *  Draws nothing by itself. All animations of 2D images - moving, attacking, flashing red - work on it unchanged,
 *  and [WorldMapProjection3D] tells the renderer each frame where that has brought it.
 */
class UnitOnMap3D(
    /** As given by [WorldMapRenderer3D.getUnitModel] */
    val model: String,
    unit: ForeignMapUnitView,
    val outerColor: Color,
    val innerColor: Color
) : Actor() {
    val id = unit.id
    private val isCivilian = unit.isCivilian()
    var health = unit.unitHealth
        private set
    var spot = Spot.Center
        private set
    /** Building an improvement. Only known of one's own units. */
    var isWorking = false
        private set

    /** Where on its tile a unit stands, relative to the center, in the renderer's coordinates */
    enum class Spot(val x: Float, val y: Float, val scale: Float) {
        Center(0f, 0f, 1f),
        /** A military unit sharing the tile with a civilian */
        Back(-0.10f, 0.13f, 0.92f),
        /** That civilian */
        Front(0.34f, -0.42f, 0.95f),
        /** Before the gates of a city */
        Gate(-0.16f, -0.66f, 0.78f), GateRight(0.36f, -0.60f, 0.80f)
    }

    fun update(unit: ForeignMapUnitView) {
        val tile = unit.getTile()
        health = unit.unitHealth
        isWorking = isCivilian && tile.improvementInProgress != null && unit.tryGetMapUnitView()?.isMoving() == false
        val isSharingTile = tile.civilianUnit != null && tile.militaryUnit != null
        spot = when {
            tile.isCityCenter() -> if (isCivilian && isSharingTile) Spot.GateRight else Spot.Gate
            !isSharingTile -> Spot.Center
            else -> if (isCivilian) Spot.Front else Spot.Back
        }
    }

    // The renderer's coordinates are those of HexMath.hex2WorldCoords

    /** Where it is, which can be between tiles */
    var worldX = 0f
        internal set
    var worldY = 0f
        internal set
    /** Added to the above while attacking */
    var attackX = 0f
        internal set
    var attackY = 0f
        internal set
}
