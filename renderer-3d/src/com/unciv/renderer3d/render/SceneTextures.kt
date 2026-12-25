package com.unciv.renderer3d.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.GL30
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.TextureArray
import com.badlogic.gdx.utils.Disposable

/** Textures made by assets-src/make_textures.py, plus generated noise */
internal class SceneTextures : Disposable {
    val noise = NoiseTexture.create()
    /** Layers match the constants in terrain.frag */
    val groundDetail = ground("detail")
    /** Normal in red and green, height in blue */
    val groundRelief = ground("relief")
    val black = Pixmap(1, 1, Pixmap.Format.RGBA8888).let { pixmap -> Texture(pixmap).also { pixmap.dispose() } }
    val props = Texture(Gdx.files.classpath("textures3d/props.png"), true).apply {
        setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
        setAnisotropicFilter(4f)
        bind()
        // Smaller levels would mix neighboring atlas cells
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL30.GL_TEXTURE_MAX_LEVEL, 5)
    }

    private fun ground(kind: String) =
        TextureArray(true, *Array(8) { Gdx.files.classpath("textures3d/ground${it}_$kind.jpg") }).apply {
            setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
            setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat)
            setAnisotropicFilter(8f)
        }

    override fun dispose() {
        noise.dispose()
        groundDetail.dispose()
        groundRelief.dispose()
        props.dispose()
        black.dispose()
    }
}
