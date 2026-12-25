package com.unciv.renderer3d.terrain

import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.Culture
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.WorldWonder
import com.unciv.renderer3d.terrain.PropType.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The surroundings a city has to fit into
 *
 * @property roads Edges with a road, see [HexGeometry.neighborX]
 * @property harbour Edge with the harbour
 * @property isBuildable Whether there is enough level ground for a wonder around a point outside
 * @property reach How far there is land in a direction
 */
class CitySite(val roads: Set<Int> = emptySet(), val harbour: Int? = null, val sway: (Int) -> Float = { 0f },
               val isBuildable: (x: Float, y: Float) -> Boolean = { _, _ -> true }, val reach: (angle: Float) -> Float = { 1f })

/**
 * What stands where in a city. Every city has an outline of its own. Main streets lead from its center to roads and harbour, with houses along them, and lanes
 * follow the outline in between. From the industrial era on there are blocks in the middle, on a grid that lies differently in every city.
 *
 * All lots are laid out for the largest size, and [CityLook.size] only tells which of them are in use. So growing adds buildings, but does not change
 * those already there.
 *
 * @param random 0..1 value for a number below 10000, always the same for the same city
 */
class CityPlan(private val city: CityLook, private val site: CitySite = CitySite(), private val random: (Int) -> Float) {
    /** @property outside Beyond the ground that is level for sure, so there may be no room */
    class Building(val type: PropType, val x: Float, val y: Float, val angle: Float, val scale: Float, val outside: Boolean)
    /** A garden or small field. [kind] is 0..1. */
    class Garden(val x: Float, val y: Float, val angle: Float, val width: Float, val depth: Float, val kind: Float)

    /** @property tall Used in the middle, then come [houses], then [outskirts] */
    private class Kit(val landmark: PropType, val landmarkScale: Float, val special: List<PropType>, val tall: List<PropType>, val houses: List<PropType>, val outskirts: List<PropType>)
    private class Circle(val x: Float, val y: Float, val radius: Float)

    val buildings: List<Building> get() = result
    private val result = ArrayList<Building>()
    val gardens = ArrayList<Garden>()
    private val kit = regionalKits[city.culture]?.get(city.style) ?: kits.getValue(city.style)
    private val large = city.size >= 3
    val isModern = city.style >= CityStyle.Industrial

    /** Edges the main streets lead to. South is where units and the camera are. */
    val streetEdges: List<Int> = LinkedHashSet<Int>().apply {
        add(SOUTH)
        addAll(site.roads.sorted())
        site.harbour?.let { add(it) }
        // Not right next to each other
        for (edge in (0 until 6).sortedBy { random(8100 + it) }) if (size < 3 && (edge + 1) % 6 !in this && (edge + 5) % 6 !in this) add(edge)
    }.toList()
    /** Those which are only there because a city has some streets anyway */
    val quietEdges = streetEdges.toSet() - site.roads - setOfNotNull(site.harbour)
    /** Points from the center outwards, x and y alternating */
    val streets: List<FloatArray> = streetEdges.map { edge -> curve(edge, site.sway(edge)).let { line -> FloatArray(line.size) { line[line.size - 2 - it / 2 * 2 + it % 2] } } }

    private val phases = FloatArray(3) { random(8000 + it) * 2 * PI.toFloat() }
    private val bends = FloatArray(4) { random(8010 + it) * 2 * PI.toFloat() }

    /** The shape of the city, about 1 on average */
    private fun outline(angle: Float) = 1 + 0.15f * sin(angle + phases[0]) + 0.15f * sin(2 * angle + phases[1]) + 0.09f * sin(3 * angle + phases[2])
    /** Up to where there are houses side by side, as a multiple of [outline] */
    private val extent = EXTENTS[city.size - 1]
    /** Walls make way for wonders, keeping those outside out and those inside in */
    private fun wallRadius(angle: Float): Float {
        var radius = ((if (large) 0.555f else 0.43f) * (1 + 0.75f * (outline(angle) - 1))).coerceIn(0.33f, 0.61f)
        val x = cos(angle)
        val y = sin(angle)
        for (wonder in wonders) {
            val along = wonder.x * x + wonder.y * y
            val aside = wonder.x * y - wonder.y * x
            if (along < 0 || abs(aside) >= WALL_MARGIN) continue
            val half = sqrt(WALL_MARGIN * WALL_MARGIN - aside * aside)
            radius = if (along > 0.5f) min(radius, along - half) else max(radius, along + half)
        }
        return radius
    }
    /** Of the paved or trodden ground, not counting its ragged edge */
    fun groundRadius(angle: Float) = min(max((extent + if (isModern) -0.01f else 0.02f) * outline(angle), if (city.walls) wallRadius(angle) + 0.02f else 0f), site.reach(angle) - 0.03f)

