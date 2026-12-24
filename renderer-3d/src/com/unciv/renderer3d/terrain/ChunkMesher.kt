package com.unciv.renderer3d.terrain

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.map.normalizeWrapped
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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

/** Models in resources/models3d, see assets-src/make_models.py */
enum class PropType(val file: String, val model: String) {
    Broadleaf0("nature", "broadleaf0"), Broadleaf1("nature", "broadleaf1"), Broadleaf2("nature", "broadleaf2"),
    Conifer0("nature", "conifer0"), Conifer1("nature", "conifer1"),
    Jungle0("nature", "jungle0"), Jungle1("nature", "jungle1"), Palm("nature", "palm0"),
    Bush("nature", "bush0"), Tuft("nature", "tuft0"), Rock0("nature", "rock0"), Rock1("nature", "rock1"),
    City("city", "city"), House0("city", "house0"), House1("city", "house1"), House2("city", "house2");

    /** Not worth a shadow from far away */
    val small get() = this in Bush..Rock1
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
)

private class FloatList(capacity: Int = 1024) {
    private var items = FloatArray(capacity)
    var size = 0
        private set
    fun add(value: Float) {
        if (size == items.size) items = items.copyOf(size * 2)
        items[size++] = value
    }
    fun toArray(): FloatArray = items.copyOf(size)
}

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
        private const val CITY_SCALE = 0.93f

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
        val props = HashMap<PropType, FloatList>()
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
                terrain[offset++] = pack(s.grass, s.plains, s.desert, s.tundra)
                terrain[offset++] = pack(s.snow, s.mountain, s.forest + s.jungle, s.unexplored)
                terrain[offset++] = pack(s.fog, s.sea, s.jungle, s.hill)
                terrain[offset++] = s.river
                if (!hasWater) continue
                water.add(x)
                water.add(-y)
                water.add(TerrainField.WATER_LEVEL - s.height)
                water.add(s.river)
                water.add(pack(s.unexplored, s.fog, s.sea, 0f))
                field.flow(x, y, flow)
                water.add(pack(flow[0] * 0.5f + 0.5f, flow[1] * 0.5f + 0.5f, 0f, 0f))
            }
            map.get(hex.x, hex.y)?.let { addProps(hex, it, props) }
        }
        fun repeat(lattice: ShortArray, count: Int) =
            ShortArray(count * lattice.size) { (it / lattice.size * VERTICES_PER_HEX + lattice[it % lattice.size]).toShort() }
        return ChunkData(terrain, repeat(latticeIndices, hexes.size), water.toArray(), repeat(latticeIndices, waterHexCount),
            repeat(coarseLatticeIndices, hexes.size), repeat(coarseLatticeIndices, waterHexCount), props.mapValues { it.value.toArray() })
    }

    private fun mayShowWater(hex: HexCoord): Boolean {
        fun RenderTile.hasWater() = biome.isWater || hasBottomLeftRiver || hasBottomRiver || hasBottomRightRiver
        if (map.get(hex.x, hex.y)?.hasWater() == true) return true
        return (0 until 6).any { map.get(hex.x + HexGeometry.neighborX[it], hex.y + HexGeometry.neighborY[it])?.hasWater() == true }
    }

    /** Deterministic 0..1 value for the [n]th random decision on a tile */
    private fun random(hex: HexCoord, n: Int): Float {
        var h = hex.x * 374761393 + hex.y * 668265263 + n * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777216f
    }

    private fun addProps(hex: HexCoord, tile: RenderTile, props: HashMap<PropType, FloatList>) {
        if (tile.settlement) return addCity(hex, props)
        if (tile.biome.isWater) return
        addUndergrowth(hex, tile, props)
        if (tile.vegetation == Vegetation.None || tile.relief == Relief.Mountain) return
        val jungle = tile.vegetation == Vegetation.Jungle
        val spacing = if (jungle) 0.125f else 0.118f
        val placed = ArrayList<Pair<Float, Float>>()
        for (attempt in 0 until 260) {
            val radius = sqrt(random(hex, attempt * 5)) * 1.0f
            val angle = random(hex, attempt * 5 + 1) * 2 * PI.toFloat()
            val dx = radius * cos(angle)
            val dy = radius * sin(angle)
            if (placed.any { (px, py) -> (px - dx) * (px - dx) + (py - dy) * (py - dy) < spacing * spacing }) continue
            val s = land(hex, dx, dy) ?: continue
            if (s.mountain > 0.45f) continue
            placed += dx to dy
            val coniferChance = when (tile.biome) {
                Biome.Tundra, Biome.Snow -> 1f
                else -> if (tile.relief == Relief.Hill) 0.6f else 0.18f
            }
            val pick = random(hex, attempt * 5 + 2)
            val variant = random(hex, attempt * 5 + 5000)
            val type = when {
                jungle -> if (variant < 0.12f) PropType.Palm else if (variant < 0.6f) PropType.Jungle0 else PropType.Jungle1
                pick < coniferChance -> if (variant < 0.55f) PropType.Conifer0 else PropType.Conifer1
                else -> if (variant < 0.4f) PropType.Broadleaf0 else if (variant < 0.75f) PropType.Broadleaf1 else PropType.Broadleaf2
            }
            place(hex, dx, dy, s, type, (if (type == PropType.Palm) 0.8f else if (jungle) 0.72f else 0.66f) + 0.36f * random(hex, attempt * 5 + 3), attempt * 5 + 6000, props)
        }
    }

    /** Samples solid ground belonging to [hex], or returns null */
    private fun land(hex: HexCoord, dx: Float, dy: Float, riverMargin: Float = 0.2f): TerrainSample? {
        val x = HexGeometry.centerX(hex) + dx
        val y = HexGeometry.centerY(hex) + dy
        if (HexGeometry.nearest(x, y) != hex) return null
        val s = field.sample(x, y, sample)
        return s.takeIf { it.river >= riverMargin && it.height >= 0.07f && it.unexplored <= 0.1f }
    }

    private fun place(hex: HexCoord, dx: Float, dy: Float, s: TerrainSample, type: PropType, scale: Float, n: Int, props: HashMap<PropType, FloatList>) {
        props.getOrPut(type) { FloatList(64) }.addInstance(HexGeometry.centerX(hex) + dx, s.height - 0.006f, HexGeometry.centerY(hex) + dy,
            scale, random(hex, n) * 6.28f, random(hex, n + 1), s.fog)
    }

    /** Grass, bushes and stones in loose groups, so open ground does not look empty */
    private fun addUndergrowth(hex: HexCoord, tile: RenderTile, props: HashMap<PropType, FloatList>) {
        val wooded = tile.vegetation != Vegetation.None
        for (group in 0 until 7) {
            val n = 10000 + group * 100
            val angle = random(hex, n) * 6.28f
            val radius = sqrt(random(hex, n + 1)) * 0.95f
            val kind = random(hex, n + 2)
            val type = when (tile.biome) {
                Biome.Grass -> if (kind < 0.5f) PropType.Tuft else if (kind < 0.85f) PropType.Bush else PropType.Rock0
                Biome.Plains -> if (kind < 0.65f) PropType.Tuft else if (kind < 0.8f) PropType.Bush else PropType.Rock1
                Biome.Desert -> if (kind < 0.4f) PropType.Rock0 else if (kind < 0.7f) PropType.Rock1 else if (kind < 0.8f) PropType.Tuft else continue
                Biome.Tundra -> if (kind < 0.4f) PropType.Rock1 else if (kind < 0.75f) PropType.Tuft else PropType.Rock0
                else -> if (kind < 0.3f) PropType.Rock0 else continue
            }
            if (tile.relief == Relief.Mountain && type != PropType.Rock0 && type != PropType.Rock1) continue
            val members = if (type == PropType.Tuft) 7 else if (wooded) 1 else 3
            for (i in 0 until members) {
                val m = n + 10 + i * 6
                val dx = radius * cos(angle) + (random(hex, m) - 0.5f) * 0.34f
                val dy = radius * sin(angle) + (random(hex, m + 1) - 0.5f) * 0.34f
                val s = land(hex, dx, dy, 0.17f) ?: continue
                place(hex, dx, dy, s, type, 0.5f + 0.7f * random(hex, m + 2), m + 3, props)
            }
        }
        // Palms where the desert has water
        if (tile.biome == Biome.Desert && tile.relief == Relief.Flat) for (i in 0 until 40) {
            val angle = random(hex, 20000 + i * 5) * 6.28f
            val radius = sqrt(random(hex, 20001 + i * 5))
            val s = land(hex, radius * cos(angle), radius * sin(angle), 0.15f) ?: continue
            if (s.river < 0.36f && random(hex, 20002 + i * 5) < 0.7f)
                place(hex, radius * cos(angle), radius * sin(angle), s, PropType.Palm, 0.55f + 0.3f * random(hex, 20003 + i * 5), 21000 + i * 2, props)
        }
    }

    private fun addCity(hex: HexCoord, props: HashMap<PropType, FloatList>) {
        val center = field.sample(HexGeometry.centerX(hex), HexGeometry.centerY(hex), sample)
        props.getOrPut(PropType.City) { FloatList(8) }
            .addInstance(HexGeometry.centerX(hex), center.height, HexGeometry.centerY(hex), CITY_SCALE, 0f, 0.5f, center.fog)
        // Suburbs avoid rivers and coasts, so they can not be part of the city model
        val types = listOf(PropType.House0, PropType.House1, PropType.House2)
        for (i in 0 until 22) {
            val angle = 6.28f * (i + 0.6f * random(hex, 30000 + i * 4)) / 22
            val radius = 0.69f + 0.12f * random(hex, 30001 + i * 4)
            if (random(hex, 30002 + i * 4) < 0.4f) continue
            val s = land(hex, radius * cos(angle), radius * sin(angle), 0.24f) ?: continue
            props.getOrPut(types[i % 3]) { FloatList(64) }.addInstance(HexGeometry.centerX(hex) + radius * cos(angle), s.height - 0.004f,
                HexGeometry.centerY(hex) + radius * sin(angle), CITY_SCALE, angle, 0.5f, s.fog)
        }
    }

    private fun FloatList.addInstance(x: Float, height: Float, y: Float, scale: Float, angle: Float, tint: Float, fog: Float) {
        add(x); add(height); add(-y); add(scale)
        add(cos(angle)); add(sin(angle)); add(tint); add(fog)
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
