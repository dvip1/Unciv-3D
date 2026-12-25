package com.unciv.renderer3d.terrain

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.Feature
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Improvement
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Resource
import com.unciv.renderer3d.map.Road
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.render.PropGeometry
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal class FloatList(capacity: Int = 1024) {
    private var items = FloatArray(capacity)
    var size = 0
        private set
    fun add(value: Float) {
        if (size == items.size) items = items.copyOf(size * 2)
        items[size++] = value
    }
    fun toArray(): FloatArray = items.copyOf(size)
}

/** Cells of the prop texture, see assets-src/make_textures.py */
internal enum class Surface(val cell: Int) { Dirt(10), Road(16), Rail(17), Wheat(18), Crops(19), Soil(20), Wall(12), Cobble(11), Pavement(5) }

/**
 * Everything standing or lying on the ground of the tiles of one chunk.
 *
 * Improvements consist of small parts that avoid rivers, coasts and roads one by one, so they need neither level nor empty tiles.
 * All randomness derives from the hex, so a tile always looks the same.
 */
internal class Scenery(private val map: RenderMap, private val field: TerrainField) {
    private class Decals {
        val vertices = FloatList(4096)
        val indices = ArrayList<Short>()
        val count get() = vertices.size / PropGeometry.FLOATS
    }
    private class Spot(val dx: Float, val dy: Float, val radius: Float)

    private val props = HashMap<PropType, FloatList>()
    private val decals = HashMap<Boolean, Decals>()
    private val sample = TerrainSample()

    // About the current tile
    private var fogged = false
    private var isWorked = false
    /** Occupied circles relative to its center: roads, buildings and fields */
    private val taken = ArrayList<Spot>()

    fun getProps(): Map<PropType, FloatArray> = props.mapValues { it.value.toArray() }
    fun getDecals(): Map<Boolean, PropGeometry> = decals.mapValues { PropGeometry(it.value.vertices.toArray(), it.value.indices.toShortArray()) }

    fun add(hex: HexCoord, tile: RenderTile) {
        taken.clear()
        fogged = !tile.visible
        isWorked = tile.improvement != null
        if (tile.wonder != null) return addWonder(hex, tile)
        if (tile.roads != 0) addRoads(hex, tile)
        tile.city?.let { return addCity(hex, tile, it) }
        if (tile.improvement != null) ImprovementKit(hex, tile).build()
        else if (tile.resource != null) ImprovementKit(hex, tile).addWild(tile.resource)
        if (tile.fallout && !tile.biome.isWater) ImprovementKit(hex, tile).addFallout()
        when (tile.feature) {
            Feature.Ice -> addIce(hex)
            Feature.Oasis, Feature.Lake, Feature.Atoll, Feature.Spring -> addShoreGrowth(hex, tile.feature)
            Feature.Marsh -> addReeds(hex)
            else -> {}
        }
        if (tile.biome.isWater) return
        addUndergrowth(hex, tile)
        if (tile.vegetation != Vegetation.None && tile.relief != Relief.Mountain) addForest(hex, tile)
    }

    /** Deterministic 0..1 value for the [n]th random decision on a tile */
    private fun random(hex: HexCoord, n: Int): Float {
        var h = hex.x * 374761393 + hex.y * 668265263 + n * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777216f
    }

    /** Samples solid ground belonging to [hex], or returns null */
    private fun land(hex: HexCoord, dx: Float, dy: Float, riverMargin: Float = 0.2f): TerrainSample? {
        val x = HexGeometry.centerX(hex) + dx
        val y = HexGeometry.centerY(hex) + dy
        if (HexGeometry.nearest(x, y) != hex) return null
        val s = field.sample(x, y, sample)
        return s.takeIf { it.river >= riverMargin && it.height >= 0.07f && it.unexplored <= 0.1f }
    }

    private fun isTaken(dx: Float, dy: Float, radius: Float) =
        taken.any { val reach = it.radius + radius; (it.dx - dx) * (it.dx - dx) + (it.dy - dy) * (it.dy - dy) < reach * reach }

    private fun place(hex: HexCoord, dx: Float, dy: Float, s: TerrainSample, type: PropType, scale: Float, n: Int) =
        put(type, hex, dx, dy, s.height - 0.006f, scale, random(hex, n) * 6.28f, random(hex, n + 1), s.fog)

    private fun put(type: PropType, hex: HexCoord, dx: Float, dy: Float, height: Float, scale: Float, angle: Float, tint: Float = 0.5f, fog: Float = if (fogged) 1f else 0f) =
        props.getOrPut(type) { FloatList(64) }.addInstance(HexGeometry.centerX(hex) + dx, height, HexGeometry.centerY(hex) + dy, scale, angle, tint, fog)

    private fun addForest(hex: HexCoord, tile: RenderTile) {
        val jungle = tile.vegetation == Vegetation.Jungle
        val spacing = if (jungle) 0.125f else 0.118f
        val placed = ArrayList<Pair<Float, Float>>()
        for (attempt in 0 until 260) {
            val radius = sqrt(random(hex, attempt * 5)) * 1.0f
            val angle = random(hex, attempt * 5 + 1) * 2 * PI.toFloat()
            val dx = radius * cos(angle)
            val dy = radius * sin(angle)
            if (placed.any { (px, py) -> (px - dx) * (px - dx) + (py - dy) * (py - dy) < spacing * spacing }) continue
            if (isTaken(dx, dy, 0.05f)) continue
            val s = land(hex, dx, dy) ?: continue
            if (s.mountain > 0.45f) continue
            placed += dx to dy
            val coniferChance = when (tile.biome) {
                Biome.Tundra, Biome.Snow -> 1f
                else -> if (tile.relief == Relief.Hill) 0.6f else 0.18f
            }
            val pick = random(hex, attempt * 5 + 2)
            val variant = random(hex, attempt * 5 + 5000)
            // Only some trunks are left
            if (tile.fallout && pick < 0.45f) continue
            val type = when {
                tile.fallout -> if (variant < 0.4f) PropType.DeadTree0 else if (variant < 0.75f) PropType.DeadTree1 else PropType.DeadTree2
                jungle -> if (variant < 0.12f) PropType.Palm else if (variant < 0.6f) PropType.Jungle0 else PropType.Jungle1
                pick < coniferChance -> if (variant < 0.55f) PropType.Conifer0 else PropType.Conifer1
                else -> if (variant < 0.4f) PropType.Broadleaf0 else if (variant < 0.75f) PropType.Broadleaf1 else PropType.Broadleaf2
            }
            place(hex, dx, dy, s, type, (if (type == PropType.Palm) 0.8f else if (jungle) 0.72f else 0.66f) + 0.36f * random(hex, attempt * 5 + 3), attempt * 5 + 6000)
        }
    }

