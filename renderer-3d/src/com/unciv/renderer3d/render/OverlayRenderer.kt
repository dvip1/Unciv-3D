package com.unciv.renderer3d.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.GL30
import com.badlogic.gdx.graphics.Mesh
import com.badlogic.gdx.graphics.VertexAttribute
import com.badlogic.gdx.graphics.VertexAttributes.Usage
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.BufferUtils
import com.badlogic.gdx.utils.Disposable
import com.unciv.renderer3d.map.OverlayGrid
import com.unciv.renderer3d.terrain.ChunkMesher
import com.unciv.ui.screens.worldscreen.worldmap.MapArrow3D
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/** Markings on the ground: a texture that the scene's shaders paint onto everything, and ribbons for arrows */
class OverlayRenderer : Disposable {
    private val texture = Gdx.gl.glGenTexture()
    private var grid = OverlayGrid.EMPTY
    private var arrows: Mesh? = null
    private var arrowIndices = 0

    init { set(OverlayGrid.EMPTY) }

    fun set(grid: OverlayGrid) {
        this.grid = grid
        val isEmpty = grid.columns == 0
        val pixels = BufferUtils.newByteBuffer(max(grid.pixels.size, 4))
        pixels.put(grid.pixels)
        pixels.position(0)
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0)
        Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, texture)
        Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 1)
        Gdx.gl.glTexImage2D(GL20.GL_TEXTURE_2D, 0, GL30.GL_RGBA8, if (isEmpty) 1 else grid.columns, if (isEmpty) 1 else grid.rows * OverlayGrid.LAYERS,
            0, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, pixels)
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_NEAREST)
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_NEAREST)
        Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, 0)
    }

    fun bind(shader: ShaderProgram, unit: Int) {
        if (shader.fetchUniformLocation("u_overlay", false) < 0) return
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0 + unit)
        Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, texture)
        shader.setUniformi("u_overlay", unit)
        shader.setUniformi("u_overlayGrid", grid.firstColumn, grid.firstRow, grid.columns, grid.rows)
        shader.setUniformi("u_overlayWrap", grid.wrapColumns)
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0)
    }

    /** @param surface Height at a map plane position */
    fun setArrows(list: List<MapArrow3D>, surface: (Float, Float) -> Float) {
        arrows?.dispose()
        arrows = null
        val vertices = ArrayList<Float>()
        val indices = ArrayList<Short>()
        for (arrow in list) {
            val distance = sqrt((arrow.toX - arrow.fromX) * (arrow.toX - arrow.fromX) + (arrow.toY - arrow.fromY) * (arrow.toY - arrow.fromY))
            val directionX = (arrow.toX - arrow.fromX) / distance
            val directionY = (arrow.toY - arrow.fromY) / distance
            // Leaves some space around the units at both ends
            val length = distance - START - END
            if (length <= 0) continue
            val steps = ceil(length / STEP).toInt()
            if (vertices.size / FLOATS + (steps + 1) * 3 > Short.MAX_VALUE) break
            val color = ChunkMesher.pack(arrow.color.r, arrow.color.g, arrow.color.b, 1f)
            val first = vertices.size / FLOATS
            for (step in 0..steps) {
                val along = length * step / steps
                val x = arrow.fromX + directionX * (START + along)
                val y = arrow.fromY + directionY * (START + along)
                for (side in -1..1) {
                    val sideX = x - directionY * side * HALF_WIDTH
                    val sideY = y + directionX * side * HALF_WIDTH
                    vertices += listOf(sideX, surface(sideX, sideY) + LIFT, -sideY, along, side * HALF_WIDTH, length, color)
                }
                if (step < steps) for (strip in 0..1) {
                    val a = first + step * 3 + strip
                    for (index in intArrayOf(a, a + 3, a + 1, a + 1, a + 3, a + 4)) indices += index.toShort()
                }
            }
        }
        arrowIndices = indices.size
        if (indices.isEmpty()) return
        arrows = Mesh(true, vertices.size / FLOATS, indices.size, VertexAttribute(Usage.Generic, 3, "a_position"), VertexAttribute(Usage.Generic, 3, "a_along"),
            VertexAttribute(Usage.Generic, 4, GL20.GL_UNSIGNED_BYTE, true, "a_color")).apply {
            setVertices(vertices.toFloatArray())
            setIndices(indices.toShortArray())
        }
    }

    /** Expects the depth of everything solid. Writes depth where visible, for water not to cover arrows across it. */
    fun renderArrows(shader: ShaderProgram, viewProjection: Matrix4, wrapWidth: Float, multisampled: Boolean) {
        val mesh = arrows ?: return
        val gl = Gdx.gl
        shader.bind()
        shader.setUniformMatrix("u_viewProjection", viewProjection)
        fun draw() {
            val copies = if (wrapWidth > 0) 2 else 0
            for (copy in -copies..copies) {
                shader.setUniformf("u_offset", copy * wrapWidth, 0f, 0f)
                mesh.render(shader, GL20.GL_TRIANGLES, 0, arrowIndices)
            }
        }
        // A trace of what's behind trees and hills
        gl.glDepthFunc(GL20.GL_GREATER)
        gl.glDepthMask(false)
        gl.glEnable(GL20.GL_BLEND)
        gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        shader.setUniformf("u_opacity", 0.4f)
        shader.setUniformf("u_soft", 1f)
        draw()
        gl.glDisable(GL20.GL_BLEND)
        gl.glDepthFunc(GL20.GL_LEQUAL)
        gl.glDepthMask(true)
        shader.setUniformf("u_opacity", 1f)
        shader.setUniformf("u_soft", if (multisampled) 1f else 0f)
        if (multisampled) gl.glEnable(GL20.GL_SAMPLE_ALPHA_TO_COVERAGE)
        draw()
        gl.glDisable(GL20.GL_SAMPLE_ALPHA_TO_COVERAGE)
    }

    override fun dispose() {
        arrows?.dispose()
        Gdx.gl.glDeleteTexture(texture)
    }

    private companion object {
        /** x, y, z, three distances, color */
        const val FLOATS = 7
        const val HALF_WIDTH = 0.2f
        const val STEP = 0.08f
        const val LIFT = 0.035f
        const val START = 0.32f
        const val END = 0.2f
    }
}
