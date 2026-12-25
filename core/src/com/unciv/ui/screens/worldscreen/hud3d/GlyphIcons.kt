package com.unciv.ui.screens.worldscreen.hud3d

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.unciv.ui.images.ImageGetter

/**
 *  Some icons only exist as a dark symbol on a colored disc. This extracts the symbol, in white so it can be tinted.
 *
 *  Not separate image files, as these would have to be packed into the atlases shared with all other platforms.
 */
internal object GlyphIcons {
    private val cache = HashMap<String, TextureRegionDrawable>()

    /** Needs the GL thread, and not to be called while drawing */
    fun get(path: String): TextureRegionDrawable = cache.getOrPut(path) {
        val region = ImageGetter.getDrawable(path).region
        val glyph = read(region)
        for (y in 0 until glyph.height) for (x in 0 until glyph.width) {
            val pixel = glyph.getPixel(x, y) // RGBA
            val brightness = maxOf(pixel ushr 24, (pixel shr 16) and 0xff, (pixel shr 8) and 0xff)
            val alpha = (pixel and 0xff) * (255 - brightness) / 255
            glyph.drawPixel(x, y, 0xffffff00.toInt() or alpha)
        }
        val texture = Texture(glyph, true)
        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
        glyph.dispose()
        TextureRegionDrawable(texture)
    }

    /** Only the graphics card still has the pixels of an atlas */
    private fun read(region: TextureRegion): Pixmap {
        val gl = Gdx.gl20
        val framebuffer = gl.glGenFramebuffer()
        gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, framebuffer)
        gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_COLOR_ATTACHMENT0, GL20.GL_TEXTURE_2D, region.texture.textureObjectHandle, 0)
        val pixmap = Pixmap.createFromFrameBuffer(region.regionX, region.regionY, region.regionWidth, region.regionHeight)
        gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0)
        gl.glDeleteFramebuffer(framebuffer)
        pixmap.blending = Pixmap.Blending.None
        return pixmap
    }
}