    /** Grass, bushes and stones in loose groups, so open ground does not look empty */
    private fun addUndergrowth(hex: HexCoord, tile: RenderTile) {
        val wooded = tile.vegetation != Vegetation.None
        if (tile.fallout) return
        for (group in 0 until 7) {
            val n = 10000 + group * 100
            val angle = random(hex, n) * 6.28f
            val radius = sqrt(random(hex, n + 1)) * 0.95f
            val kind = random(hex, n + 2)
            val type = when (if (tile.feature == Feature.FloodPlains) Biome.Grass else tile.biome) {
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
                if (isTaken(dx, dy, 0.03f)) continue
                val s = land(hex, dx, dy, 0.17f) ?: continue
                place(hex, dx, dy, s, type, 0.5f + 0.7f * random(hex, m + 2), m + 3)
            }
        }
        // Palms where the desert has water
        if (tile.biome == Biome.Desert && tile.relief == Relief.Flat && !isWorked) for (i in 0 until 40) {
            val angle = random(hex, 20000 + i * 5) * 6.28f
            val radius = sqrt(random(hex, 20001 + i * 5))
            val s = land(hex, radius * cos(angle), radius * sin(angle), 0.15f) ?: continue
            if (s.river < 0.36f && random(hex, 20002 + i * 5) < 0.7f)
                place(hex, radius * cos(angle), radius * sin(angle), s, PropType.Palm, 0.55f + 0.3f * random(hex, 20003 + i * 5), 21000 + i * 2)
        }
    }

    private fun addCity(hex: HexCoord, tile: RenderTile, city: CityLook) {
        val center = field.sample(HexGeometry.centerX(hex), HexGeometry.centerY(hex), sample)
        val level = center.height
        val fog = center.fog
        val harbour = addHarbour(hex, city, fog)
        // Reach out a bit beyond level ground
        fun isBuildable(x: Float, y: Float): Boolean {
            if (isTaken(x, y, CityPlan.WONDER_RADIUS * 0.8f)) return false
            return (0 until 8).all { i ->
                val angle = i * PI.toFloat() / 4
                val ground = land(hex, x + cos(angle) * CityPlan.WONDER_RADIUS * 0.9f, y + sin(angle) * CityPlan.WONDER_RADIUS * 0.9f, 0.17f)
                ground != null && abs(ground.height - level) < 0.035f
            }
        }
        // Land in all directions, asked for quite often
        val reach = FloatArray(REACH_STEPS) { i ->
            val angle = i * 2 * PI.toFloat() / REACH_STEPS
            (10..17).map { it * 0.05f }.firstOrNull { land(hex, it * cos(angle), it * sin(angle), 0.2f) == null } ?: 0.9f
        }
        fun reach(angle: Float): Float {
            val at = Math.floorMod((angle / (2 * PI.toFloat()) * REACH_STEPS * 64).toInt(), REACH_STEPS * 64) / 64f
            val i = at.toInt()
            return reach[i] + (reach[(i + 1) % REACH_STEPS] - reach[i]) * (at - i)
        }
        val plan = CityPlan(city, CitySite((0 until 6).filter { tile.roadTo(it) != Road.None }.toSet(), harbour, { sway(hex, tile, it) }, ::isBuildable, ::reach)) { random(hex, 30000 + it) }
        val roads = ArrayList(taken)
        for (building in plan.buildings) {
            var height = level
            val isTree = building.type <= PropType.Rock1
            if (building.outside) { // On whatever ground there is, avoiding rivers, coasts and roads
                if (roads.any { (it.dx - building.x) * (it.dx - building.x) + (it.dy - building.y) * (it.dy - building.y) < (it.radius + 0.025f) * (it.radius + 0.025f) }) continue
                height = land(hex, building.x, building.y, 0.24f)?.height ?: continue
                // Slopes are fine as long as nothing hangs in the air
                for (i in 0 until 4) if (!isTree) {
                    val corner = land(hex, building.x + (i / 2 - 0.5f) * 0.08f, building.y + (i % 2 - 0.5f) * 0.08f, 0.2f)?.height ?: -1f
                    height = if (abs(corner - height) < 0.045f) min(corner, height) else -1f
                }
                if (height < 0) continue
                height -= 0.004f
            }
            if (isTree) {
                val type = when (tile.biome) {
                    Biome.Desert -> PropType.Palm
                    Biome.Tundra, Biome.Snow -> PropType.Conifer0
                    else -> building.type
                }
                put(type, hex, building.x, building.y, height - 0.004f, building.scale * if (type == PropType.Palm) 1.3f else 1f, building.angle, building.angle / 6.3f, fog)
            } else {
                taken += Spot(building.x, building.y, 0.04f)
                put(building.type, hex, building.x, building.y, height, building.scale, -building.angle, 0.5f, fog)
            }
        }
        addCityGround(hex, city, plan)
        val kit = ImprovementKit(hex, tile)
        if (tile.biome != Biome.Snow) for (garden in plan.gardens) kit.garden(garden, tile.biome == Biome.Desert || tile.biome == Biome.Tundra)
    }

