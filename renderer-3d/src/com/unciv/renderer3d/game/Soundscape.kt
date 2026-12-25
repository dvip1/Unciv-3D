package com.unciv.renderer3d.game

import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.Vegetation
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.min

/** What the part of the map in view sounds like. Loops are made by assets-src/make_sounds.py. */
object Soundscape {
    const val WIND = "ambienceWind"
    const val FOREST = "ambienceForest"
    const val JUNGLE = "ambienceJungle"
    const val SEA = "ambienceSea"
    const val RIVER = "ambienceRiver"
    const val TOWN = "ambienceTown"
    const val INDUSTRY = "ambienceIndustry"
    const val TRAFFIC = "ambienceTraffic"

    /** Sounds with several recordings, to choose from at random */
    val TAKES = mapOf("moveMarch" to 3, "moveHorses" to 3, "moveWheels" to 3, "moveSail" to 2, "moveOars" to 2, "impactBlast" to 3)

    /** @param last What was played before, which is not chosen again */
    fun chooseTake(name: String, last: String? = null): String {
        val takes = TAKES[name] ?: return name
        return (1..takes).map { "$name$it" }.filter { it != last }.random()
    }

    /** @param x,y What the camera looks at
     *  @param zoom 0 = close-up, 1 = strategic overview
     *  @return Loudness by name of the loop
     */
    fun of(map: RenderMap, x: Float, y: Float, zoom: Float): Map<String, Float> {
        val reach = 1.3f + 5f * zoom
        var total = 0f
        val sums = HashMap<String, Float>()
        fun add(name: String, amount: Float) { sums[name] = (sums[name] ?: 0f) + amount }

        val center = HexGeometry.nearest(x, y)
        val rings = ceil(reach * 2 / HexGeometry.COLUMN_WIDTH).toInt()
        for (dx in -rings..rings) for (dy in -rings..rings) {
            val hexX = center.x + dx
            val hexY = center.y + dy
            val offsetX = HexGeometry.centerX(hexX, hexY) - x
            val offsetY = HexGeometry.centerY(hexX, hexY) - y
            val weight = exp(-(offsetX * offsetX + offsetY * offsetY) / (reach * reach))
            if (weight < 0.02f) continue
            total += weight
            // Unexplored land is silent
            val tile = map.get(hexX, hexY) ?: continue
            when (tile.vegetation) {
                Vegetation.Forest -> add(FOREST, weight)
                Vegetation.Jungle -> add(JUNGLE, weight)
                Vegetation.None -> {}
            }
            if (tile.biome == Biome.Coast || tile.biome == Biome.Ocean) add(SEA, weight)
            else if (tile.biome == Biome.Lake) add(SEA, weight * 0.3f)
            // Grassland has some birds as well
            else if (tile.biome == Biome.Grass && tile.vegetation == Vegetation.None && tile.relief != Relief.Mountain) add(FOREST, weight * 0.2f)
            if (tile.hasBottomRiver || tile.hasBottomLeftRiver || tile.hasBottomRightRiver) add(RIVER, weight)
            if (tile.relief == Relief.Mountain || tile.biome == Biome.Snow || tile.biome == Biome.Tundra || tile.biome == Biome.Desert) add(WIND, weight)

            // People are only to be heard where they are seen
            val city = tile.city?.takeIf { tile.visible } ?: continue
            val bustle = weight * (0.55f + 0.15f * city.size)
            when (city.style) {
                CityStyle.Industrial -> { add(TOWN, bustle * 0.6f); add(INDUSTRY, bustle * 0.7f) }
                CityStyle.Modern, CityStyle.Future -> { add(TOWN, bustle * 0.4f); add(TRAFFIC, bustle) }
                else -> add(TOWN, bustle)
            }
        }

        val closeness = 1 - 0.75f * zoom
        val levels = HashMap<String, Float>()
        for ((name, sum) in sums) {
            val share = sum / total
            levels[name] = closeness * when (name) {
                FOREST -> 0.6f * saturate(share * 1.8f)
                JUNGLE -> 0.6f * saturate(share * 1.8f)
                SEA -> 0.85f * saturate(share * 1.6f)
                RIVER -> 0.6f * saturate(share * 2f)
                // One tile of many
                TOWN, INDUSTRY, TRAFFIC -> 0.8f * saturate(share * 3.5f)
                else -> 0f
            }
        }
        // There always is some, and up high nothing else
        levels[WIND] = 0.18f + 0.3f * zoom + 0.35f * saturate((sums[WIND] ?: 0f) / total * 1.5f)
        return levels
    }

    /** Rises quickly at first and never exceeds 1 */
    private fun saturate(share: Float) = 1 - (1 - min(1f, share)).let { it * it * it * it }
}
