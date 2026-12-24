package com.unciv.renderer3d.terrain

import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.Feature
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Vegetation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Terrain properties at one point; weights sum to 1 over biomes + [sea] + [unexplored] */
class TerrainSample {
    var height = 0f
    var grass = 0f
    var plains = 0f
    var desert = 0f
    var tundra = 0f
    var snow = 0f
    var sea = 0f
    var unexplored = 0f
    var hill = 0f
    var mountain = 0f
    var forest = 0f
    var jungle = 0f
    var fog = 0f
    var marsh = 0f
    var fallout = 0f
    /** Still water that is not part of the sea */
    var pool = 0f
    /** Distance to the nearest river centerline, capped at [TerrainField.MAX_RIVER_DISTANCE] */
    var river = 0f

    fun clearWeights() {
        grass = 0f; plains = 0f; desert = 0f; tundra = 0f; snow = 0f; sea = 0f; unexplored = 0f
        hill = 0f; mountain = 0f; forest = 0f; jungle = 0f; fog = 0f; marsh = 0f; fallout = 0f; pool = 0f
    }
}

/**
 * Continuous terrain as a pure function of map plane position, seed and [map].
 *
 * Chunks sharing an edge evaluate the same function there, so neither positions nor normals can form seams.
 * On wrapping maps, noise is sampled on a cylinder with the map's circumference and therefore repeats exactly.
 * Not thread safe - use one instance per thread.
 */