    /** Trodden earth or pavement up to the outline of a city, a square in its middle, and the main streets */
    private fun addCityGround(hex: HexCoord, city: CityLook, plan: CityPlan) {
        val ancient = city.style == CityStyle.Ancient
        area(hex, Surface.Dirt, 0.0035f, if (plan.isModern) 0.62f else 0.85f, true) { plan.groundRadius(it) * 1.16f }
        if (plan.isModern) area(hex, Surface.Pavement, 0.0045f, 1f, false) { plan.groundRadius(it) * (1 + 0.02f * sin(it * 7)) }
        val paved = if (ancient) Surface.Dirt else if (plan.isModern) Surface.Pavement else Surface.Cobble
        area(hex, paved, 0.0060f, if (ancient) 1.12f else if (plan.isModern) 1.9f else 1f, ancient) { (0.165f + 0.012f * sin(it * 3 + 1) + 0.008f * sin(it * 5)) * if (ancient) 1.2f else 1f }
        for ((i, line) in plan.streets.withIndex()) {
            val isRoad = plan.streetEdges[i] !in plan.quietEdges
            // Real roads continue, others end where the city does
            val points = ArrayList<Float>()
            for (k in 0 until line.size / 2) {
                val x = line[k * 2]
                val y = line[k * 2 + 1]
                val limit = plan.groundRadius(atan2(y, x)) + if (isRoad) 0f else 0.05f
                if (x * x + y * y > limit * limit || plan.wonders.any { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) < 0.016f }) break
                points += x; points += y
            }
            if (points.size >= 6) ribbon(hex, points.toFloatArray(), CityPlan.STREET_WIDTH, if (ancient) Surface.Road else if (plan.isModern) Surface.Pavement else Surface.Cobble, 0.0072f) { _, _ -> }
        }
    }

    /** A flat piece of ground around the center of a tile, up to a distance by direction */
    private fun area(hex: HexCoord, surface: Surface, lift: Float, shade: Float, isRagged: Boolean, radius: (Float) -> Float) {
        val target = decals.getOrPut(fogged) { Decals() }
        val first = target.count
        val rings = 5
        val sides = 32
        for (ring in 0..rings) for (side in 0 until sides) {
            val angle = side * 2 * PI.toFloat() / sides
            val part = ring / rings.toFloat()
            val x = part * radius(angle) * cos(angle)
            val y = part * radius(angle) * sin(angle)
            // One picture with ragged edges, or a repeating one
            if (isRagged) vertex(target, hex, x, y, surface, 0.5f + 0.5f * part * cos(angle), 0.5f - 0.5f * part * sin(angle), shade = shade, lift = lift)
            else vertex(target, hex, x, y, surface, fold(x / 0.34f + 8), fold(y / 0.34f + 8), shade = shade, lift = lift)
        }
        for (ring in 0 until rings) for (side in 0 until sides) {
            val next = (side + 1) % sides
            quad(target, first + (ring + 1) * sides + side, first + (ring + 1) * sides + next, first + ring * sides + side, first + ring * sides + next)
        }
    }

    /** Where the sea is next to a city
     *  @return Which edge that is, for a street to it */
    private fun addHarbour(hex: HexCoord, city: CityLook, fog: Float): Int? {
        val direction = (0 until 6).firstOrNull { map.get(hex.x + HexGeometry.neighborX[it], hex.y + HexGeometry.neighborY[it])?.biome == Biome.Coast } ?: return null
        if (city.size == 1) return direction
        val towardsX = HexGeometry.centerX(HexGeometry.neighborX[direction], HexGeometry.neighborY[direction]) / HexGeometry.SQRT3
        val towardsY = HexGeometry.centerY(HexGeometry.neighborX[direction], HexGeometry.neighborY[direction]) / HexGeometry.SQRT3
        val shore = (60..115).map { it / 100f }.firstOrNull { field.height(HexGeometry.centerX(hex) + towardsX * it, HexGeometry.centerY(hex) + towardsY * it) < 0.01f } ?: return direction
        val angle = atan2(towardsY, towardsX) + PI.toFloat() / 2
        fun put(type: PropType, along: Float, out: Float, height: Float, turn: Float = 0f) =
            put(type, hex, towardsX * (shore + out) - towardsY * along, towardsY * (shore + out) + towardsX * along, height, 1f, -(angle + turn), 0.5f, fog)
        val modern = city.style >= CityStyle.Industrial
        put(if (modern) PropType.Quay else PropType.Jetty, 0f, 0f, TerrainField.WATER_LEVEL)
        if (!modern) {
            put(PropType.Boat, 0.072f, 0.17f, TerrainField.WATER_LEVEL, 0.1f)
            put(PropType.Boat, -0.068f, 0.09f, TerrainField.WATER_LEVEL, 3.1f)
        }
        for (side in floatArrayOf(-0.11f, 0.11f)) {
            val x = towardsX * (shore - 0.12f) - towardsY * side
            val y = towardsY * (shore - 0.12f) + towardsX * side
            val ground = land(hex, x, y, 0.24f)?.height ?: continue
            put(if (modern) PropType.Warehouse1 else PropType.Warehouse0, side, -0.12f, ground)
            taken += Spot(x, y, 0.06f)
        }
        taken += Spot(towardsX * (shore - 0.05f), towardsY * (shore - 0.05f), 0.08f)
        return direction
    }

    private fun addWonder(hex: HexCoord, tile: RenderTile) {
        val wonder = tile.wonder!!
        val height = if (wonder.inWater) TerrainField.WATER_LEVEL else field.sample(HexGeometry.centerX(hex), HexGeometry.centerY(hex) + 0.5f, sample).height
        put(PropType.of(wonder), hex, 0f, 0f, height, 1f, 0f)
        if (tile.feature != Feature.None) addShoreGrowth(hex, tile.feature)
    }

    private fun addIce(hex: HexCoord) {
        val floes = ArrayList<Spot>()
        for (attempt in 0 until 60) {
            val n = 50000 + attempt * 6
            val radius = sqrt(random(hex, n)) * 0.92f
            val angle = random(hex, n + 1) * 6.28f
            val size = if (attempt < 12) 1f + 0.8f * random(hex, n + 2) else 0.4f + 0.6f * random(hex, n + 2)
            val spot = Spot(radius * cos(angle), radius * sin(angle), 0.17f * size)
            if (floes.any { val reach = it.radius + spot.radius; (it.dx - spot.dx) * (it.dx - spot.dx) + (it.dy - spot.dy) * (it.dy - spot.dy) < reach * reach }) continue
            val x = HexGeometry.centerX(hex) + spot.dx
            val y = HexGeometry.centerY(hex) + spot.dy
            if (HexGeometry.nearest(x, y) != hex || field.height(x, y) > -0.03f) continue
            floes += spot
            put(if (random(hex, n + 3) < 0.7f) PropType.Ice0 else PropType.Ice1, hex, spot.dx, spot.dy, TerrainField.WATER_LEVEL, size, random(hex, n + 4) * 6.28f)
        }
    }

    /** Palms and bushes where there is water close by */
    private fun addShoreGrowth(hex: HexCoord, feature: Feature) {
        val centerY = if (feature == Feature.Spring) -0.12f else 0f
        val isLake = feature == Feature.Lake
        for (attempt in 0 until 170) {
            val n = 52000 + attempt * 6
            val radius = sqrt(random(hex, n)) * if (isLake) 0.95f else if (feature == Feature.Atoll) 0.85f else 0.72f
            val angle = random(hex, n + 1) * 6.28f
            val dx = radius * cos(angle)
            val dy = radius * sin(angle) + centerY
            if (isTaken(dx, dy, 0.03f)) continue
            val s = field.sample(HexGeometry.centerX(hex) + dx, HexGeometry.centerY(hex) + dy, sample)
            if (HexGeometry.nearest(HexGeometry.centerX(hex) + dx, HexGeometry.centerY(hex) + dy) != hex || s.height < 0.035f || s.river < 0.2f) continue
            val pick = random(hex, n + 2)
            if (feature == Feature.Atoll && pick > 0.55f) continue
            val type = when {
                isLake -> if (pick < 0.35f) PropType.Broadleaf1 else if (pick < 0.65f) PropType.Bush else PropType.Tuft
                pick < 0.30f -> PropType.Palm
                pick < 0.60f -> PropType.Bush
                else -> PropType.Tuft
            }
            place(hex, dx, dy, s, type, 0.55f + 0.45f * random(hex, n + 3), n + 4)
            if (!type.small) taken += Spot(dx, dy, 0.04f)
        }
    }

    private fun addReeds(hex: HexCoord) {
        for (group in 0 until 26) {
            val n = 54000 + group * 60
            val radius = sqrt(random(hex, n)) * 0.95f
            val angle = random(hex, n + 1) * 6.28f
            for (i in 0 until 9) {
                val dx = radius * cos(angle) + (random(hex, n + 2 + i * 5) - 0.5f) * 0.24f
                val dy = radius * sin(angle) + (random(hex, n + 3 + i * 5) - 0.5f) * 0.24f
                val s = field.sample(HexGeometry.centerX(hex) + dx, HexGeometry.centerY(hex) + dy, sample)
                if (HexGeometry.nearest(HexGeometry.centerX(hex) + dx, HexGeometry.centerY(hex) + dy) != hex || s.height !in -0.030f..0.055f || isTaken(dx, dy, 0.02f)) continue
                val scale = 0.9f + 0.8f * random(hex, n + 4 + i * 5)
                put(if (group % 7 == 0 && i == 0) PropType.Bush else PropType.Tuft, hex, dx, dy, s.height - 0.008f, scale, random(hex, n + 5 + i * 5) * 6.28f, 0.25f * random(hex, n + 6 + i * 5), s.fog)
            }
        }
    }

    //region Roads

    /** Roads run through the middles of edges, so those of neighbors meet */
    private fun addRoads(hex: HexCoord, tile: RenderTile) {
        val arms = (0 until 6).filter { tile.roadTo(it) != Road.None }
        fun edgeX(i: Int) = (HexGeometry.centerX(HexGeometry.neighborX[i], HexGeometry.neighborY[i])) / 2
        fun edgeY(i: Int) = (HexGeometry.centerY(HexGeometry.neighborX[i], HexGeometry.neighborY[i])) / 2
        fun kind(road: Road) = if (road == Road.Railroad) Surface.Rail else Surface.Road
        if (arms.size == 2 && !tile.settlement) {
            val (a, b) = arms
            // Two halves, as each may be of a different kind
            val bend = 0.35f
            val midX = (edgeX(a) + edgeX(b)) / 4 * bend
            val midY = (edgeY(a) + edgeY(b)) / 4 * bend
            for (arm in arms) {
                val other = if (arm == a) b else a
                // Tangents agree in the middle
                val tangentX = edgeX(arm) - edgeX(other)
                val tangentY = edgeY(arm) - edgeY(other)
                road(hex, tile, arm, edgeX(arm), edgeY(arm), midX, midY, midX + tangentX * 0.22f, midY + tangentY * 0.22f, kind(tile.roadTo(arm)))
            }
        } else for (arm in arms) {
            val sway = sway(hex, tile, arm)
            road(hex, tile, arm, edgeX(arm), edgeY(arm), 0f, 0f, edgeX(arm) * 0.45f - edgeY(arm) * sway, edgeY(arm) * 0.45f + edgeX(arm) * sway, kind(tile.roadTo(arm)))
        }
    }

    /** Straight where units stand before a city */
    private fun sway(hex: HexCoord, tile: RenderTile, arm: Int) = if (tile.settlement && arm == 2) 0f else (random(hex, 60000 + arm) - 0.5f) * 0.22f

    /** A cubic curve from the edge, which it leaves at a right angle, to a point within */
    private fun road(hex: HexCoord, tile: RenderTile, arm: Int, x0: Float, y0: Float, x1: Float, y1: Float, controlX: Float, controlY: Float, surface: Surface) {
        ribbon(hex, CityPlan.curve(x0, y0, x1, y1, controlX, controlY), ROAD_WIDTH, surface) { x, y -> taken += Spot(x, y, ROAD_WIDTH * 0.75f) }
        // Each edge belongs to the tile above it, so there is one bridge per crossing
        val river = when (arm) { 1 -> tile.hasBottomRightRiver; 2 -> tile.hasBottomRiver; 3 -> tile.hasBottomLeftRiver; else -> false }
        if (!river) return
        val norm = sqrt(x0 * x0 + y0 * y0)
        // Its bed winds a bit, so look for it
        val crossing = (-6..6).minByOrNull { step ->
            field.sample(HexGeometry.centerX(hex) + x0 * (1 + step * 0.035f), HexGeometry.centerY(hex) + y0 * (1 + step * 0.035f), sample).river + abs(step) * 0.002f }!!
        put(PropType.Bridge, hex, x0 * (1 + crossing * 0.035f), y0 * (1 + crossing * 0.035f), BRIDGE_HEIGHT, 1f, -atan2(y0 / norm, x0 / norm))
    }

    /** @param points x and y alternating
     *  @param lift Above the ground
     *  @param visit Called for all points */
    private fun ribbon(hex: HexCoord, points: FloatArray, width: Float, surface: Surface, lift: Float = 0.005f, visit: (Float, Float) -> Unit) {
        val target = decals.getOrPut(fogged) { Decals() }
        val first = target.count
        val steps = points.size / 2 - 1
        fun x(i: Int) = points[i * 2]
        fun y(i: Int) = points[i * 2 + 1]
        var length = 0f
        for (i in 0..steps) {
            val before = max(i - 1, 0)
            val after = min(i + 1, steps)
            var alongX = x(after) - x(before)
            var alongY = y(after) - y(before)
            val norm = max(sqrt(alongX * alongX + alongY * alongY), 1e-5f)
            alongX /= norm; alongY /= norm
            if (i > 0) length += sqrt((x(i) - x(i - 1)) * (x(i) - x(i - 1)) + (y(i) - y(i - 1)) * (y(i) - y(i - 1)))
            visit(x(i), y(i))
            for (side in -1..1) vertex(target, hex, x(i) - alongY * side * width, y(i) + alongX * side * width, surface, (side + 1) / 2f, fold(length / 0.24f), BRIDGE_HEIGHT, lift = lift)
        }
        for (row in 0 until steps) for (side in 0..1) quad(target, first + row * 3 + side, first + row * 3 + side + 1, first + row * 3 + side + 3, first + row * 3 + side + 4)
    }

    /** Continues mirrored beyond 0..1, as the texture is part of an atlas */
    private fun fold(t: Float): Float = abs(Math.floorMod((t * 4096).toInt(), 8192) / 4096f - 1)

    private fun vertex(target: Decals, hex: HexCoord, dx: Float, dy: Float, surface: Surface, u: Float, v: Float, minHeight: Float = -1f, shade: Float = 1f, lift: Float = 0.005f) {
        val x = HexGeometry.centerX(hex) + dx
        val y = HexGeometry.centerY(hex) + dy
        field.normal(x, y, normal)
        val color = colors.getValue(surface)
        target.vertices.run {
            add(x); add(max(field.height(x, y), minHeight) + lift); add(-y)
            add(normal[0]); add(normal[1]); add(normal[2])
            add((surface.cell % 4 + 0.02f + 0.96f * u) / 4); add((surface.cell / 4 + 0.02f + 0.96f * v) / 6)
            add(ChunkMesher.pack(sqrt(color[0] * shade), sqrt(color[1] * shade), sqrt(color[2] * shade), 0f))
        }
    }
    private val normal = FloatArray(3)

    private fun quad(target: Decals, a: Int, b: Int, c: Int, d: Int) {
        if (d > 65535) return
        for (i in intArrayOf(a, b, c, c, b, d)) target.indices += i.toShort()
    }

    //endregion

    /** Places the parts of one tile's improvement */
    private inner class ImprovementKit(private val hex: HexCoord, private val tile: RenderTile) {
        /** For each decision a new number */
        private var n = 40000
        private fun next() = random(hex, n++)
        private fun next(from: Float, to: Float) = from + (to - from) * next()

        fun build() {
            when (tile.improvement!!) {
                Improvement.Farm -> fields(Surface.Wheat, Surface.Crops, Surface.Soil) { building(PropType.Barn, 1.1f, 0.10f); repeat(3) { scatter(PropType.Haystack, 1f, 0.03f) } }
                Improvement.Polder -> fields(Surface.Crops, Surface.Crops, Surface.Soil) { building(PropType.Windmill, 1.5f, 0.09f); building(PropType.Windmill, 1.4f, 0.09f); scatter(PropType.House1, 1.1f, 0.06f) }
                Improvement.Plantation -> { building(PropType.Barn, 1f, 0.10f); orchard(crops[tile.resource]) }
                Improvement.TerraceFarm -> terraces()
                Improvement.Pasture -> { building(PropType.Barn, 1.05f, 0.10f); pen(); animals() } // The herd stays inside
                Improvement.Mine -> {
                    building(PropType.MineEntrance, 1.45f, 0.20f)
                    building(PropType.Headframe, 1.25f, 0.10f)
                    repeat(3) { scatter(PropType.Cart, 1.1f, 0.035f) }
                    val ore = ores[tile.resource]
                    repeat(5) { scatter(if (it < 3 && ore != null) ore else PropType.Rock1, if (it < 3 && ore != null) 1.4f else 0.9f, 0.05f) }
                    patch(0.50f)
                }
                Improvement.Quarry -> {
                    building(PropType.Quarry, 1.45f, 0.24f)
                    building(PropType.Crane, 1.3f, 0.07f)
                    scatter(PropType.Crane, 1.2f, 0.07f)
                    ores[tile.resource]?.let { ore -> repeat(3) { scatter(ore, 1.2f, 0.05f) } }
                    repeat(3) { scatter(PropType.Cart, 1.1f, 0.035f) }
                    patch(0.56f)
                }
                Improvement.LumberMill -> {
                    building(PropType.Sawmill, 1.45f, 0.14f)
                    repeat(3) { scatter(PropType.Logs, 1.2f, 0.07f, 0.55f) }
                    repeat(9) { scatter(PropType.Stump, 1.1f, 0.035f, 0.6f) }
                }
                Improvement.TradingPost -> {
                    building(PropType.House1, 1.35f, 0.09f)
                    building(PropType.House0, 1.25f, 0.08f)
                    repeat(2) { building(PropType.Stall0, 1.35f, 0.07f); building(PropType.Stall1, 1.35f, 0.07f) }
                    repeat(4) { scatter(PropType.Crates, 1.1f, 0.04f, 0.5f) }
                    patch(0.46f)
                }
                Improvement.Camp -> {
                    building(PropType.Tent, 1.5f, 0.09f)
                    building(PropType.RedTent, 1.45f, 0.09f)
                    scatter(PropType.Tent, 1.3f, 0.09f, 0.45f)
                    scatter(PropType.Campfire, 1.2f, 0.035f, 0.3f)
                    repeat(2) { scatter(PropType.Rack, 1.3f, 0.05f, 0.5f) }
                    herds[tile.resource]?.let { herd(it, 4, 0.66f) }
                }
                Improvement.OilWell -> {
                    building(PropType.Derrick, 1.5f, 0.08f)
                    repeat(3) { building(PropType.Pumpjack, 1.2f, 0.12f) }
                    patch(0.48f)
                }
                Improvement.OffshorePlatform -> afloat(PropType.Platform, 1.6f, 0f, 0f)
                Improvement.FishingBoats -> {
                    repeat(4) { val a = next(0f, 1.57f) + it * 1.57f; afloat(PropType.Boat, 1.9f, 0.46f * cos(a), 0.46f * sin(a)) }
                    repeat(2) { val a = next(0f, 3.14f) + it * 3.14f; afloat(PropType.Buoys, 1.5f, 0.42f * cos(a), 0.42f * sin(a)) }
                    tile.resource?.let(::addInWater)
                }
                Improvement.Fort -> building(PropType.Fort, 1.75f, 0.24f)
                Improvement.Citadel -> building(PropType.Citadel, 1.5f, 0.38f)
                Improvement.Academy -> { building(PropType.Academy, 1.65f, 0.26f); gardens() }
                Improvement.Landmark -> { building(PropType.Landmark, 1.7f, 0.20f); gardens() }
                Improvement.HolySite -> { building(PropType.Shrine, 1.65f, 0.26f); gardens() }
                Improvement.Manufactory -> { building(PropType.Manufactory, 1.6f, 0.24f); repeat(3) { scatter(PropType.Crates, 1.3f, 0.05f) }; scatter(PropType.House2, 1.2f, 0.07f); patch(0.50f) }
                Improvement.CustomsHouse -> { building(PropType.Customs, 1.75f, 0.22f); repeat(2) { building(PropType.Stall1, 1.3f, 0.07f) }; repeat(3) { scatter(PropType.Crates, 1.2f, 0.05f) }; patch(0.46f) }
                Improvement.Moai -> repeat(6) { building(PropType.Moai, next(1.2f, 1.7f), 0.06f) }
                Improvement.AncientRuins -> { building(PropType.Ruin, 1.7f, 0.22f); repeat(4) { scatter(PropType.Rock0, 0.8f, 0.05f) } }
                Improvement.CityRuins -> repeat(9) { scatter(PropType.Rubble, next(1.1f, 1.6f), 0.09f, 0.65f) }
                Improvement.BarbarianCamp -> building(PropType.Barbarians, 1.55f, 0.32f)
            }
            if (!tile.pillaged) return
            repeat(6) { scatter(PropType.Rubble, next(0.9f, 1.4f), 0.03f, 0.55f) }
        }

        /** The lowest ground below a round footprint, or null if it does not fit at all. */
        private fun foundation(dx: Float, dy: Float, radius: Float): Float? {
            var lowest = Float.MAX_VALUE
            for (i in -1 until 6) {
                val angle = i * 1.047f
                val r = if (i < 0) 0f else radius
                lowest = min(lowest, (land(hex, dx + r * cos(angle), dy + r * sin(angle), 0.16f) ?: return null).height)
            }
            // Models reach below ground, so they need not be sunk all the way on slopes
            return lowest + (land(hex, dx, dy, 0.16f)!!.height - lowest) * 0.5f
        }

        /** At the free place closest to the center, front to the south. Large ones shrink where there is not enough space. */
        private fun building(type: PropType, scale: Float, radius: Float) {
            // Broken ones leave gaps
            if (tile.pillaged && taken.count { it.radius >= 0.06f } > 0 && next() < 0.4f) return
            for (shrink in floatArrayOf(1.35f, 1.1f, 0.85f, 0.65f)) {
                val r = radius * shrink
                var best: Spot? = null
                var bestHeight = 0f
                var bestCost = Float.MAX_VALUE
                for (attempt in 0 until 50) {
                    val reach = if (attempt == 0) 0f else sqrt(next()) * (0.80f - r).coerceAtLeast(0f)
                    val angle = next() * 6.28f
                    val dx = reach * cos(angle)
                    val dy = reach * sin(angle)
                    if (reach >= bestCost || isTaken(dx, dy, r)) continue
                    bestHeight = foundation(dx, dy, r * 0.8f) ?: continue
                    best = Spot(dx, dy, r)
                    bestCost = reach
                }
                if (best == null) continue
                taken += best
                put(type, hex, best.dx, best.dy, bestHeight - 0.004f, scale * shrink, next(-0.3f, 0.3f))
                return
            }
        }

        private fun scatter(type: PropType, scale: Float, radius: Float, within: Float = 0.75f) {
            for (attempt in 0 until 12) {
                val reach = sqrt(next()) * within
                val angle = next() * 6.28f
                val dx = reach * cos(angle)
                val dy = reach * sin(angle)
                val turn = next() * 6.28f
                if (isTaken(dx, dy, radius)) continue
                val height = foundation(dx, dy, radius) ?: continue
                taken += Spot(dx, dy, radius)
                return put(type, hex, dx, dy, height - 0.003f, scale * 1.2f, turn, next())
            }
        }

        private fun afloat(type: PropType, scale: Float, dx: Float, dy: Float) {
            if (tile.pillaged && next() < 0.5f) return
            if (field.height(HexGeometry.centerX(hex) + dx, HexGeometry.centerY(hex) + dy) > -0.04f) return
            put(type, hex, dx, dy, TerrainField.WATER_LEVEL, scale, if (type == PropType.Platform) 0.3f else next() * 6.28f)
        }

        private fun gardens() {
            repeat(7) { scatter(PropType.Bush, 1.1f, 0.05f, 0.7f) }
            repeat(4) { scatter(if (tile.biome == Biome.Desert) PropType.Palm else PropType.Broadleaf1, 0.6f, 0.07f, 0.8f) }
        }

        /** Trampled earth below everything */
        private fun patch(radius: Float) {
            val target = decals.getOrPut(fogged) { Decals() }
            val steps = 10
            val first = target.count
            for (row in 0..steps) for (column in 0..steps) {
                val u = column / steps.toFloat()
                val v = row / steps.toFloat()
                vertex(target, hex, (u * 2 - 1) * radius, (1 - v * 2) * radius, Surface.Dirt, u, v)
            }
            for (row in 0 until steps) for (column in 0 until steps) {
                val at = first + row * (steps + 1) + column
                val dx = ((column + 0.5f) / steps * 2 - 1) * radius
                val dy = (1 - (row + 0.5f) / steps * 2) * radius
                if (land(hex, dx, dy, 0.17f) != null) quad(target, at, at + 1, at + steps + 1, at + steps + 2)
            }
        }

        /** Plots of different crops in a grid that lies differently on each tile. [buildings] go first, as fields take what is left. */
        private fun fields(vararg kinds: Surface, buildings: () -> Unit) {
            buildings()
            val turn = next() * 3.14f
            val width = next(0.42f, 0.54f)
            val depth = next(0.30f, 0.40f)
            for (row in -4..4) for (column in -3..3) {
                val shift = if (row % 2 == 0) 0f else width * 0.4f
                val kind = kinds[(next() * kinds.size).toInt().coerceAtMost(kinds.size - 1)]
                val fallow = tile.pillaged && next() < 0.6f
                plot((column * width) + shift, row * depth, width - 0.016f, depth - 0.016f, turn, if (fallow) Surface.Soil else kind, next(0.85f, 1.12f))
            }
        }

        fun garden(garden: CityPlan.Garden, isDry: Boolean) {
            val c = cos(garden.angle)
            val s = sin(garden.angle)
            val kinds = if (isDry) listOf(Surface.Wheat, Surface.Soil) else listOf(Surface.Crops, Surface.Wheat, Surface.Crops, Surface.Soil)
            plot(garden.x * c + garden.y * s, -garden.x * s + garden.y * c, garden.width, garden.depth, garden.angle, kinds[(garden.kind * kinds.size).toInt().coerceAtMost(kinds.size - 1)], 0.8f + 0.4f * (garden.kind * 7 % 1f), 0.012f)
        }

        private fun plot(u0: Float, v0: Float, width: Float, depth: Float, turn: Float, surface: Surface, shade: Float, margin: Float = 0.045f) {
            val columns = 7
            val rows = 5
            val c = cos(turn)
            val s = sin(turn)
            fun x(column: Float, row: Float) = (u0 + (column / columns - 0.5f) * width) * c - (v0 + (row / rows - 0.5f) * depth) * s
            fun y(column: Float, row: Float) = (u0 + (column / columns - 0.5f) * width) * s + (v0 + (row / rows - 0.5f) * depth) * c
            val cells = (0 until rows * columns).filter {
                val dx = x(it % columns + 0.5f, it / columns + 0.5f)
                val dy = y(it % columns + 0.5f, it / columns + 0.5f)
                HexGeometry.nearest(dx * 1.05f, dy * 1.05f) == HexCoord.Zero && !isTaken(dx, dy, margin) && land(hex, dx, dy, 0.21f) != null
            }
            // Slivers look like litter
            if (cells.size < rows * columns / 4) return
            val target = decals.getOrPut(fogged) { Decals() }
            val first = target.count
            for (row in 0..rows) for (column in 0..columns)
                vertex(target, hex, x(column.toFloat(), row.toFloat()), y(column.toFloat(), row.toFloat()), surface, column / columns.toFloat(), row / rows.toFloat(), shade = shade)
            for (cell in cells) {
                val at = first + cell / columns * (columns + 1) + cell % columns
                quad(target, at, at + 1, at + columns + 1, at + columns + 2)
                worked += Spot(x(cell % columns + 0.5f, cell / columns + 0.5f), y(cell % columns + 0.5f, cell / columns + 0.5f), 0.05f)
            }
            taken += worked
            worked.clear()
        }
        private val worked = ArrayList<Spot>()

        private fun orchard(crop: PropType?) {
            val turn = next() * 3.14f
            for (row in -7..7) for (column in -8..8) {
                val u = column * 0.10f + next(-0.012f, 0.012f)
                val v = row * 0.20f
                val dx = u * cos(turn) - v * sin(turn)
                val dy = u * sin(turn) + v * cos(turn)
                val size = next(1.15f, 1.5f)
                // Those models are groups of plants
                if (crop != null && (row + column) % 2 != 0) continue
                if (tile.pillaged && next() < 0.6f) continue
                if (dx * dx + dy * dy > 0.72f || isTaken(dx, dy, 0.05f)) continue
                val s = land(hex, dx, dy) ?: continue
                place(hex, dx, dy, s, crop ?: PropType.Bush, size, n)
            }
            taken += Spot(0f, 0f, 0.80f)
        }

        /** Walls along contour lines, over a ground of crops */
        private fun terraces() {
            building(PropType.House2, 1.2f, 0.07f)
            val obstacles = ArrayList(taken)
            fields(Surface.Crops, Surface.Wheat, Surface.Crops) {}
            taken += obstacles
            val cell = 0.09f
            val count = 20
            val heights = Array(count + 1) { row -> FloatArray(count + 1) { column ->
                field.height(HexGeometry.centerX(hex) + (column - count / 2) * cell, HexGeometry.centerY(hex) + (row - count / 2) * cell) } }
            for (row in 0 until count) for (column in 0 until count) {
                val x = (column - count / 2) * cell
                val y = (row - count / 2) * cell
                if (obstacles.any { (it.dx - x) * (it.dx - x) + (it.dy - y) * (it.dy - y) < (it.radius + 0.07f) * (it.radius + 0.07f) }) continue
                if (land(hex, x + cell / 2, y + cell / 2) == null || (tile.pillaged && next() < 0.5f)) continue
                val corners = floatArrayOf(heights[row][column], heights[row][column + 1], heights[row + 1][column + 1], heights[row + 1][column])
                val lowest = corners.minOrNull()!!
                val highest = corners.maxOrNull()!!
                for (level in 1..12) {
                    val height = TERRACE_BASE + level * TERRACE_STEP
                    if (height !in lowest..highest) continue
                    // Marching squares
                    val crossings = ArrayList<Float>(4)
                    for (side in 0 until 4) {
                        val from = corners[side]
                        val to = corners[(side + 1) % 4]
                        if ((from < height) == (to < height)) continue
                        val t = (height - from) / (to - from)
                        crossings += x + cell * (when (side) { 0 -> t; 1 -> 1f; 2 -> 1 - t; else -> 0f })
                        crossings += y + cell * (when (side) { 0 -> 0f; 1 -> t; 2 -> 1f; else -> 1 - t })
                    }
                    if (crossings.size == 4) wall(crossings[0], crossings[1], crossings[2], crossings[3], height)
                }
            }
        }

        private fun wall(x0: Float, y0: Float, x1: Float, y1: Float, height: Float) {
            val target = decals.getOrPut(fogged) { Decals() }
            field.normal(HexGeometry.centerX(hex) + (x0 + x1) / 2, HexGeometry.centerY(hex) + (y0 + y1) / 2, normal)
            val steep = sqrt(normal[0] * normal[0] + normal[2] * normal[2])
            if (steep < 0.12f) return
            val outX = normal[0] / steep
            val outY = -normal[2] / steep
            val color = colors.getValue(Surface.Wall)
            val first = target.count
            // Foot, front edge, back edge
            for (rail in 0..3) for (end in 0..1) {
                val out = if (rail < 2) 0.012f else if (rail == 2) 0.012f else -0.014f
                val x = (if (end == 0) x0 else x1) + outX * out
                val y = (if (end == 0) y0 else y1) + outY * out
                val isTop = rail >= 2
                val shade = if (rail == 0) 0.55f else if (isTop) 1.15f else 0.9f
                target.vertices.run {
                    add(HexGeometry.centerX(hex) + x); add(height + if (rail == 0) -0.03f else 0.026f); add(-HexGeometry.centerY(hex) - y)
                    add(if (isTop) 0f else outX); add(if (isTop) 1f else 0f); add(if (isTop) 0f else -outY)
                    add((Surface.Wall.cell % 4 + 0.05f + 0.4f * end) / 4); add((Surface.Wall.cell / 4 + 0.1f + (if (rail == 0) 0.25f else if (rail == 3) 0.1f else 0f)) / 6)
                    add(ChunkMesher.pack(sqrt(color[0] * shade), sqrt(color[1] * shade), sqrt(color[2] * shade), 0f))
                }
            }
            quad(target, first, first + 1, first + 2, first + 3)
            quad(target, first + 4, first + 5, first + 6, first + 7)
        }

        private fun pen() {
            val sides = 15
            val radius = next(0.58f, 0.64f)
            val phase = next() * 6.28f
            for (i in 0 until sides) {
                val angle = 6.283f * i / sides
                val r = radius * (1 + 0.10f * sin(2 * angle + phase))
                val dx = r * cos(angle)
                val dy = r * sin(angle)
                if (isTaken(dx, dy, 0.02f) || (tile.pillaged && next() < 0.5f)) continue
                val s = land(hex, dx, dy) ?: continue
                put(PropType.Fence, hex, dx, dy, s.height, 6.283f * radius / sides / 0.155f, PI.toFloat() / 2 - angle + 0.2f * cos(2 * angle + phase))
            }
        }

        private fun animals() {
            val types = herds[tile.resource] ?: listOf(if (next() < 0.5f) PropType.Sheep else PropType.Cow)
            if (!tile.pillaged) repeat(9) { scatter(types[it * 3 / 9 % types.size], 1.6f, 0.035f, 0.46f) }
        }

        /** Loosely together, off the middle, where units are */
        private fun herd(types: List<PropType>, count: Int, distance: Float) {
            for (attempt in 0 until 8) {
                val angle = next() * 6.28f
                val x = distance * cos(angle)
                val y = distance * sin(angle)
                if (foundation(x, y, 0.12f) == null || isTaken(x, y, 0.05f)) continue
                val heading = next() * 6.28f
                var placed = 0
                for (i in 0 until count * 3) {
                    val dx = x + next(-0.25f, 0.25f)
                    val dy = y + next(-0.25f, 0.25f)
                    if (isTaken(dx, dy, 0.045f)) continue
                    val height = foundation(dx, dy, 0.035f) ?: continue
                    taken += Spot(dx, dy, 0.045f)
                    put(types[placed % types.size], hex, dx, dy, height - 0.003f, 2.2f * next(0.92f, 1.08f), heading + next(-0.7f, 0.7f), next())
                    if (++placed == count) break
                }
                return
            }
        }

        /** What nobody makes use of yet */
        fun addWild(resource: Resource) {
            if (tile.biome.isWater) return addInWater(resource)
            herds[resource]?.let { return herd(it, if (it[0] == PropType.Elephant) 3 else 5, 0.50f) }
            ores[resource]?.let { ore -> return patches(ore, 4, 1.8f, 0.09f) }
            crops[resource]?.let { crop -> return patches(crop, 7, if (crop == PropType.Palm) 0.8f else 1.5f, 0.075f) }
        }

        /** Close to each other, but with units in between if need be */
        private fun patches(type: PropType, count: Int, scale: Float, radius: Float) {
            val direction = next() * 6.28f
            for (i in 0 until count * 4) {
                if (taken.count { it.radius == radius } == count) return
                val angle = direction + next(-0.9f, 0.9f)
                val distance = next(0.32f, 0.72f)
                val dx = distance * cos(angle)
                val dy = distance * sin(angle)
                if (isTaken(dx, dy, radius)) continue
                val height = foundation(dx, dy, radius * 0.7f) ?: continue
                taken += Spot(dx, dy, radius)
                put(type, hex, dx, dy, height - 0.003f, scale * next(0.85f, 1.1f), next() * 6.28f, next())
            }
        }

        private fun addInWater(resource: Resource) {
            val type = swimmers[resource] ?: return
            val count = if (type == PropType.Whale) 2 else 4
            repeat(count) {
                val angle = (it + next(0.1f, 0.6f)) / count * 6.28f + 0.8f
                val distance = next(0.52f, 0.66f)
                afloat(type, if (type == PropType.Whale) 1.6f else 1.5f, distance * cos(angle), distance * sin(angle))
            }
        }

        fun addFallout() {
            repeat(3) { scatter(PropType.Toxic, next(0.9f, 1.4f), 0.07f, 0.70f) }
            repeat(3) { scatter(if (it == 0) PropType.DeadTree0 else PropType.DeadTree2, 1f, 0.05f) }
            repeat(4) { scatter(PropType.Rock1, 0.9f, 0.04f) }
        }
    }

    private fun FloatList.addInstance(x: Float, height: Float, y: Float, scale: Float, angle: Float, tint: Float, fog: Float) {
        add(x); add(height); add(-y); add(scale)
        add(cos(angle)); add(sin(angle)); add(tint); add(fog)
    }

    companion object {
        fun hasModel(resource: String) = Resource.of(resource).let { it != null && (it in herds || it in ores || it in crops || it in swimmers) }

        const val ROAD_WIDTH = 0.075f
        const val REACH_STEPS = 48
        const val BRIDGE_HEIGHT = 0.085f
        const val TERRACE_BASE = 0.12f
        const val TERRACE_STEP = 0.055f
        val colors = mapOf(
            Surface.Dirt to floatArrayOf(0.40f, 0.31f, 0.21f), Surface.Road to floatArrayOf(0.36f, 0.265f, 0.165f), Surface.Rail to floatArrayOf(0.46f, 0.41f, 0.35f),
            Surface.Wheat to floatArrayOf(0.44f, 0.325f, 0.11f), Surface.Crops to floatArrayOf(0.135f, 0.20f, 0.05f), Surface.Soil to floatArrayOf(0.27f, 0.19f, 0.115f), Surface.Wall to floatArrayOf(0.40f, 0.35f, 0.27f),
            Surface.Cobble to floatArrayOf(0.48f, 0.43f, 0.35f), Surface.Pavement to floatArrayOf(0.17f, 0.165f, 0.15f)
        )
        val herds = mapOf(Resource.Cattle to listOf(PropType.Cow), Resource.Sheep to listOf(PropType.Sheep), Resource.Horses to listOf(PropType.Horse, PropType.Horse, PropType.WhiteHorse), Resource.Deer to listOf(PropType.Deer),
            Resource.Bison to listOf(PropType.Bison), Resource.Ivory to listOf(PropType.Elephant), Resource.Furs to listOf(PropType.Fox))
        val ores = mapOf(Resource.Iron to PropType.Iron, Resource.Coal to PropType.Coal, Resource.Copper to PropType.Copper, Resource.Aluminum to PropType.Aluminum, Resource.Uranium to PropType.Uranium, Resource.Gold to PropType.Gold,
            Resource.Silver to PropType.Silver, Resource.Gems to PropType.Gems, Resource.Salt to PropType.Salt, Resource.Marble to PropType.Marble, Resource.Stone to PropType.Stone, Resource.Oil to PropType.Oil)
        val crops = mapOf(Resource.Bananas to PropType.Palm, Resource.Wheat to PropType.Wheat, Resource.Cotton to PropType.Cotton, Resource.Dyes to PropType.Dyes, Resource.Incense to PropType.Incense, Resource.Silk to PropType.Silk,
            Resource.Spices to PropType.Spices, Resource.Wine to PropType.Wine, Resource.Sugar to PropType.Sugar, Resource.Citrus to PropType.Citrus, Resource.Cocoa to PropType.Cocoa, Resource.Truffles to PropType.Truffles)
        val swimmers = mapOf(Resource.Fish to PropType.Fish, Resource.Whales to PropType.Whale, Resource.Crab to PropType.Crab)
    }
}
