package com.unciv.renderer3d.terrain

import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.Culture
import com.unciv.renderer3d.map.WorldWonder
import com.unciv.renderer3d.terrain.PropType.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What stands where in a city. Old ones have rings of houses, those from the industrial era on have blocks.
 *
 * Every lot makes its own random decisions, so growing adds buildings, but does not change those already there.
 *
 * @param random 0..1 value for a number below 10000, always the same for the same city
 * @param isBuildable Whether there is enough level ground for a wonder around a point outside
 */
class CityPlan(private val city: CityLook, private val isBuildable: (x: Float, y: Float) -> Boolean = { _, _ -> true }, private val random: (Int) -> Float) {
    /** @property outside Beyond the ground that is level for sure, so there may be no room */
    class Building(val type: PropType, val x: Float, val y: Float, val angle: Float, val scale: Float, val outside: Boolean)

    /** @property tall Used in the middle, then come [houses], then [outskirts] */
    private class Kit(val landmark: PropType, val landmarkScale: Float, val special: List<PropType>, val tall: List<PropType>, val houses: List<PropType>, val outskirts: List<PropType>)

    val buildings: List<Building> get() = result
    private val result = ArrayList<Building>()
    private val kit = regionalKits[city.culture]?.get(city.style) ?: kits.getValue(city.style)
    private val large = city.size >= 3

    /** Where wonders are, which take the place of houses */
    private val wonders = placeWonders()

    init {
        result += wonders
        if (city.style < CityStyle.Industrial) buildRings() else buildBlocks()
    }

    private fun add(type: PropType, x: Float, y: Float, angle: Float = 0f, scale: Float = 1f) {
        result += Building(type, x, y, angle, scale, sqrt(x * x + y * y) > LEVEL_RADIUS)
    }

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
                .filter { isBuildable(it.distance * cos(it.angle), it.distance * sin(it.angle)) } +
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

