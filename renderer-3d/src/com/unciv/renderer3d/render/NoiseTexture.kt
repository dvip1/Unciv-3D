package com.unciv.renderer3d.render

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import java.util.Random
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** Tileable detail noise. Red and green are independent, blue and alpha hold the slope of red. */
internal object NoiseTexture {
    private const val SIZE = 512
    /** Large enough for precision, small enough for steep parts not to clip; common.glsl reverses it */
    private const val SLOPE_SCALE = 1.2f

    fun create(): Texture {
        val a = fbm(11)
        val b = fbm(23)
        val pixmap = Pixmap(SIZE, SIZE, Pixmap.Format.RGBA8888)
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            fun at(px: Int, py: Int) = a[Math.floorMod(py, SIZE) * SIZE + Math.floorMod(px, SIZE)]
            val slopeX = (at(x + 1, y) - at(x - 1, y)) * SLOPE_SCALE
            val slopeY = (at(x, y + 1) - at(x, y - 1)) * SLOPE_SCALE
            fun byte(value: Float) = (value.coerceIn(0f, 1f) * 255).toInt()
            pixmap.pixels.put((y * SIZE + x) * 4, byte(at(x, y)).toByte())
            pixmap.pixels.put((y * SIZE + x) * 4 + 1, byte(b[y * SIZE + x]).toByte())
            pixmap.pixels.put((y * SIZE + x) * 4 + 2, byte(0.5f + slopeX).toByte())
            pixmap.pixels.put((y * SIZE + x) * 4 + 3, byte(0.5f + slopeY).toByte())
        }
        val texture = Texture(pixmap, true)
        pixmap.dispose()
        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
        texture.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat)
        texture.setAnisotropicFilter(8f)
        return texture
    }

    /** Mean 0.5, standard deviation 1/6 */
    private fun fbm(seed: Long): FloatArray {
        val sum = FloatArray(SIZE * SIZE)
        var amplitude = 1f
        for ((octave, period) in intArrayOf(6, 13, 27, 55, 111).withIndex()) {
            val random = Random(seed * 31 + octave)
            val angles = FloatArray(period * period) { random.nextFloat() * 6.2831855f }
            for (y in 0 until SIZE) for (x in 0 until SIZE)
                sum[y * SIZE + x] += amplitude * perlin(x * period / SIZE.toFloat(), y * period / SIZE.toFloat(), period, angles)
            amplitude *= 0.55f
        }
        val mean = sum.average().toFloat()
        val deviation = sqrt(sum.sumOf { ((it - mean) * (it - mean)).toDouble() } / sum.size).toFloat()
        for (i in sum.indices) sum[i] = 0.5f + (sum[i] - mean) / (deviation * 6)
        return sum
    }

    private fun perlin(x: Float, y: Float, period: Int, angles: FloatArray): Float {
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = x - x0
        val fy = y - y0
        fun corner(dx: Int, dy: Int): Float {
            val angle = angles[(y0 + dy) % period * period + (x0 + dx) % period]
            return cos(angle) * (fx - dx) + sin(angle) * (fy - dy)
        }
        fun fade(t: Float) = t * t * t * (t * (t * 6 - 15) + 10)
        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
        return lerp(lerp(corner(0, 0), corner(1, 0), fade(fx)), lerp(corner(0, 1), corner(1, 1), fade(fx)), fade(fy))
    }
}
