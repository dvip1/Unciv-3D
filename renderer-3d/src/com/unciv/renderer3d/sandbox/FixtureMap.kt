package com.unciv.renderer3d.sandbox

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.map.normalizeWrapped
import kotlin.math.roundToInt

/**
 * Hand-made map containing every visual stress case.
 *
 * @param columns Minimum 20. Additional ones repeat the pattern mirrored, for performance measurement on real map sizes.
 * @param wrap Repeat horizontally like Unciv's world wrap
 */
class FixtureMap(columns: Int = 20, rows: Int = 20, wrap: Boolean = false) : RenderMap {
    override val wrapColumns = if (wrap) columns else 0
    private val tiles = LinkedHashMap<HexCoord, RenderTile>()
    override val explored: Collection<HexCoord> get() = tiles.keys

    init {
        require(columns % 2 == 0) { "Unciv's wrapping maps always have an even width" }
        val tiled = columns > 20 || rows > 20
        for (row in 0 until rows) for (column in 0 until columns) {
            val c = mirror(column)
            val r = mirror(row)
            val tile = parse(LAYOUT[19 - r].trim().split(' ')[c], if (tiled) Biome.Ocean else null) ?: continue
            tiles[hexAt(column, row, columns, rows)] = tile.copy(visible = tiled || c < 14)
        }
        fun at(column: Int, row: Int) = hexAt(column, row, columns, rows)
        carveRiver(at(10, 14), at(3, 13))
        carveRiver(at(11, 11), at(9, 3))
        carveRiver(at(12, 15), at(13, 8))
        update(at(9, 11)) { it.copy(unitIcon = "UnitIcons/Warrior") }
        update(at(6, 10)) { it.copy(unitIcon = "UnitIcons/Settler") }
        update(at(8, 8)) { it.copy(unitIcon = "UnitIcons/Archer") }
    }

    private fun mirror(i: Int): Int = (i % 40).let { if (it < 20) it else 39 - it }

    /** The map is centered on the origin */
    private fun hexAt(column: Int, row: Int, columns: Int, rows: Int) = HexGeometry.fromColumnRow(column - columns / 2, row - rows / 2)

    override fun get(hexX: Int, hexY: Int): RenderTile? = tiles[normalizeWrapped(hexX, hexY, wrapColumns)]

    private inline fun update(hex: HexCoord, change: (RenderTile) -> RenderTile) {
        tiles[hex] = change(tiles[hex]!!)
    }

    private fun parse(token: String, unexploredAs: Biome?): RenderTile? {
        val biome = when (token[0]) {
            'o' -> Biome.Ocean
            'c' -> Biome.Coast
            'l' -> Biome.Lake
            'g' -> Biome.Grass
            'p' -> Biome.Plains
            'd' -> Biome.Desert
            't' -> Biome.Tundra
            's' -> Biome.Snow
            else -> return unexploredAs?.let { RenderTile(it) }
        }
        return when (token[1]) {
            'h' -> RenderTile(biome, Relief.Hill)
            'M' -> RenderTile(biome, Relief.Mountain)
            'f' -> RenderTile(biome, vegetation = Vegetation.Forest)
            'F' -> RenderTile(biome, Relief.Hill, Vegetation.Forest)
            'j' -> RenderTile(biome, vegetation = Vegetation.Jungle)
            'J' -> RenderTile(biome, Relief.Hill, Vegetation.Jungle)
            '@' -> RenderTile(biome, city = CityLook(walls = true))
            else -> RenderTile(biome)
        }
    }

    private data class Corner(val x: Int, val y: Int)
    private class Edge(val tile: HexCoord, val firstCorner: Int, val from: Corner, val to: Corner)

    private fun corner(hex: HexCoord, index: Int) = Corner(
        ((HexGeometry.centerX(hex) + HexGeometry.cornerX[index % 6]) * 2).roundToInt(),
        ((HexGeometry.centerY(hex) + HexGeometry.cornerY[index % 6]) * 2 / HexGeometry.SQRT3).roundToInt()
    )

