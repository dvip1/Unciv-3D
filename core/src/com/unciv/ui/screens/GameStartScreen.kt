package com.unciv.ui.screens

import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.unciv.ui.components.extensions.center
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen

class GameStartScreen : BaseScreen() {
    init {
        val logoImage = ImageGetter.getExternalImage("banner.png")
        logoImage.setSize(360f, 180f) // The picture is larger, so that it is sharp in large windows, too
        logoImage.center(stage)
        stage.addActor(logoImage)
    }
}
