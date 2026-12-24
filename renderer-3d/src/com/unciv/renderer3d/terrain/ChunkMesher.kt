package com.unciv.renderer3d.terrain

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Feature
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.normalizeWrapped
import com.unciv.renderer3d.render.PropGeometry
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Chunk grid position; a chunk spans [SIZE] columns and rows */
data class ChunkKey(val x: Int, val y: Int) {
    companion object {
        const val SIZE = 8
        fun of(hex: HexCoord) = ChunkKey(
            Math.floorDiv(HexGeometry.column(hex.x, hex.y), SIZE),
            Math.floorDiv(HexGeometry.row(hex.x, hex.y), SIZE)
        )
    }
}

/** CPU-side result, free of GL objects so it can be built on any thread */
class ChunkData(
    val terrainVertices: FloatArray,
    val terrainIndices: ShortArray,
    val waterVertices: FloatArray,
    val waterIndices: ShortArray,
    /** Fewer triangles over the same vertices. Chunks only fit together when all use the same level. */
    val coarseTerrainIndices: ShortArray,
    val coarseWaterIndices: ShortArray,
    /** [ChunkMesher.INSTANCE_FLOATS] per instance: x, y, z, scale, cos, sin, tint, fog */
    val props: Map<PropType, FloatArray>,
    /** What lies on the ground, separately for fogged tiles */
    val decals: Map<Boolean, PropGeometry> = emptyMap(),
)

class ChunkMesher(private val map: RenderMap, seed: Int = 1337) {
    companion object {
        /** Subdivisions along a hex edge */
        const val DETAIL = 10
        /** Lattice steps per triangle edge in the coarse level; must divide [DETAIL] */
        private const val COARSE_STEP = 2
        /** position 3, normal 3, three packed byte vectors, river distance */
        const val TERRAIN_FLOATS = 10
        /** x, z, depth, river distance, two packed byte vectors */
        const val WATER_FLOATS = 6
        const val INSTANCE_FLOATS = 8
        /** Edges have fewer vertices than those of detailed neighbors, which would leave hairline cracks if they just touched */
        private const val PARCHMENT_OVERLAP = 1.001f

        /** Highest byte is limited to 0xFE, otherwise some values would be NaNs which the JVM may alter */
        fun pack(a: Float, b: Float, c: Float, d: Float): Float {
            fun byte(value: Float) = (value.coerceIn(0f, 1f) * 255).roundToInt()
            return Float.fromBits(byte(a) or (byte(b) shl 8) or (byte(c) shl 16) or ((byte(d) and 0xFE) shl 24))
        }

        private val latticeX: FloatArray
        private val latticeY: FloatArray
        private val latticeIndices: ShortArray
        private val coarseLatticeIndices: ShortArray

        init {
            val points = LinkedHashMap<Pair<Int, Int>, Int>()
            for (a in -DETAIL..DETAIL) for (b in -DETAIL..DETAIL)
                if (abs(a + b) <= DETAIL) points[a to b] = points.size
            latticeX = FloatArray(points.size)
            latticeY = FloatArray(points.size)
            for ((point, index) in points) {
                val (a, b) = point
                latticeX[index] = (a * HexGeometry.cornerX[0] + b * HexGeometry.cornerX[1]) / DETAIL
                latticeY[index] = (a * HexGeometry.cornerY[0] + b * HexGeometry.cornerY[1]) / DETAIL
            }
            fun triangulate(step: Int): ShortArray {
                val indices = ArrayList<Short>()
                fun triangle(vararg corners: Pair<Int, Int>) {
                    val found = corners.mapNotNull { points[it]?.toShort() }
                    if (found.size == 3) indices += found
                }
                // Starts one early, as the second triangle's (a, b) itself may lie outside the hex
                for (a in -DETAIL - step..DETAIL step step) for (b in -DETAIL - step..DETAIL step step) {
                    triangle(a to b, a + step to b, a to b + step)
                    triangle(a + step to b, a + step to b + step, a to b + step)
                }
                return indices.toShortArray()
            }
            latticeIndices = triangulate(1)
            coarseLatticeIndices = triangulate(COARSE_STEP)
        }

        val VERTICES_PER_HEX = latticeX.size

        /** Hexes sharing an edge must agree on vertex positions exactly, despite reaching them from different centers */
        private fun snap(value: Float) = (value * 4096).roundToInt() / 4096f
    }

    private val field = TerrainField(map, seed)
    private val sample = TerrainSample()
    private val normal = FloatArray(3)
    private val flow = FloatArray(2)

    /** Unexplored coordinates bordering explored tiles. They are meshed at full detail, as terrain fades out within them. */
    val fringe: Set<HexCoord> = LinkedHashSet<HexCoord>().apply {
        for (hex in map.explored) for (i in 0 until 6) {
            val x = hex.x + HexGeometry.neighborX[i]
            val y = hex.y + HexGeometry.neighborY[i]
            if (map.get(x, y) == null) add(normalizeWrapped(x, y, map.wrapColumns))
        }
    }

    fun chunks(): Map<ChunkKey, List<HexCoord>> = (map.explored + fringe).groupBy { ChunkKey.of(it) }

