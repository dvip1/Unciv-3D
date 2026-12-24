package com.unciv.renderer3d.sandbox

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Slider
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.unciv.renderer3d.render.LookPreset
import java.util.Locale
import kotlin.reflect.KMutableProperty1

internal fun createSkin() = Skin().apply {
    val pixmap = Pixmap(1, 1, Pixmap.Format.RGBA8888).apply { setColor(Color.WHITE); fill() }
    val white = Texture(pixmap)
    pixmap.dispose()
    add("white", white)
    val font = BitmapFont()
    add("default", font)
    fun box(color: Color, width: Float = 0f, height: Float = 0f) =
        TextureRegionDrawable(TextureRegion(white)).tint(color).apply { minWidth = width; minHeight = height }
    add("panel", box(Color(0.07f, 0.09f, 0.12f, 0.88f)), com.badlogic.gdx.scenes.scene2d.utils.Drawable::class.java)
    add("default", Label.LabelStyle(font, Color(0.93f, 0.91f, 0.85f, 1f)))
    add("default", ScrollPane.ScrollPaneStyle())
    add("default-horizontal", Slider.SliderStyle(box(Color(0.3f, 0.34f, 0.4f, 1f), 0f, 4f), box(Color(0.85f, 0.72f, 0.42f, 1f), 9f, 17f)))
    add("default", TextButton.TextButtonStyle(
        box(Color(0.20f, 0.25f, 0.32f, 1f)), box(Color(0.32f, 0.38f, 0.46f, 1f)), null, font))
}

internal fun Actor.onChanged(action: () -> Unit) = addListener(object : ChangeListener() {
    override fun changed(event: ChangeEvent, actor: Actor) = action()
})

/** Sliders for everything in [LookPreset] */
internal class LookDevDrawer(skin: Skin, private val look: LookPreset, onSave: () -> Unit, onLoad: () -> Unit, onReload: () -> Unit) : Table(skin) {
    init {
        background = skin.getDrawable("panel")
        pad(10f)
        val list = Table(skin)
        fun slider(name: String, property: KMutableProperty1<LookPreset, Float>, min: Float, max: Float) {
            val value = Label("", skin)
            val slider = Slider(min, max, (max - min) / 200, false, skin)
            fun show() = value.setText(String.format(Locale.ROOT, if (max < 0.1f) "%.4f" else "%.2f", property.get(look)))
            slider.value = property.get(look)
            show()
            slider.onChanged { property.set(look, slider.value); show() }
            list.add(Label(name, skin)).left().padRight(8f)
            list.add(slider).width(150f)
            list.add(value).width(56f).padLeft(8f).row()
        }
        slider("Sun azimuth", LookPreset::sunAzimuth, 0f, 360f)
        slider("Sun elevation", LookPreset::sunElevation, 15f, 85f)
        slider("Sun strength", LookPreset::sunStrength, 0f, 5f)
        slider("Sun red", LookPreset::sunRed, 0f, 1f)
        slider("Sun green", LookPreset::sunGreen, 0f, 1f)
        slider("Sun blue", LookPreset::sunBlue, 0f, 1f)
        slider("Ambient fill", LookPreset::ambientStrength, 0f, 2f)
        slider("Exposure", LookPreset::exposure, 0.4f, 1.8f)
        slider("Saturation", LookPreset::saturation, 0f, 1.3f)
        slider("Haze start", LookPreset::hazeStart, 0f, 40f)
        slider("Haze density", LookPreset::hazeDensity, 0f, 0.05f)
        slider("Haze red", LookPreset::hazeRed, 0f, 1f)
        slider("Haze green", LookPreset::hazeGreen, 0f, 1f)
        slider("Haze blue", LookPreset::hazeBlue, 0f, 1f)
        slider("Water red", LookPreset::waterRed, 0f, 0.5f)
        slider("Water green", LookPreset::waterGreen, 0f, 0.5f)
        slider("Water blue", LookPreset::waterBlue, 0f, 0.5f)
        slider("Water depth", LookPreset::waterDepthDarkening, 0f, 1f)
        slider("Water speed", LookPreset::waterSpeed, 0f, 4f)
        slider("Waves", LookPreset::waves, 0f, 2f)
        slider("Water clarity", LookPreset::waterClarity, 0.05f, 1.5f)
        slider("Reflection", LookPreset::waterReflection, 0f, 3f)
        slider("Foam", LookPreset::foam, 0f, 1.5f)
        slider("Wind", LookPreset::wind, 0f, 3f)
        slider("Roughness", LookPreset::roughness, 0.78f, 0.95f)
        slider("Shadow bias", LookPreset::shadowBias, 0f, 0.01f)
        slider("Shadow strength", LookPreset::shadowStrength, 0f, 1f)
        slider("Hex grid", LookPreset::gridOpacity, 0f, 1f)
        add(ScrollPane(list, skin).apply { setFadeScrollBars(false) }).colspan(3).grow().row()
        fun button(text: String, action: () -> Unit) = add(TextButton(text, skin).apply { pad(5f, 8f, 5f, 8f); onChanged(action) }).padTop(8f).expandX()
        button("Save", onSave)
        button("Load", onLoad)
        button("Shaders (F5)", onReload)
    }
}
