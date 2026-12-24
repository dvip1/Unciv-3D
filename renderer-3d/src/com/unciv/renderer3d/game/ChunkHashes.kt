package com.unciv.renderer3d.game

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.normalizeWrapped
import com.unciv.renderer3d.terrain.ChunkKey
import kotlin.math.roundToInt

/** Detects which chunks need to be rebuilt: those whose hash of everything ChunkMesher.build reads has changed */
class ChunkHashes(private val map: MapSnapshot) {
    private val riverHashes = hashRivers()

    /** The same chunks as ChunkMesher.chunks() */
    val chunks: Map<ChunkKey, Long>

    /** For ChunkMesher.buildParchment */
    val parchment: Long

    init {
        val keys = LinkedHashSet<ChunkKey>()
        for (hex in map.explored) {
            keys += ChunkKey.of(hex)
            for (i in 0 until 6) {
                val x = hex.x + HexGeometry.neighborX[i]
                val y = hex.y + HexGeometry.neighborY[i]
                if (map.get(x, y) == null) keys += ChunkKey.of(normalizeWrapped(x, y, map.wrapColumns))
            }
        }
        chunks = keys.associateWith { hash(it) }
        var hash = 0L
        for (hex in map.explored) hash += scramble(hex.x * 65537L + hex.y)
        parchment = hash
    }

    private fun hash(key: ChunkKey): Long {
        var hash = 17L
        for (row in key.y * ChunkKey.SIZE - REACH until (key.y + 1) * ChunkKey.SIZE + REACH)
            for (column in key.x * ChunkKey.SIZE - REACH until (key.x + 1) * ChunkKey.SIZE + REACH) {
                val hex = HexGeometry.fromColumnRow(column, row)
                hash = scramble(hash + hash(map.get(hex.x, hex.y)))
                if (riverHashes.isNotEmpty())
                    hash += riverHashes[normalizeWrapped(hex.x, hex.y, map.wrapColumns)] ?: 0L
            }
        return hash
    }

    /** Independent of enum hash codes, which differ between runs */
    private fun hash(tile: RenderTile?): Long {
        if (tile == null) return 1
        var hash = 2L + tile.biome.ordinal
        hash = hash * 31 + tile.relief.ordinal
        hash = hash * 31 + tile.vegetation.ordinal
        hash = hash * 31 + tile.feature.ordinal
        hash = hash * 63 + (tile.improvement?.ordinal ?: -1)
        hash = hash * 63 + (tile.wonder?.ordinal ?: -1)
        hash = hash * 63 + (tile.resource?.ordinal ?: -1)
        hash = hash * 8191 + tile.roads
        hash = hash * 127 + (tile.city?.run { 1 + style.ordinal * 2 * (CityLook.LARGEST + 1) + size * 2 + (if (walls) 1 else 0) + culture.ordinal * 1009 } ?: 0)
        for (wonder in tile.city?.wonders ?: emptyList()) hash = hash * 67 + wonder.ordinal
        for (flag in booleanArrayOf(tile.hasBottomRightRiver, tile.hasBottomRiver, tile.hasBottomLeftRiver, tile.visible, tile.pillaged, tile.fallout))
            hash = hash * 2 + if (flag) 1 else 0
        return hash
    }

    /**
     * The direction a river flows in depends on all of its known course and where that meets water.
     * So everything connected gets the same hash, and changes together.
     * @return By tiles with a river on their lower edges, as only those store it
     */
    private fun hashRivers(): Map<HexCoord, Long> {
        val edges = ArrayList<Triple<HexCoord, Long, Long>>()
        for (hex in map.explored) {
            val tile = map.get(hex.x, hex.y)!!
            if (tile.hasBottomLeftRiver) edges += Triple(hex, corner(hex, 3), corner(hex, 4))
            if (tile.hasBottomRiver) edges += Triple(hex, corner(hex, 4), corner(hex, 5))
            if (tile.hasBottomRightRiver) edges += Triple(hex, corner(hex, 5), corner(hex, 0))
        }
        if (edges.isEmpty()) return emptyMap()

        val parents = HashMap<Long, Long>()
        fun root(corner: Long): Long {
            var at = corner
            while (true) {
                val parent = parents[at] ?: return at
                parents[parent]?.let { parents[at] = it }
                at = parent
            }
        }
        for ((_, from, to) in edges) {
            val a = root(from)
            val b = root(to)
            if (a != b) parents[a] = b
        }
        // Sums, as the order in which we get to see things must not matter
        val hashes = HashMap<Long, Long>()
        for ((_, from, to) in edges) hashes.merge(root(from), scramble(from * 31 + to), Long::plus)
        val corners = edges.flatMapTo(HashSet()) { listOf(it.second, it.third) }
        val mouths = HashSet<Long>()
        for (hex in map.explored) if (map.get(hex.x, hex.y)!!.biome.isWater)
            for (i in 0 until 6) corner(hex, i).let { if (it in corners) mouths += it }
        for (mouth in mouths) hashes.merge(root(mouth), scramble(mouth xor 0x5555L), Long::plus)

        val result = HashMap<HexCoord, Long>()
        for ((hex, from, _) in edges) result.merge(hex, scramble(hashes.getValue(root(from))), Long::plus)
        return result
    }

    /** Identifies a corner, counted as in [HexGeometry.cornerX], independent of the hex it is reached from */
    private fun corner(hex: HexCoord, index: Int): Long {
        var column = ((HexGeometry.centerX(hex) + HexGeometry.cornerX[index]) * 2).roundToInt()
        val row = ((HexGeometry.centerY(hex) + HexGeometry.cornerY[index]) / (HexGeometry.SQRT3 / 2)).roundToInt()
        if (map.wrapColumns > 0) column = Math.floorMod(column, map.wrapColumns * 3)
        return column.toLong() shl 32 or (row.toLong() and 0xFFFFFFFFL)
    }

    companion object {
        /** Tiles beyond this distance have no influence: blending reaches 2 tiles, river curves 3 */
        const val REACH = 3

        private fun scramble(value: Long): Long {
            // The offset prevents 0, which has no effect in sums, for anything that occurs in practice such as hex (0,0)
            var h = (value + 0x123456789ABCDEFL) * -0x61c8864680b583ebL
            h = (h xor (h ushr 30)) * -0x40a7b892e31b1a47L
            return h xor (h ushr 27)
        }
    }
}
