package com.unciv.renderer3d

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.sandbox.FixtureMap
import com.unciv.renderer3d.terrain.ChunkData
import com.unciv.renderer3d.terrain.ChunkMesher
import com.unciv.renderer3d.terrain.TerrainField
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class ChunkMesherTest {
    private val floats = ChunkMesher.TERRAIN_FLOATS

    private fun build(map: RenderMap): List<ChunkData> = ChunkMesher(map).let { mesher -> mesher.chunks().values.map { mesher.build(it) } }

    private fun ChunkData.area(terrainIndices: ShortArray = this.terrainIndices): Double {
        var area = 0.0
        for (i in terrainIndices.indices step 3) {
            val (a, b, c) = (0..2).map { terrainIndices[i + it] * floats }
            fun x(o: Int) = terrainVertices[o].toDouble()
            fun y(o: Int) = -terrainVertices[o + 2].toDouble()
            val signed = ((x(b) - x(a)) * (y(c) - y(a)) - (x(c) - x(a)) * (y(b) - y(a))) / 2
            assertTrue("Triangles must face up", signed > 0)
            area += signed
        }
        return area
    }

    @Test
    fun `meshes cover hexes without gaps or overlaps`() {
        val mesher = ChunkMesher(FixtureMap())
        val hexArea = 1.5 * sqrt(3.0)
        for (hexes in mesher.chunks().values)
            mesher.build(hexes).let {
                assertEquals(hexes.size * hexArea, it.area(), hexes.size * 0.01)
                assertEquals(hexes.size * hexArea, it.area(it.coarseTerrainIndices), hexes.size * 0.01)
                assertEquals(it.terrainIndices.size, it.coarseTerrainIndices.size * 4)
            }
        val parchment = mesher.buildParchment()
        val hexes = parchment.sumOf { it.terrainIndices.size / 12 }
        assertEquals(hexes * hexArea, parchment.sumOf { it.area() }, hexes * 0.01)
    }

    @Test
    fun `chunks agree exactly along shared borders`() {
        val seen = HashMap<Pair<Float, Float>, FloatArray>()
        var shared = 0
        for (chunk in build(FixtureMap())) {
            val v = chunk.terrainVertices
            for (i in v.indices step floats) {
                val vertex = v.copyOfRange(i, i + 6)
                val other = seen.put(vertex[0] to vertex[2], vertex) ?: continue
                shared++
                assertArrayEquals(other, vertex, 0f)
            }
        }
        assertTrue(shared > 1000)
    }

    @Test
    fun `terrain continues across the world wrap seam`() {
        val map = FixtureMap(columns = 32, wrap = true)
        val field = TerrainField(map)
        val width = 32 * HexGeometry.COLUMN_WIDTH
        for (i in 0..400) {
            val y = i * 0.05f - 10
            for (x in listOf(-width / 2, -width / 2 + 0.37f, 3f)) {
                assertEquals(field.height(x, y), field.height(x + width, y), 2e-3f)
                assertEquals(field.height(x, y), field.height(x - width, y), 2e-3f)
            }
            assertTrue("Jump at the seam", abs(field.height(width / 2 - 0.001f, y) - field.height(width / 2 + 0.001f, y)) < 0.02f)
        }
    }

    @Test
    fun `parchment meets explored terrain without a step`() {
        val map = FixtureMap()
        val mesher = ChunkMesher(map)
        val field = TerrainField(map)
        for (hex in mesher.fringe) for (i in 0 until 6) {
            val x = hex.x + HexGeometry.neighborX[i]
            val y = hex.y + HexGeometry.neighborY[i]
            if (map.get(x, y) != null || HexCoord.of(x, y) in mesher.fringe) continue
            // Along the edge towards the flat fill
            val middleX = (HexGeometry.centerX(hex) + HexGeometry.centerX(x, y)) / 2
            val middleY = (HexGeometry.centerY(hex) + HexGeometry.centerY(x, y)) / 2
            val alongX = -(HexGeometry.centerY(x, y) - HexGeometry.centerY(hex)) / HexGeometry.SQRT3
            val alongY = (HexGeometry.centerX(x, y) - HexGeometry.centerX(hex)) / HexGeometry.SQRT3
            for (t in listOf(-0.5f, -0.25f, 0f, 0.25f, 0.5f))
                assertEquals(TerrainField.PARCHMENT_HEIGHT, field.height(middleX + t * alongX, middleY + t * alongY), 1e-5f)
        }
    }

    /** Stands in for a game map with hidden content, obeying the [RenderMap] contract */
    private class GameLikeMap(private val all: Map<HexCoord, RenderTile>, private val known: Set<HexCoord>) : RenderMap {
        override fun get(hexX: Int, hexY: Int) = HexCoord.of(hexX, hexY).takeIf { it in known }?.let { all[it] }
        override val explored get() = known
        override val wrapColumns = 0
    }

    @Test
    fun `hidden tiles do not influence any generated data`() {
        val area = (-6..6).flatMap { x -> (-6..6).map { HexCoord.of(x, it) } }
        val known = area.filterTo(LinkedHashSet()) { it.x <= 0 }
        val plain = area.associateWith { RenderTile(Biome.Grass) }
        val dramatic = plain.mapValues { (hex, tile) ->
            when {
                hex in known -> tile
                hex.y % 2 == 0 -> RenderTile(Biome.Desert, Relief.Mountain, hasBottomLeftRiver = true, hasBottomRiver = true, hasBottomRightRiver = true)
                else -> RenderTile(Biome.Ocean)
            }
        }
        val smaller = plain.filterKeys { it in known } // the map ends where knowledge ends
        val reference = ChunkMesher(GameLikeMap(plain, known))
        for (other in listOf(dramatic, smaller)) {
            val mesher = ChunkMesher(GameLikeMap(other, known))
            val expected = reference.chunks().values.map { reference.build(it) } + reference.buildParchment()
            val actual = mesher.chunks().values.map { mesher.build(it) } + mesher.buildParchment()
            assertEquals(expected.size, actual.size)
            for ((a, b) in expected.zip(actual)) {
                assertArrayEquals(a.terrainVertices, b.terrainVertices, 0f)
                assertArrayEquals(a.waterVertices, b.waterVertices, 0f)
                assertEquals(a.props.keys, b.props.keys)
            }
        }
    }

    @Test
    fun `rivers flow towards the sea and curves stay near tile edges`() {
        val water = HexCoord.of(0, 0)
        val tiles = (-3..3).flatMap { x -> (-3..3).map { HexCoord.of(x, it) } }.associateWith { RenderTile(if (it == water) Biome.Coast else Biome.Grass) }.toMutableMap()
        val riverHex = HexCoord.of(1, 1)
        tiles[HexCoord.of(2, 1)] = RenderTile(Biome.Grass, hasBottomRightRiver = true)
        tiles[riverHex] = RenderTile(Biome.Grass, hasBottomLeftRiver = true)
        val field = TerrainField(GameLikeMap(tiles, tiles.keys))
        val flow = FloatArray(2)
        // Middle of the bottom left edge: corner 4 (bottom) touches the water, corner 3 (left) does not
        val x = HexGeometry.centerX(riverHex) + (HexGeometry.cornerX[3] + HexGeometry.cornerX[4]) / 2
        val y = HexGeometry.centerY(riverHex) + (HexGeometry.cornerY[3] + HexGeometry.cornerY[4]) / 2
        field.flow(x, y, flow)
        assertTrue("Must run downstream", flow[0] * (HexGeometry.cornerX[4] - HexGeometry.cornerX[3]) + flow[1] * (HexGeometry.cornerY[4] - HexGeometry.cornerY[3]) > 0.5f)
        val sample = com.unciv.renderer3d.terrain.TerrainSample()
        for (hex in tiles.keys) assertTrue("Units stand in tile centers", field.sample(HexGeometry.centerX(hex), HexGeometry.centerY(hex), sample).river > 0.6f)
    }

    @Test
    fun `every prop has a model`() {
        for (type in com.unciv.renderer3d.terrain.PropType.values()) {
            val full = com.unciv.renderer3d.render.ModelLibrary.get(type.file, type.model, 0)
            org.junit.Assert.assertNotNull(type.name, full)
            val vertices = full!!.vertices.size / com.unciv.renderer3d.render.PropGeometry.FLOATS
            assertTrue(full.indices.all { (it.toInt() and 0xFFFF) < vertices })
            // Standing on the ground, Y up
            val heights = (0 until vertices).map { full.vertices[it * com.unciv.renderer3d.render.PropGeometry.FLOATS + 1] }
            assertTrue(type.name, when (type.file) {
                "works" -> heights.minOrNull()!! > -0.35f && heights.maxOrNull()!! in 0.002f..0.6f // with foundations and legs
                "styles" -> heights.minOrNull()!! > -0.08f && heights.maxOrNull()!! in 0.02f..0.6f
                "resources" -> heights.minOrNull()!! > -0.03f && heights.maxOrNull()!! in 0.003f..0.15f // from puddles to dead trees
                "city" -> when {
                    type.name.startsWith("Ground") -> heights.minOrNull()!! > 0f && heights.maxOrNull()!! in 0.002f..0.02f // lies on level terrain
                    type == com.unciv.renderer3d.terrain.PropType.Quay || type == com.unciv.renderer3d.terrain.PropType.Jetty -> heights.minOrNull()!! in -0.12f..-0.05f && heights.maxOrNull()!! in 0.02f..0.2f // in water
                    else -> heights.minOrNull()!! > -0.08f && heights.maxOrNull()!! in 0.02f..0.6f
                }
                "wonders" -> heights.minOrNull()!! < 0f && heights.maxOrNull()!! in 0.1f..1.2f
                else -> heights.minOrNull()!! > -0.08f && heights.maxOrNull()!! in 0.02f..0.6f
            })
        }
    }

    @Test
    fun `fixture rivers reach water`() {
        val map = FixtureMap()
        val rivers = map.explored.filter { hex -> map.get(hex.x, hex.y)!!.run { hasBottomLeftRiver || hasBottomRiver || hasBottomRightRiver } }
        assertTrue(rivers.size > 15)
    }
}
