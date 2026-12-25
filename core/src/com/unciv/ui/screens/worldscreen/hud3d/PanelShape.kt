package com.unciv.ui.screens.worldscreen.hud3d

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.Texture.TextureFilter
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 *  Rounded boxes with an edge, a vertical gradient and a soft shadow, painted once when first needed.
 *
 *  Not image files, as these would have to be packed into the atlases shared with all other platforms.
 *
 *  Ordinary edges are steel. Gold is only for what is selected, under the pointer, or the one thing to do next.
 *
 *  @param shadow Width of the shadow, which is drawn outside the bounds of the actor
 *  @param inner Color of a second, thinner line inside the edge
 */
internal enum class PanelShape(
    top: String, bottom: String, edge: String,
    private val radius: Float = 6f,
    private val edgeWidth: Float = 1.2f,
    private val shadow: Float = 6f,
    inner: String? = null,
) {
    Panel("#22344af2", "#111c2af5", "#5f7489ff", inner = "#ffffff14"),
    /** In front of other panels */
    Popup("#22344aff", "#111c2aff", "#5f7489ff", shadow = 10f, inner = "#ffffff14"),
    Note("#1f3045e0", "#152334e8", "#5f7489b0", radius = 5f, edgeWidth = 1f, shadow = 4f),
    Bar("#22344afa", "#131f2efa", "#5f7489ff"),
    Inset("#0b131dff", "#131f2dff", "#4c5d6eff", shadow = 0f),
    CheckBox("#0b131dff", "#1a2836ff", "#7d91a5ff", radius = 4f, shadow = 0f),
    /** Of a section within a panel */
    Header("#33506f80", "#22344a80", "#7d91a560", radius = 4f, edgeWidth = 1f, shadow = 0f),
    Button("#33506fff", "#1c2f45ff", "#5f7489ff", shadow = 4f, inner = "#ffffff1c"),
    ButtonHover("#44688fff", "#28435fff", "#f0d48cff", shadow = 4f, inner = "#ffffff28"),
    ButtonPressed("#1a2b3fff", "#243b55ff", "#f0d48cff", shadow = 2f),
    /** The one of several that is shown now */
    ButtonSelected("#6e5c34ff", "#463a20ff", "#f0d48cff", shadow = 3f, inner = "#ffffff1c"),
    ButtonDisabled("#28323ddd", "#1b232cdd", "#46525eff", shadow = 2f),
    ButtonPositive("#35714bff", "#1e4a30ff", "#5f7489ff", shadow = 4f, inner = "#ffffff1c"),
    ButtonNegative("#8a3a32ff", "#5a211cff", "#5f7489ff", shadow = 4f, inner = "#ffffff1c"),
    ButtonNegativeHover("#a94a40ff", "#742c26ff", "#f0d48cff", shadow = 4f, inner = "#ffffff28"),
    /** For the one thing to do next */
    Prominent("#3f7396ff", "#1b3a56ff", "#e3c479ff", radius = 9f, edgeWidth = 2f, shadow = 8f, inner = "#f0d48c55"),
    ProminentHover("#5490b8ff", "#28527aff", "#ffe9adff", radius = 9f, edgeWidth = 2f, shadow = 8f, inner = "#f0d48c80"),
    ProminentDisabled("#2b3946f0", "#1c2731f0", "#857650ff", radius = 9f, edgeWidth = 2f, shadow = 6f),
    /** White, for tinting with the colors of a civilization */
    Banner("#ffffffff", "#b8b8b8ff", "#d0d0d0ff", radius = 7f, edgeWidth = 1f, shadow = 0f, inner = "#ffffff40"),
    BannerEdge("#ffffff00", "#ffffff00", "#ffffffff", radius = 8f, edgeWidth = 2f, shadow = 0f),
    Paper("#f3ead4ff", "#dfd2b2ff", "#8f7440ff", radius = 5f);

    private val top = Color.valueOf(top)
    private val bottom = Color.valueOf(bottom)
    private val edge = Color.valueOf(edge)
    private val inner = inner?.let { Color.valueOf(it) }

    private val patch by lazy { paint() }

    /** @param textShift Moves text down, since most of it has no descenders and thus looks too high when centered
     *  @return A new instance, as some widgets modify the padding of their background */
    fun create(padX: Float = edgeWidth + 5f, padY: Float = edgeWidth + 3f, textShift: Float = 0f): NinePatchDrawable = PanelDrawable(patch, shadow).apply {
        setPadding(padY + textShift, padX, padY - textShift, padX)
        setMinSize(radius * 2, radius * 2)
    }

    private class PanelDrawable(patch: NinePatch, private val margin: Float) : NinePatchDrawable(patch) {
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) =
            super.draw(batch, x - margin, y - margin, width + 2 * margin, height + 2 * margin)
        override fun draw(batch: Batch, x: Float, y: Float, originX: Float, originY: Float, width: Float, height: Float, scaleX: Float, scaleY: Float, rotation: Float) =
            super.draw(batch, x - margin, y - margin, originX + margin, originY + margin, width + 2 * margin, height + 2 * margin, scaleX, scaleY, rotation)
    }

    private fun paint(): NinePatch {
        // Only the bar goes from one side of the screen to the other, with just its lower edge visible
        val isBar = this == Bar
        val corner = shadow + radius + edgeWidth + 2f
        val size = ((corner * 2 + GRADIENT_HEIGHT) * RESOLUTION).toInt()
        val pixmap = Pixmap(size, size, Pixmap.Format.RGBA8888)
        pixmap.blending = Pixmap.Blending.None
        val half = size / 2f / RESOLUTION - shadow
        val color = Color()
        for (py in 0 until size) for (px in 0 until size) {
            val x = (px + 0.5f) / RESOLUTION - half - shadow
            val y = (py + 0.5f) / RESOLUTION - half - shadow
            // Distance to the outline, negative inside
            val distance = if (isBar) y - half else {
                val dx = abs(x) - half + radius
                val dy = abs(y) - half + radius
                hypot(max(dx, 0f), max(dy, 0f)) + min(max(dx, dy), 0f) - radius
            }
            fun coverage(d: Float) = (0.5f - d * RESOLUTION).coerceIn(0f, 1f)

            // The gradient is limited to the part that gets stretched
            color.set(top).lerp(bottom, ((y + GRADIENT_HEIGHT / 2) / GRADIENT_HEIGHT).coerceIn(0f, 1f))
            if (inner != null) {
                val line = coverage(abs(distance + edgeWidth + 1f) - 0.5f) * inner.a
                color.lerp(inner.r, inner.g, inner.b, color.a, line)
            }
            color.lerp(edge, 1f - coverage(distance + edgeWidth))
            val inside = coverage(distance)
            val shade = if (shadow == 0f || distance > shadow) 0f else {
                val reach = max(distance, 0f) / shadow
                SHADOW_STRENGTH * (exp(-4f * reach * reach) - exp(-4f)).coerceAtLeast(0f)
            }
            val alpha = color.a * inside + shade * (1f - inside)
            if (alpha > 0f) color.mul(color.a * inside / alpha).also { it.a = alpha } else color.set(0f, 0f, 0f, 0f)
            pixmap.drawPixel(px, py, Color.rgba8888(color))
        }
        val texture = Texture(pixmap, true)
        texture.setFilter(TextureFilter.MipMapLinearLinear, TextureFilter.Linear)
        pixmap.dispose()
        val fixed = (corner * RESOLUTION).toInt()
        return NinePatch(texture, fixed, fixed, fixed, fixed).apply { scale(1f / RESOLUTION, 1f / RESOLUTION) }
    }

    private companion object {
        /** Pixels per unit, enough for the largest scaling of the interface */
        const val RESOLUTION = 4
        const val GRADIENT_HEIGHT = 12f
        const val SHADOW_STRENGTH = 0.45f
    }
}
