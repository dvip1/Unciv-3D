package com.unciv.ui.screens.worldscreen.minimap

import com.unciv.ui.screens.worldscreen.hud3d.PanelShape
import com.unciv.ui.screens.worldscreen.hud3d.GlyphIcons
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.GUI
import com.unciv.ui.components.extensions.setSize
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.IconCircleGroup
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.worldscreen.WorldScreen

/**
 * Class that unifies the behaviour of the little green map overlay toggle buttons shown next to the minimap.
 *
 * @param iconPath Path to an [Image] to display, will be fetched via [ImageGetter.getImage].
 * @param iconSize inner icon size (2f outer circle will be added).
 * @property getter A function that returns the current backing state of the toggle.
 * @property setter A function for setting the backing state of the toggle.
 */
class MapOverlayToggleButton(
    iconPath: String,
    iconSize: Float = 30f,
    private val getter: () -> Boolean,
    private val setter: (Boolean) -> Unit
) : IconCircleGroup<Image>(
    size = iconSize + 2f,
    actor = ImageGetter.getImage(iconPath).apply {
        setSize(iconSize)
    },
    resizeActor = false
) {
    /** Replaces the circles with a button like all others */
    private val background3D = if (Hud3D.isActive) Image() else null

    init {
        circle.color = ImageGetter.CHARCOAL
        if (background3D != null) {
            circle.isVisible = false
            background3D.setSize(width, height)
            addActorAt(0, background3D)
            actor.drawable = GlyphIcons.get(iconPath)
        }
        onClick(::toggle)
    }

    /** Toggle overlay. Called on click. */
    fun toggle() {
        setter(!getter())
        GUI.setUpdateWorldOnNextRender()
        // Setting worldScreen.shouldUpdate implicitly causes this.update() to be called by the WorldScreen on the next update.
    }

    /** Update. Called via [WorldScreen.shouldUpdate] on toggle. */
    fun update() {
        val isOn = getter()
        if (background3D == null) {
            actor.color.a = if (isOn) 1f else 0.5f
            return
        }
        background3D.drawable = (if (isOn) PanelShape.ButtonSelected else PanelShape.Button).create()
        actor.color = Hud3D.ivory
        actor.color.a = if (isOn) 1f else 0.6f
    }
}