    fun build(hexes: List<HexCoord>): ChunkData {
        val terrain = FloatArray(hexes.size * VERTICES_PER_HEX * TERRAIN_FLOATS)
        val water = FloatList()
        var waterHexCount = 0
        val scenery = Scenery(map, field)
        var offset = 0
        for (hex in hexes) {
            val hasWater = mayShowWater(hex)
            if (hasWater) waterHexCount++
            val centerX = HexGeometry.centerX(hex)
            val centerY = HexGeometry.centerY(hex)
            for (i in 0 until VERTICES_PER_HEX) {
                val x = snap(centerX + latticeX[i])
                val y = snap(centerY + latticeY[i])
                field.normal(x, y, normal)
                val s = field.sample(x, y, sample)
                terrain[offset++] = x
                terrain[offset++] = s.height
                terrain[offset++] = -y
                terrain[offset++] = normal[0]
                terrain[offset++] = normal[1]
                terrain[offset++] = normal[2]
                // Where there is fallout, the biomes don't add up. That's how the shader knows.
                val biomes = 1 - 0.5f * s.fallout
                terrain[offset++] = pack(s.grass * biomes, s.plains * biomes, s.desert * biomes, s.tundra * biomes)
                terrain[offset++] = pack(s.snow * biomes, s.mountain, s.forest + s.jungle + 0.8f * s.marsh, s.unexplored)
                terrain[offset++] = pack(s.fog, max(s.sea, if (s.marsh > 0.02f) 0f else s.pool), s.jungle + 0.5f * s.marsh, s.hill)
                terrain[offset++] = s.river
                if (!hasWater) continue
                water.add(x)
                water.add(-y)
                water.add(TerrainField.WATER_LEVEL - s.height)
                water.add(s.river)
                water.add(pack(s.unexplored, s.fog, max(s.sea, s.pool), s.pool))
                field.flow(x, y, flow)
                water.add(pack(flow[0] * 0.5f + 0.5f, flow[1] * 0.5f + 0.5f, 0f, 0f))
            }
            map.get(hex.x, hex.y)?.let { scenery.add(hex, it) }
        }
        fun repeat(lattice: ShortArray, count: Int) =
            ShortArray(count * lattice.size) { (it / lattice.size * VERTICES_PER_HEX + lattice[it % lattice.size]).toShort() }
        return ChunkData(terrain, repeat(latticeIndices, hexes.size), water.toArray(), repeat(latticeIndices, waterHexCount),
            repeat(coarseLatticeIndices, hexes.size), repeat(coarseLatticeIndices, waterHexCount), scenery.getProps(), scenery.getDecals())
    }

    private fun mayShowWater(hex: HexCoord): Boolean {
        fun RenderTile.hasWater() = biome.isWater || feature != Feature.None || hasBottomLeftRiver || hasBottomRiver || hasBottomRightRiver
        if (map.get(hex.x, hex.y)?.hasWater() == true) return true
        return (0 until 6).any { map.get(hex.x + HexGeometry.neighborX[it], hex.y + HexGeometry.neighborY[it])?.hasWater() == true }
    }

    /**
     * Flat parchment around the explored area, up to [margin] tiles from it.
     * Extents follow explored tiles only, so they reveal nothing about the real map size.
     */
    fun buildParchment(margin: Int = 26): List<ChunkData> {
        if (map.explored.isEmpty()) return emptyList()
        val columns = map.explored.map { HexGeometry.column(it.x, it.y) }
        val rows = map.explored.map { HexGeometry.row(it.x, it.y) }
        val columnRange = if (map.wrapColumns > 0) -map.wrapColumns / 2 until map.wrapColumns / 2
            else columns.minOrNull()!! - margin..columns.maxOrNull()!! + margin
        val hexes = ArrayList<HexCoord>()
        for (row in rows.minOrNull()!! - margin..rows.maxOrNull()!! + margin) for (column in columnRange) {
            val hex = HexGeometry.fromColumnRow(column, row)
            if (map.get(hex.x, hex.y) == null && hex !in fringe) hexes += hex
        }
        val unexplored = pack(0f, 0f, 0f, 1f)
        return hexes.chunked(5000).map { part ->
            val vertices = FloatArray(part.size * 6 * TERRAIN_FLOATS)
            val indices = ShortArray(part.size * 12)
            for ((i, hex) in part.withIndex()) {
                for (corner in 0 until 6) {
                    val o = (i * 6 + corner) * TERRAIN_FLOATS
                    vertices[o] = snap(HexGeometry.centerX(hex) + HexGeometry.cornerX[corner] * PARCHMENT_OVERLAP)
                    vertices[o + 1] = TerrainField.PARCHMENT_HEIGHT
                    vertices[o + 2] = -snap(HexGeometry.centerY(hex) + HexGeometry.cornerY[corner] * PARCHMENT_OVERLAP)
                    vertices[o + 4] = 1f
                    vertices[o + 7] = unexplored
                    vertices[o + 9] = TerrainField.MAX_RIVER_DISTANCE
                }
                for (t in 0 until 4) {
                    indices[i * 12 + t * 3] = (i * 6).toShort()
                    indices[i * 12 + t * 3 + 1] = (i * 6 + t + 1).toShort()
                    indices[i * 12 + t * 3 + 2] = (i * 6 + t + 2).toShort()
                }
            }
            ChunkData(vertices, indices, FloatArray(0), ShortArray(0), indices, ShortArray(0), emptyMap())
        }
    }
}