    /** Whatever takes the place of houses: wonders, special buildings, and houses that are there already */
    private val occupied = ArrayList<Circle>()
    val wonders = placeWonders()

    init {
        result += wonders
        add(kit.landmark, 0f, 0f, 0f, kit.landmarkScale)
        occupied += Circle(0f, 0f, 0.125f)
        for (wonder in wonders) occupied += Circle(wonder.x, wonder.y, WONDER_RADIUS)
        // Where units stand, see UnitOnMap3D.Spot
        occupied += Circle(-0.16f, -0.66f, 0.115f)
        occupied += Circle(0.36f, -0.60f, 0.105f)
        addWalls()
        addSpecial()
        if (isModern) addBlocks()
        addHouses()
        addSurroundings()
    }

    private fun add(type: PropType, x: Float, y: Float, angle: Float = 0f, scale: Float = 1f) {
        result += Building(type, x, y, angle, scale, sqrt(x * x + y * y) > LEVEL_RADIUS)
    }

    private fun isTaken(x: Float, y: Float, radius: Float) = occupied.any { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) < (it.radius + radius) * (it.radius + radius) }
    private fun pick(from: List<PropType>, n: Int) = from[(random(n) * from.size).toInt().coerceAtMost(from.size - 1)]

    private fun distanceToStreet(x: Float, y: Float): Float {
        var nearest = Float.MAX_VALUE
        for (line in streets) for (i in 0 until line.size / 2 - 1) {
            val ax = line[i * 2]; val ay = line[i * 2 + 1]
            val bx = line[i * 2 + 2] - ax; val by = line[i * 2 + 3] - ay
            val t = (((x - ax) * bx + (y - ay) * by) / max(bx * bx + by * by, 1e-6f)).coerceIn(0f, 1f)
            val dx = ax + bx * t - x; val dy = ay + by * t - y
            nearest = min(nearest, dx * dx + dy * dy)
        }
        return sqrt(nearest)
    }

    private fun isAtWall(x: Float, y: Float, radius: Float) = city.walls && abs(sqrt(x * x + y * y) - wallRadius(atan2(y, x))) < radius + 0.028f

    /**
     * Outside of the city if possible, and always the same distance from its center, so nothing has to move when it grows.
     * Every wonder likes some places better than others, and the best matches come first. So a new one hardly ever makes others move.
     */
    private fun placeWonders(): List<Building> {
        class Match(val wonder: WorldWonder, val angle: Float, val distance: Float, val liking: Float)
        val matches = city.wonders.flatMap { wonder ->
            val n = 9000 + wonder.ordinal * 20
            // Those in front are easier to see
            OUTSIDE.mapIndexed { i, angle -> Match(wonder, angle, WONDER_DISTANCE, 2 + random(n + 1 + i) + if (sin(angle) > 0.5f) 0f else 0.5f) }
                .filter { site.isBuildable(it.distance * cos(it.angle), it.distance * sin(it.angle)) } +
                INSIDE.mapIndexed { i, angle -> Match(wonder, angle, 0.30f, random(n + 11 + i)) }
        }
        val placed = LinkedHashMap<WorldWonder, Match>()
        val occupied = HashSet<Float>()
        for (match in matches.sortedByDescending { it.liking }) if (match.wonder !in placed && match.angle + match.distance * 100 !in occupied) {
            placed[match.wonder] = match
            occupied += match.angle + match.distance * 100
        }
        return placed.values.map {
            val turn = radians((random(9000 + it.wonder.ordinal * 20) - 0.5f) * 24f)
            Building(PropType.of(it.wonder), it.distance * cos(it.angle), it.distance * sin(it.angle), turn, if (it.distance < WONDER_DISTANCE) 1f else WONDER_SCALE, false)
        }
    }

    //region Walls

    /** Parts follow the outline from gate to gate, slightly stretched to fit */
    private fun addWalls() {
        if (!city.walls) return
        val (part, corner, gate) = when {
            city.style == CityStyle.Ancient -> Triple(PalisadePart, null, PalisadeGate)
            isModern -> Triple(BastionPart, BastionPoint, BastionGate)
            else -> Triple(WallPart, WallTower, WallGate)
        }
        val gates = streets.map { line ->
            val i = (1 until line.size / 2).first { line[it * 2].let { x -> x * x } + line[it * 2 + 1].let { y -> y * y } > wallRadius(atan2(line[it * 2 + 1], line[it * 2])).let { r -> r * r } || it == line.size / 2 - 1 }
            atan2(line[i * 2 + 1] + line[i * 2 - 1], line[i * 2] + line[i * 2 - 2])
        }.sorted()
        for ((i, from) in gates.withIndex()) {
            val radius = wallRadius(from)
            add(gate, radius * cos(from), radius * sin(from), from + PI.toFloat() / 2)
            val to = if (i + 1 < gates.size) gates[i + 1] else gates[0] + 2 * PI.toFloat()
            // Finely sampled, for lengths along the wall
            val steps = 80
            val xs = FloatArray(steps + 1) { step -> (from + (to - from) * step / steps).let { wallRadius(it) * cos(it) } }
            val ys = FloatArray(steps + 1) { step -> (from + (to - from) * step / steps).let { wallRadius(it) * sin(it) } }
            val along = FloatArray(steps + 1)
            for (step in 1..steps) along[step] = along[step - 1] + sqrt((xs[step] - xs[step - 1]) * (xs[step] - xs[step - 1]) + (ys[step] - ys[step - 1]) * (ys[step] - ys[step - 1]))
            val length = along[steps] - 2 * GATE_WIDTH
            val count = (length / PART_LENGTH).roundToInt()
            if (count < 1) continue
            fun at(distance: Float): Pair<Float, Float> {
                val step = (1 until steps).firstOrNull { along[it] >= distance } ?: steps
                val t = (distance - along[step - 1]) / (along[step] - along[step - 1])
                return xs[step - 1] + (xs[step] - xs[step - 1]) * t to ys[step - 1] + (ys[step] - ys[step - 1]) * t
            }
            val rhythm = if (isModern) 5 else 3
            for (k in 0 until count) {
                val (x0, y0) = at(GATE_WIDTH + length * k / count)
                val (x1, y1) = at(GATE_WIDTH + length * (k + 1) / count)
                val chord = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
                add(part, (x0 + x1) / 2, (y0 + y1) / 2, atan2(y1 - y0, x1 - x0), chord / PART_LENGTH)
                if (corner != null && k > 0 && k % rhythm == rhythm / 2 && k < count) add(corner, x0, y0, atan2(y1 - y0, x1 - x0))
            }
        }
    }

    //endregion
    //region Buildings

    private fun addSpecial() {
        for ((i, type) in kit.special.take(if (isModern) city.size - 1 else if (large) city.size - 2 else 0).withIndex()) {
            val x = specialX(i)
            val y = specialY(i)
            if (isTaken(x, y, 0.09f)) continue
            add(type, x, y, if (isModern) 0f else (random(8200 + i) - 0.5f) * 0.5f, if (type in landmarks) 0.78f else 1f)
            occupied += Circle(x, y, if (isModern) 0.112f else 0.098f)
        }
    }

    /** A grid in the middle, on which some buildings are larger and some lots are parks */
    private fun addBlocks() {
        val turn = (random(8300) - 0.5f) * 0.9f
        val c = cos(turn)
        val s = sin(turn)
        val tall = floatArrayOf(0f, 0.17f, 0.28f, 0.38f)[city.size - 1]
        for (column in -8..7) for (row in -8..7) {
            val n = 4000 + ((column + 8) * 16 + row + 8) * 12
            // Every third street is a wider one
            val u = (column + 0.5f) * BLOCK + floor(column / 3f) * 0.022f
            val v = (row + 0.5f) * BLOCK + floor(row / 3f) * 0.022f
            val x = u * c - v * s
            val y = u * s + v * c
            val distance = sqrt(x * x + y * y)
            val t = distance / outline(atan2(y, x))
            if (t > extent - 0.065f || distance > 0.80f) continue
            if (isTaken(x, y, 0.046f) || distanceToStreet(x, y) < 0.063f || isAtWall(x, y, 0.045f)) continue
            occupied += Circle(x, y, 0.055f)
            if (t > 0.2f && random(n + 1) < 0.11f && wonders.none { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) < 0.25f * 0.25f }) {
                add(Park, x, y, turn)
                for (i in 0 until 4) add(if (i % 2 == 0) Broadleaf0 else Broadleaf2, x + (i / 2 - 0.5f) * 0.064f, y + (i % 2 - 0.5f) * 0.064f, random(n + 4 + i) * 6.28f, 0.27f + 0.10f * random(n + 8 + i % 2))
                continue
            }
            // Heights vary, and so does how much of a lot is in use
            val scale = 0.80f + 0.28f * random(n + 3)
            add(pick(if (t < tall && random(n + 2) < 0.8f) kit.tall else kit.houses, n), x, y, turn + (random(n + 10) * 4).toInt() * PI.toFloat() / 2, scale)
        }
    }

    /** A lot for a house, as if the city had its largest size */
    private fun addHouse(x: Float, y: Float, angle: Float, scale: Float, n: Int, isFrontage: Boolean): Boolean {
        val radius = HOUSE_RADIUS * scale
        val distance = sqrt(x * x + y * y)
        if (distance > 0.80f || isTaken(x, y, radius) || isAtWall(x, y, radius)) return false
        if (distanceToStreet(x, y) < STREET_WIDTH + radius) return false
        occupied += Circle(x, y, radius)
        val t = distance / outline(atan2(y, x))
        // Its edge is ragged, and a few are farther out
        val isInside = t < extent - 0.05f * random(n)
        if (!isInside && !(t < extent + 0.19f && random(n + 1) < (if (isFrontage) 0.32f else 0.14f) * (0.4f + 0.2f * city.size))) return true
        if (isInside && t > 0.52f && random(n + 1) < (t - 0.52f) * 2.2f) return true // Gardens
        add(pick(if (isInside && !isModern) kit.houses else kit.outskirts, n + 2), x, y, angle + (random(n + 3) - 0.5f) * 0.16f, scale)
        return true
    }

    /** From cottages to a few large houses, which rather are in the middle */
    private fun houseScale(n: Int, distance: Float) = random(n).let { if (it > 0.90f) 1.30f - 0.2f * distance else 0.70f + 0.42f * it } * (1.08f - 0.16f * distance)

    private fun addHouses() {
        // Along the main streets first, facing them
        for ((street, line) in streets.withIndex()) for (side in -1..1 step 2) {
            var n = 5000 + streetEdges[street] * 200 + (side + 1) * 50
            var way = 0.17f
            while (way < 0.80f) {
                val scale = houseScale(n, way)
                way += HOUSE_WIDTH * scale / 2
                val at = pointAlong(line, way)
                val away = STREET_WIDTH + HOUSE_RADIUS * scale + 0.004f
                val outX = -at[3] * side
                val outY = at[2] * side
                addHouse(at[0] + outX * away, at[1] + outY * away, atan2(-outY, -outX) + PI.toFloat() / 2, scale, n + 1, true)
                way += HOUSE_WIDTH * scale / 2 + 0.03f * random(n + 5).let { it * it * it }
                n += 6
            }
        }
        // Then along lanes, which follow the outline with some bends
        for (lane in 0 until 8) {
            var n = 6200 + lane * 220
            val base = 0.190f + 0.083f * lane
            var angle = random(n) * 6.28f
            val end = angle + 2 * PI.toFloat()
            while (angle < end && n < 6200 + lane * 220 + 214) {
                val scale = houseScale(n, base)
                val radius = base * (0.35f + 0.65f * outline(angle))
                val step = (HOUSE_WIDTH * scale + 0.006f) / radius
                angle += step / 2
                val x = radius * cos(angle)
                val y = radius * sin(angle)
                val bend = 0.034f * min(1f, base * 2)
                val px = x + bend * sin(5.2f * y + bends[0]) + bend * 0.5f * sin(9f * x + bends[1])
                val py = y + bend * sin(5.2f * x + bends[2]) + bend * 0.5f * sin(9f * y + bends[3])
                // Both rows along a lane face it
                val facing = angle + if (lane % 2 == 0) PI.toFloat() / 2 else -PI.toFloat() / 2
                if (random(n + 5) > 0.06f) addHouse(px, py, facing, scale, n + 1, false)
                angle += step / 2
                n += 6
            }
        }
    }

    /** Trees and gardens around the houses, and some in between */
    private fun addSurroundings() {
        val used = ArrayList(occupied.filter { spot -> spot.radius > 0.1f || result.any { it.x == spot.x && it.y == spot.y } })
        fun isFree(x: Float, y: Float, radius: Float) = used.none { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) < (it.radius + radius) * (it.radius + radius) } &&
            distanceToStreet(x, y) > STREET_WIDTH + radius && !isAtWall(x, y, radius)
        var gardensLeft = 2 + 2 * city.size
        for (i in 0 until 26) {
            if (gardensLeft == 0) break
            val n = 8400 + i * 8
            val angle = random(n) * 6.28f
            val distance = (extent + 0.06f + 0.19f * random(n + 1)) * outline(angle)
            val x = distance * cos(angle)
            val y = distance * sin(angle)
            if (distance > min(0.74f, site.reach(angle) - 0.09f) || !isFree(x, y, 0.082f)) continue
            gardens += Garden(x, y, angle + (random(n + 2) - 0.5f) * 0.5f, 0.14f + 0.06f * random(n + 3), 0.11f + 0.05f * random(n + 4), random(n + 5))
            used += Circle(x, y, 0.088f)
            gardensLeft--
        }
        var treesLeft = 6 + 5 * city.size
        for (i in 0 until 130) {
            if (treesLeft == 0) break
            val n = 8700 + i * 7
            val angle = random(n) * 6.28f
            // Every third one between houses
            val distance = (if (i % 3 == 0) extent * (0.45f + 0.55f * random(n + 1)) else extent + 0.02f + 0.20f * random(n + 1)) * outline(angle)
            val x = distance * cos(angle)
            val y = distance * sin(angle)
            if (distance > 0.82f || !isFree(x, y, 0.024f)) continue
            if (wonders.any { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) < 0.19f * 0.19f }) continue
            add(if (random(n + 2) < 0.5f) Broadleaf0 else Broadleaf2, x, y, random(n + 3) * 6.28f, 0.32f + 0.22f * random(n + 4))
            used += Circle(x, y, 0.022f)
            treesLeft--
        }
    }

    //endregion

    companion object {
        /** Terrain is level up to here, see [TerrainField] */
        private const val LEVEL_RADIUS = 0.62f
        private const val BLOCK = 0.115f
        /** Of half a street, without the ground in front of the houses */
        const val STREET_WIDTH = 0.026f
        private const val HOUSE_RADIUS = 0.044f
        private const val HOUSE_WIDTH = 0.082f
        /** As in make_cities.py */
        private const val PART_LENGTH = 0.088f
        private const val WALL_MARGIN = 0.20f
        private const val GATE_WIDTH = 0.066f
        private const val SOUTH = 2
        /** By size */
        private val EXTENTS = floatArrayOf(0.29f, 0.40f, 0.52f, 0.64f)
        /** Between all possible streets */
        private val SPECIAL_ANGLES = floatArrayOf(60f, 120f, 180f).map(::radians)
        fun specialX(i: Int) = 0.35f * cos(SPECIAL_ANGLES[i])
        fun specialY(i: Int) = 0.35f * sin(SPECIAL_ANGLES[i])

        /** The way from the middle of an edge, which it leaves at a right angle, to the center. x and y alternate. */
        fun curve(edge: Int, sway: Float): FloatArray {
            val x = HexGeometry.centerX(HexGeometry.neighborX[edge], HexGeometry.neighborY[edge]) / 2
            val y = HexGeometry.centerY(HexGeometry.neighborX[edge], HexGeometry.neighborY[edge]) / 2
            return curve(x, y, 0f, 0f, x * 0.45f - y * sway, y * 0.45f + x * sway)
        }

        fun curve(x0: Float, y0: Float, x1: Float, y1: Float, controlX: Float, controlY: Float): FloatArray {
            val steps = 14
            val points = FloatArray((steps + 1) * 2)
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val u = 1 - t
                val a = u * u * u; val b = 3 * u * u * t; val c = 3 * u * t * t; val d = t * t * t
                points[i * 2] = a * x0 + b * x0 * 0.68f + c * controlX + d * x1
                points[i * 2 + 1] = a * y0 + b * y0 * 0.68f + c * controlY + d * y1
            }
            return points
        }

        /** Position and direction after a distance */
        private fun pointAlong(line: FloatArray, way: Float): FloatArray {
            var left = way
            for (i in 0 until line.size / 2 - 1) {
                val dx = line[i * 2 + 2] - line[i * 2]
                val dy = line[i * 2 + 3] - line[i * 2 + 1]
                val length = sqrt(dx * dx + dy * dy)
                if (left <= length || i == line.size / 2 - 2) return floatArrayOf(line[i * 2] + dx / length * left, line[i * 2 + 1] + dy / length * left, dx / length, dy / length)
                left -= length
            }
            throw IllegalArgumentException()
        }

        private fun radians(degrees: Float) = degrees * PI.toFloat() / 180
        /** Room for a wonder, see make_wonders.py */
        const val WONDER_RADIUS = 0.15f
        private const val WONDER_SCALE = 1.2f
        private const val WONDER_DISTANCE = 0.71f
        /** Between the streets */
        private val OUTSIDE = floatArrayOf(-62f, -35f, -8f, 62f, 89f, 116f, 182f, 209f, 236f).map(::radians)
        private val INSIDE = floatArrayOf(-55f, 235f, 65f, 180f, 122f).map(::radians)

        private val villages = listOf(Hut, LongHut, MudHouse, MudHouse, RaisedStore)
        private val kits = mapOf(
            CityStyle.Ancient to Kit(GreatHall, 1f, listOf(GreatHall), emptyList(), villages, listOf(Hut, Hut, LongHut, RaisedStore)),
            CityStyle.Classical to Kit(Temple, 1f, listOf(Amphitheatre, Temple), emptyList(), listOf(House0, House1, House2), listOf(House0, House1, House2)),
            CityStyle.Medieval to Kit(Keep, 1f, listOf(Church, Church), emptyList(), listOf(Timbered0, Timbered1, Timbered2), listOf(Timbered0, Timbered2)),
            CityStyle.Renaissance to Kit(Duomo, 1f, listOf(Loggia, Church), emptyList(), listOf(Townhouse0, Townhouse1, Townhouse2, Townhouse3), listOf(Townhouse1, Townhouse2, House1)),
            CityStyle.Industrial to Kit(TownHall, 1f, listOf(Factory, Factory), listOf(Tenement), listOf(Terrace0, Terrace1, Terrace1, Tenement), listOf(Terrace0, Terrace1, Bungalow0)),
            CityStyle.Modern to Kit(Capitol, 1f, listOf(Stadium, Factory), listOf(Deco, Slab, Office), listOf(Apartments, Apartments, Office, Tenement), listOf(Bungalow0, Bungalow1)),
            CityStyle.Future to Kit(Needle, 1f, listOf(Biodome, Stadium), listOf(Twist, Shell, Slab), listOf(Gardens, Apartments, Villa, Shell), listOf(Villa, Villa, Bungalow1)),
        )

        private fun similar(classical: Kit, medieval: Kit, renaissance: Kit) = mapOf(CityStyle.Classical to classical, CityStyle.Medieval to medieval, CityStyle.Renaissance to renaissance)
        private fun regional(landmark: PropType, special: List<PropType>, houses: List<PropType>) = Kit(landmark, 1f, special, emptyList(), houses, houses)
        private val asianHouses = listOf(AsiaHouse0, AsiaHouse1, AsiaHouse2)
        private val easternHouses = listOf(EastHouse0, EastHouse1, EastHouse2)
        private val americanHouses = listOf(MayaHouse0, MayaHouse1)
        private val regionalKits = mapOf(
            Culture.Asian to similar(
                regional(AsiaTemple, listOf(AsiaTemple, AsiaTemple), listOf(AsiaHouse2, AsiaHouse0)),
                regional(Pagoda, listOf(AsiaTemple, AsiaTemple), asianHouses),
                regional(AsiaPalace, listOf(Pagoda, AsiaTemple), asianHouses + AsiaHouse1)),
            Culture.Eastern to similar(
                regional(Ziggurat, listOf(Bazaar, Bazaar), listOf(EastHouse2, EastHouse0)),
                regional(Mosque, listOf(Bazaar, Ziggurat), easternHouses),
                regional(Mosque, listOf(Bazaar, Mosque), easternHouses + EastHouse1)),
            Culture.American to similar(
                regional(StepPyramid, listOf(BallCourt, StepPyramid), americanHouses),
                regional(StepPyramid, listOf(BallCourt, StepPyramid), americanHouses + americanHouses + MayaPalace),
                regional(StepPyramid, listOf(BallCourt, StepPyramid), americanHouses + MayaPalace)),
            Culture.Village to regional(GreatHall, listOf(GreatHall), listOf(LongHut, LongHut, MayaHouse0, MayaHouse1, RaisedStore)).let { similar(it, it, it) },
        )
        /** Made for the middle, so they are too large elsewhere */
        private val landmarks = setOf(Pagoda, Ziggurat, Mosque, StepPyramid)
    }
}