    /** Follows hex edges between land tiles from [source] towards [mouth], ending where the river first meets water */
    private fun carveRiver(source: HexCoord, mouth: HexCoord) {
        val clockOfEdge = mapOf(3 to 3, 4 to 2, 5 to 1) // first corner -> index into HexGeometry.neighborX/Y
        val edges = ArrayList<Edge>()
        val wet = HashSet<Corner>()
        for ((hex, tile) in tiles) {
            if (tile.biome.isWater) for (i in 0 until 6) wet += corner(hex, i)
            else for ((first, direction) in clockOfEdge) {
                val other = tiles[HexCoord.of(hex.x + HexGeometry.neighborX[direction], hex.y + HexGeometry.neighborY[direction])]
                if (other == null || other.biome.isWater) continue
                edges += Edge(hex, first, corner(hex, first), corner(hex, first + 1))
            }
        }
        val byCorner = (edges.map { it.from to it } + edges.map { it.to to it }).groupBy({ it.first }, { it.second })
        val start = corner(source, 4)
        val target = corner(mouth, 4)
        val cost = hashMapOf(start to 0.0)
        val via = HashMap<Corner, Edge>()
        val open = hashSetOf(start)
        while (open.isNotEmpty()) {
            val current = open.minByOrNull { cost[it]!! }!!
            open -= current
            for (edge in byCorner[current].orEmpty()) {
                val next = if (edge.from == current) edge.to else edge.from
                // Irregular costs make it wind
                val step = 1 + 1.6 * Math.floorMod((next.x * 73856093) xor (next.y * 19349663), 97) / 97.0
                if (cost[current]!! + step >= (cost[next] ?: Double.MAX_VALUE)) continue
                cost[next] = cost[current]!! + step
                via[next] = edge
                open += next
            }
        }
        var end = cost.keys.filter { it in wet }.minByOrNull {
            val dx = (it.x - target.x).toDouble()
            val dy = (it.y - target.y).toDouble()
            dx * dx + dy * dy
        } ?: return
        while (end != start) {
            val edge = via[end]!!
            update(edge.tile) {
                when (edge.firstCorner) {
                    3 -> it.copy(hasBottomLeftRiver = true)
                    4 -> it.copy(hasBottomRiver = true)
                    else -> it.copy(hasBottomRightRiver = true)
                }
            }
            end = if (edge.from == end) edge.to else edge.from
        }
    }

    private companion object {
        /** Top row first; `??` is unexplored, `@` a settlement */
        val LAYOUT = """
            o. o. o. c. t. t. th tf s. s. sh sM sM s. s. t. ?? ?? ?? ??
            o. o. c. t. tf tf t. th s. sh sM sM s. sh t. t. t. ?? ?? ??
            o. o. c. t. tf t. g. gf tf th tM th t. t. tf t. t. ?? ?? ??
            o. o. c. c. g. g. gf gf gF gh gM gh g. g. gf gf t. ?? ?? ??
            o. o. o. c. g. gh gf gf g. gh gM gM gh g. g. gf g. g. ?? ??
            o. o. o. c. g. g. gf g. g. g. gh gM gh g. p. g. g. g. ?? ??
            o. o. c. c. g. g. g. g. g. gf gh gM gM gh p. p. g. g. ?? ??
            o. o. c. g. g. gf g. g@ g. gf gF gh gM gh p. p. p. g. g. ??
            o. c. c. g. gf gf g. g. g. g. gf g. gh p. p. ph p. p. g. ??
            o. c. g. g. gf gF g. g. p. p. g. g. p. p. p. ph p. p. p. ??
            o. c. g. gh gh gf g. p. p. p. p. p. p. l. p. p. ph p. p. ??
            o. c. c. g. gh g. g. p. p. ph p. pf p. l. l. p. p. d. d. ??
            o. o. c. g. g. g. p. p. ph ph pf pf p. p. p. d. d. d. ?? ??
            o. o. c. c. g. gj gj p. p. p. pf p. p. d. d. d. dh d. ?? ??
            o. o. o. c. gj gj gj gj p. p. p. p. d. d. dh dM dh d. ?? ??
            o. o. o. c. c. gj gJ gj gj p. p. d. d. dh dM dh d. ?? ?? ??
            o. o. o. o. c. c. gj gJ gj c. c. d. d. d. dh d. d. ?? ?? ??
            o. o. o. o. o. c. c. c. c. c. c. c. d. d. d. d. ?? ?? ?? ??
            o. o. o. o. o. o. o. o. o. o. c. c. c. c. d. ?? ?? ?? ?? ??
            o. o. o. o. o. o. o. o. o. o. o. o. o. c. ?? ?? ?? ?? ?? ??
        """.trimIndent().lines()
    }
}