    private fun isTaken(x: Float, y: Float, size: Float) = wonders.any { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) < (WONDER_RADIUS + size) * (WONDER_RADIUS + size) }

    private fun pick(from: List<PropType>, n: Int) = from[(random(n) * from.size).toInt().coerceAtMost(from.size - 1)]

    private fun addWalls() {
        if (!city.walls) return
        add(when {
            city.style == CityStyle.Ancient -> if (large) Palisade1 else Palisade0
            city.style < CityStyle.Industrial -> if (large) Walls1 else Walls0
            else -> if (large) Bastions1 else Bastions0
        }, 0f, 0f)
    }

    //region Rings

    private fun buildRings() {
        val dirt = city.style == CityStyle.Ancient
        add(if (dirt) if (large) GroundDirt1 else GroundDirt0 else if (large) GroundCobble1 else GroundCobble0, 0f, 0f)
        addWalls()
        add(kit.landmark, 0f, 0f, 0f, kit.landmarkScale)
        val special = kit.special.take(if (large) city.size - 2 else 0).mapIndexed { i, type ->
            val angle = radians(if (i == 0) 95f else 212f)
            Building(type, 0.37f * cos(angle), 0.37f * sin(angle), radians(if (i == 0) 5f else -20f), if (type in landmarks) 0.78f else 1f, false)
        }.filter { !isTaken(it.x, it.y, 0.10f) }
        result += special
        for ((ring, radius) in RINGS.withIndex()) {
            val count = LOTS[ring]
            for (lot in 0 until count) {
                val n = ring * 400 + lot * 8
                if (random(n) >= DENSITY[city.size - 1][ring]) continue
                val angle = (lot + (random(n + 1) - 0.5f) * 0.26f) / count * 2 * PI.toFloat()
                if (GATES.any { abs(turnBetween(angle, it)) < 0.062f / radius }) continue
                val distance = radius + (random(n + 2) - 0.5f) * 0.018f
                // Neither on top of walls nor where they will be
                if (abs(distance - (if (large) 0.575f else 0.455f)) < (if (city.walls) 0.075f else 0f)) continue
                val x = distance * cos(angle)
                val y = distance * sin(angle)
                if (isTaken(x, y, 0.04f)) continue
                if (special.any { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) < 0.15f * 0.15f }) continue
                val turn = (if (random(n + 3) < 0.5f) PI.toFloat() / 2 else -PI.toFloat() / 2) + (if (random(n + 4) < 0.22f) PI.toFloat() / 2 else 0f) + (random(n + 5) - 0.5f) * 0.26f
                add(pick(if (ring < 2) kit.houses else kit.outskirts, n + 6), x, y, angle + turn, 0.92f + 0.14f * random(n + 7))
            }
        }
    }

    private fun turnBetween(a: Float, b: Float): Float {
        val turns = (a - b) / (2 * PI.toFloat())
        return (turns - floor(turns + 0.5f)) * 2 * PI.toFloat()
    }

    //endregion
    //region Blocks

    private fun buildBlocks() {
        add(if (large) GroundGrid1 else GroundGrid0, 0f, 0f)
        addWalls()
        add(kit.landmark, 0f, 0f, 0f, kit.landmarkScale)
        val special = kit.special.take(city.size - 1).mapIndexed { i, type -> Building(type, SPECIAL_X[i] * BLOCK, SPECIAL_Y[i] * BLOCK, 0f, 1f, false) }.filter { !isTaken(it.x, it.y, 0.09f) }
        result += special
        val tallReach = floatArrayOf(0f, 0f, 0.26f, 0.37f)[city.size - 1]
        val houseReach = floatArrayOf(0.20f, 0.33f, 0.46f, 0.58f)[city.size - 1]
        val reach = floatArrayOf(0.34f, 0.45f, 0.66f, 0.82f)[city.size - 1]
        for (column in -7..6) for (row in -7..6) {
            val x = (column + 0.5f) * BLOCK
            val y = (row + 0.5f) * BLOCK
            val distance = sqrt(x * x + y * y)
            if (distance > reach || abs(x) < BLOCK && abs(y) < BLOCK) continue
            if (isTaken(x, y, 0.07f)) continue
            if (special.any { abs(it.x - x) < BLOCK && abs(it.y - y) < BLOCK }) continue
            if (city.walls && abs(distance - if (large) 0.575f else 0.455f) < 0.085f) continue
            val n = 4000 + ((column + 7) * 14 + row + 7) * 12
            // Gaps become more common towards the edge
            if (distance > houseReach && random(n) < 0.15f + 0.45f * (distance - houseReach) / (reach - houseReach)) continue
            if (distance > 0.2f && distance <= houseReach && random(n + 1) < 0.10f) {
                addPark(x, y, n + 4)
                continue
            }
            val type = pick(if (distance < tallReach) kit.tall else if (distance < houseReach) kit.houses else kit.outskirts, n + 2)
            add(type, x, y, (random(n + 3) * 4).toInt() * PI.toFloat() / 2)
        }
    }

    private fun addPark(x: Float, y: Float, n: Int) {
        add(Park, x, y)
        for (i in 0 until 4) add(if (i % 2 == 0) Broadleaf0 else Broadleaf2, x + (i / 2 - 0.5f) * 0.064f, y + (i % 2 - 0.5f) * 0.064f, random(n + i) * 6.28f, 0.27f + 0.10f * random(n + 4 + i % 2))
    }

    //endregion

    companion object {
        /** Terrain is level up to here, see [TerrainField] */
        private const val LEVEL_RADIUS = 0.62f
        private const val BLOCK = 0.12f
        private val SPECIAL_X = floatArrayOf(2f, -2f, -3f)
        private val SPECIAL_Y = floatArrayOf(2f, 3f, -2f)

        private fun radians(degrees: Float) = degrees * PI.toFloat() / 180
        /** As in make_cities.py. Units stand in front of the first one. */
        private val GATES = floatArrayOf(-90f, 35f, 155f).map(::radians)
        /** Room for a wonder, see make_wonders.py */
        const val WONDER_RADIUS = 0.15f
        private const val WONDER_SCALE = 1.2f
        private const val WONDER_DISTANCE = 0.71f
        /** Between the gates */
        private val OUTSIDE = floatArrayOf(-62f, -35f, -8f, 62f, 89f, 116f, 182f, 209f, 236f).map(::radians)
        private val INSIDE = floatArrayOf(-55f, 235f, 65f, 180f, 122f).map(::radians)
        private val RINGS = floatArrayOf(0.21f, 0.30f, 0.39f, 0.49f, 0.665f, 0.765f)
        private val LOTS = intArrayOf(14, 21, 28, 36, 42, 46)
        /** By size and ring */
        private val DENSITY = arrayOf(
            floatArrayOf(1f, 0.75f, 0f, 0f, 0f, 0f),
            floatArrayOf(1f, 1f, 0.85f, 0f, 0.12f, 0f),
            floatArrayOf(1f, 1f, 1f, 0.95f, 0.35f, 0.10f),
            floatArrayOf(1f, 1f, 1f, 1f, 0.75f, 0.45f),
        )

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