class TerrainField(private val map: RenderMap, seed: Int = 1337) {
    companion object {
        /** Bump when output changes, for anything that persists or caches generated meshes */
        const val GENERATOR_VERSION = 7
        const val WATER_LEVEL = 0f
        const val PARCHMENT_HEIGHT = 0.12f
        const val MAX_RIVER_DISTANCE = 1f
        private const val BLEND_RADIUS = 1.5f
        private const val WARP = 0.24f
        private const val RIVER_WARP = 0.13f
        private const val CITY_HEIGHT = 0.16f

        fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3 - 2 * t)
        }
    }

    private val warpNoise = noise(seed, 0.8f, 3)
    private val rollNoise = noise(seed + 1, 0.55f, 3)
    private val ridgeNoise = Array(3) { noise(seed + 20 + it, 0.5f * (1 shl it), 1) }
    private val poolNoise = noise(seed + 4, 1.9f, 2)
    private val hillNoise = noise(seed + 3, 0.5f, 2)
    private val cylinderRadius = (map.wrapColumns * HexGeometry.COLUMN_WIDTH / (2 * PI)).toFloat()
    private val scratch = TerrainSample()
    private val rivers = RiverCourse(map)

    private fun noise(seed: Int, frequency: Float, octaves: Int) = FastNoiseLite(seed).apply {
        SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2)
        SetFrequency(frequency)
        SetFractalType(FastNoiseLite.FractalType.FBm)
        SetFractalOctaves(octaves)
    }

    private fun FastNoiseLite.at(x: Float, y: Float): Float {
        if (cylinderRadius == 0f) return GetNoise(x, y, 0f)
        val angle = x / cylinderRadius
        return GetNoise(cylinderRadius * cos(angle), y, cylinderRadius * sin(angle))
    }

    fun height(x: Float, y: Float): Float = sample(x, y, scratch).height

    fun sample(x: Float, y: Float, out: TerrainSample): TerrainSample {
        out.clearWeights()
        val warpA = warpNoise.at(x, y)
        val warpB = warpNoise.at(x + 31.7f, y - 17.3f)
        val wx = x + warpA * WARP
        val wy = y + warpB * WARP
        val hex = HexGeometry.nearest(wx, wy)

        var total = 0f
        var base = 0f
        for (i in -1 until 6) {
            val hx = if (i < 0) hex.x else hex.x + HexGeometry.neighborX[i]
            val hy = if (i < 0) hex.y else hex.y + HexGeometry.neighborY[i]
            val dx = wx - HexGeometry.centerX(hx, hy)
            val dy = wy - HexGeometry.centerY(hx, hy)
            val falloff = 1 - (dx * dx + dy * dy) / (BLEND_RADIUS * BLEND_RADIUS)
            if (falloff <= 0f) continue
            val weight = falloff * falloff * falloff
            total += weight
            base += weight * accumulate(map.get(hx, hy), weight, out)
        }
        normalize(out, 1 / total)
        base /= total

        val roll = rollNoise.at(x, y)
        val land = 1 - out.sea - out.unexplored
        var height = base + 0.025f * roll * land
        height += smoothstep(0.05f, 1f, out.hill) * (0.13f + 0.33f * smoothstep(-0.7f, 0.7f, hillNoise.at(x, y)))
        if (out.mountain > 0f) height += out.mountain.pow(2f) * (0.85f + 1.5f * ridges(x, y).pow(2))

        height = levelGround(x, y, height)
        height = shapeWater(x, y, height, warpA, out)

        out.river = rivers.distance(x + warpB * RIVER_WARP, y + warpA * RIVER_WARP, MAX_RIVER_DISTANCE)
        if (out.river < 0.6f) {
            // A broad valley first, then the bed - which dips below water level so the water plane fills it
            if (height > 0.07f) height = 0.07f + (height - 0.07f) * smoothstep(0.1f, 0.6f, out.river)
            val bed = 1 - smoothstep(0.05f, 0.24f, out.river)
            height = min(height, height + (-0.09f - height) * bed)
        }

        val parchment = smoothstep(0.12f, 0.62f, out.unexplored)
        out.height = height + (PARCHMENT_HEIGHT - height) * parchment
        return out
    }

    /** Ridged noise, 0 to 1. Crests are rounded off, as knife edges can not be meshed at this resolution. */
    private fun ridges(x: Float, y: Float): Float {
        var sum = 0f
        var amplitude = 0.6f
        for (octave in ridgeNoise) {
            val n = octave.at(x, y)
            sum += amplitude * (1 - sqrt(n * n + 0.012f))
            amplitude *= 0.42f
        }
        return sum.coerceIn(0f, 1f)
    }

    /** Marshes, lakes too small to be a tile, and islands */
    private fun shapeWater(x: Float, y: Float, ground: Float, noise: Float, out: TerrainSample): Float {
        var height = ground
        if (out.marsh > 0.02f) {
            val pools = smoothstep(-0.05f, 0.45f, poolNoise.at(x, y))
            val wet = smoothstep(0.1f, 0.6f, out.marsh)
            height += (0.052f - 0.10f * pools - height) * wet
            out.pool = wet
            if (height < 0f) height = max(height, -0.05f)
        }
        val hex = HexGeometry.nearest(x, y)
        val feature = map.get(hex.x, hex.y)?.feature ?: return height
        if (feature <= Feature.Marsh || feature == Feature.FloodPlains || feature == Feature.Ice) return height
        val dx = x - HexGeometry.centerX(hex)
        val dy = y - HexGeometry.centerY(hex) - if (feature == Feature.Spring) -0.12f else 0f
        val distance = sqrt(dx * dx + dy * dy) + noise * 0.16f
        when (feature) {
            Feature.Atoll, Feature.Reef -> {
                val ring = 1 - smoothstep(0.05f, 0.24f, abs(distance - 0.52f))
                val gaps = smoothstep(-0.45f, 0.10f, poolNoise.at(x * 0.6f + 9f, y * 0.6f))
                val crest = if (feature == Feature.Atoll) 0.085f else -0.035f
                height += (crest - height) * ring * gaps
                // The lagoon within is shallow
                height = max(height, -0.12f - 0.3f * smoothstep(0.40f, 0.75f, distance))
            }
            else -> {
                val radius = when (feature) { Feature.Oasis -> 0.36f; Feature.Lake -> 0.68f; else -> 0.27f }
                val inside = 1 - smoothstep(radius - 0.12f, radius + 0.10f, distance)
                height += (-0.10f - height) * inside
                out.pool = max(out.pool, smoothstep(0.1f, 0.5f, inside))
            }
        }
        return height
    }

    /** Cities and natural wonders are rigid models, so they need level ground */
    private fun levelGround(x: Float, y: Float, height: Float): Float {
        val hex = HexGeometry.nearest(x, y)
        for (i in -1 until 6) {
            val hx = if (i < 0) hex.x else hex.x + HexGeometry.neighborX[i]
            val hy = if (i < 0) hex.y else hex.y + HexGeometry.neighborY[i]
            val tile = map.get(hx, hy) ?: continue
            if (!tile.settlement && tile.wonder == null) continue
            if (tile.wonder?.inWater == true) continue
            val dx = x - HexGeometry.centerX(hx, hy)
            val dy = y - HexGeometry.centerY(hx, hy)
            val level = if (tile.relief == Relief.Hill) CITY_HEIGHT + 0.2f else CITY_HEIGHT
            return level + (height - level) * smoothstep(0.68f, 1f, sqrt(dx * dx + dy * dy))
        }
        return height
    }

    /** Writes the direction rivers flow in near a point to [out], length up to 1 */
    fun flow(x: Float, y: Float, out: FloatArray) = rivers.flow(
        x + warpNoise.at(x + 31.7f, y - 17.3f) * RIVER_WARP, y + warpNoise.at(x, y) * RIVER_WARP, out)

    /** @return the tile's base height */
    private fun accumulate(tile: RenderTile?, weight: Float, out: TerrainSample): Float {
        if (tile == null) {
            out.unexplored += weight
            return PARCHMENT_HEIGHT
        }
        when (tile.biome) {
            Biome.Grass -> out.grass += weight
            Biome.Plains -> out.plains += weight
            Biome.Desert -> if (tile.feature == Feature.FloodPlains) {
                out.grass += weight * 0.75f
                out.plains += weight * 0.25f
            } else out.desert += weight
            Biome.Tundra -> out.tundra += weight
            Biome.Snow -> out.snow += weight
            Biome.Coast, Biome.Ocean, Biome.Lake -> out.sea += weight
        }
        if (!tile.visible) out.fog += weight
        if (tile.relief == Relief.Hill) out.hill += weight
        if (tile.relief == Relief.Mountain) out.mountain += weight
        if (tile.feature == Feature.Marsh) out.marsh += weight
        if (tile.fallout && !tile.biome.isWater) out.fallout += weight
        if (tile.vegetation == Vegetation.Forest) out.forest += weight
        if (tile.vegetation == Vegetation.Jungle) out.jungle += weight
        return when (tile.biome) {
            Biome.Ocean -> -0.75f
            Biome.Coast -> -0.3f
            Biome.Lake -> -0.25f
            else -> 0.14f
        }
    }

    private fun normalize(out: TerrainSample, scale: Float) = out.run {
        grass *= scale; plains *= scale; desert *= scale; tundra *= scale; snow *= scale
        sea *= scale; unexplored *= scale; fog *= scale
        hill *= scale; mountain *= scale; forest *= scale; jungle *= scale; marsh *= scale; fallout *= scale
    }

    /** Writes the unit normal in 3D space (Y up, Z south) to [out] */
    fun normal(x: Float, y: Float, out: FloatArray) {
        val e = 0.05f
        val nx = height(x - e, y) - height(x + e, y)
        val nz = height(x, y + e) - height(x, y - e)
        val scale = 1 / max(1e-6f, sqrt(nx * nx + nz * nz + 4 * e * e))
        out[0] = nx * scale
        out[1] = 2 * e * scale
        out[2] = nz * scale
    }
}
