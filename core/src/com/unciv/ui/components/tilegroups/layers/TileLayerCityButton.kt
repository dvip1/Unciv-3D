package com.unciv.ui.components.tilegroups.layers

import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.unciv.view.CivView
import com.unciv.ui.components.tilegroups.citybutton.CityButton
import com.unciv.ui.components.tilegroups.TileGroup
import com.unciv.ui.components.tilegroups.WorldTileGroup
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapProjection3D
import com.unciv.utils.DebugUtils

class TileLayerCityButton(tileGroup: TileGroup, size: Float) : TileLayer(tileGroup, size) {

    private var cityButton: CityButton? = null

    // Per-city-tile wrapper Group so that CityButton.moveButtonDown/Up can still call
    // `parent.addAction(moveTo(...))` and have the action processed by the actable cityButtonMapLayer.
    private var cityButtonWrapper: Group? = null

    /** Additional parent of the [wrapper][cityButtonWrapper] for positioning it in 3D, unused in 2D */
    internal var anchor: WorldMapProjection3D.Anchor? = null
        private set

    /** 0 for the normal position, 1 after [moveDown] */
    internal fun getMovedDownFraction(): Float {
        val height = cityButton?.height ?: return 0f
        return if (height == 0f) 0f else (tileY - cityButtonWrapper!!.y) / height
    }

    /** What the button covers, in stage coordinates
     *  @return `false` if there is none */
    internal fun getButtonBounds(bounds: Rectangle): Boolean {
        val button = cityButton ?: return false
        val low = button.localToStageCoordinates(Vector2(0f, 0f))
        val high = button.localToStageCoordinates(Vector2(button.width, button.height))
        bounds.set(low.x, low.y, high.x - low.x, high.y - low.y)
        return true
    }

    fun moveUp() {
        cityButton?.moveButtonUp()
    }

    fun moveDown() {
        cityButton?.moveButtonDown()
    }

    /** Returns true when a CityButton is currently displayed on this tile. */
    fun hasButton(): Boolean = cityButton != null

    /** Enables or disables scene-graph transform on the city button wrapper (for scaling). */
    fun setButtonTransform(isTransform: Boolean) {
        cityButtonWrapper?.isTransform = isTransform
    }

    /** Scales the city button wrapper (use together with [setButtonTransform]). */
    fun setButtonScale(scale: Float) {
        cityButtonWrapper?.setScale(scale)
    }

    override fun doUpdate(viewingCiv: CivView?) {
        if (tileGroup !is WorldTileGroup) return

        val cityView = tileGroup.tileView.owningCity()

        // There used to be a city here but it was razed
        if (cityView == null && cityButtonWrapper != null) {
            removeOwnedActor(anchor ?: cityButtonWrapper!!)
            cityButtonWrapper = null
            anchor = null
            cityButton = null
        }

        if (viewingCiv == null) return
        if (cityView == null || !tileGroup.tileView.isCityCenter()) return

        // Create wrapper + city button if not yet present
        if (cityButton == null) {
            cityButtonWrapper = Group().apply {
                isTransform = false
                touchable = Touchable.childrenOnly
                setPosition(tileX, tileY)
                setOrigin(size / 2f, size / 2f)
            }
            cityButton = CityButton(cityView, tileGroup)
            cityButtonWrapper!!.addActor(cityButton!!)
            if (tileGroup.isLandscape3D)
                anchor = WorldMapProjection3D.Anchor(tileGroup).apply { addActor(cityButtonWrapper) }
            addOwnedActor(anchor ?: cityButtonWrapper!!)
        }

        cityButton!!.update(DebugUtils.VISIBLE_MAP || isViewable(viewingCiv))
    }

    override fun determineVisibility() {
        isVisible = cityButton != null
    }
}
