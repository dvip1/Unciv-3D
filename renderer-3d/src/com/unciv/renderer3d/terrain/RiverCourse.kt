package com.unciv.renderer3d.terrain

import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.normalizeWrapped
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Turns river edges into smooth curves: they pass through the middle of each edge and round off the corners between.
 *
 * Also gives them a direction, which Unciv's map does not store: towards the nearest known water along the river.
 * Only knows explored tiles, so directions may change while a river is still being discovered.
 */
internal class RiverCourse(private val map: RenderMap) {
    /** Line pieces of 4 floats, relative to the hex center: start x, y, vector x, y pointing downstream */
    private val pieces = HashMap<HexCoord, FloatArray>()
    private val distances = HashMap<Long, Int>()

    init {
        val edges = map.explored.flatMap { hex -> (0..2).filter { hasRiver(hex.x, hex.y, it) }
            .map { cornerKey(hex.x, hex.y, 3 + it) to cornerKey(hex.x, hex.y, 4 + it) } }
        if (edges.isNotEmpty()) {
            findDistances(edges)
            val near = LinkedHashSet<HexCoord>()
            for (hex in map.explored) if ((0..2).any { hasRiver(hex.x, hex.y, it) }) forDisc(hex.x, hex.y, 2) { x, y -> near += normalizeWrapped(x, y, map.wrapColumns) }
            for (hex in near) collect(hex).let { if (it.isNotEmpty()) pieces[hex] = it }
        }
    }

    private inline fun forDisc(x: Int, y: Int, radius: Int, action: (Int, Int) -> Unit) {
        // Unciv's hex axes: (1, 1) is a neighbor, (1, -1) is not
        for (dx in -radius..radius) for (dy in -radius..radius) if (dx - dy in -radius..radius) action(x + dx, y + dy)
    }

    private fun hasRiver(x: Int, y: Int, edge: Int): Boolean {
        val tile = map.get(x, y) ?: return false
        return when (edge) {
            0 -> tile.hasBottomLeftRiver
            1 -> tile.hasBottomRiver
            else -> tile.hasBottomRightRiver
        }
    }

    /** Identifies a hex corner independent of the hex it is reached from; units are half edges and half rows */
    private fun cornerKey(x: Int, y: Int, corner: Int): Long {
        var column = ((HexGeometry.centerX(x, y) + HexGeometry.cornerX[corner % 6]) * 2).roundToInt()
        val row = ((HexGeometry.centerY(x, y) + HexGeometry.cornerY[corner % 6]) / (HexGeometry.SQRT3 / 2)).roundToInt()
        if (map.wrapColumns > 0) column = Math.floorMod(column, map.wrapColumns * 3)
        return column.toLong() shl 32 or (row.toLong() and 0xFFFFFFFFL)
    }

    private fun findDistances(edges: List<Pair<Long, Long>>) {
        val next = HashMap<Long, ArrayList<Long>>()
        for ((a, b) in edges) {
            next.getOrPut(a) { ArrayList() } += b
            next.getOrPut(b) { ArrayList() } += a
        }
        fun flood(start: Collection<Long>) {
            val queue = ArrayDeque(start)
            start.forEach { distances[it] = 0 }
            while (queue.isNotEmpty()) {
                val corner = queue.removeFirst()
                for (other in next.getValue(corner)) if (other !in distances) {
                    distances[other] = distances.getValue(corner) + 1
                    queue += other
                }
            }
        }
        val mouths = LinkedHashSet<Long>()
        for (hex in map.explored) if (map.get(hex.x, hex.y)!!.biome.isWater)
            for (corner in 0 until 6) cornerKey(hex.x, hex.y, corner).let { if (it in next) mouths += it }
        flood(mouths)
        // Rivers without a known mouth still need one consistent direction
        for (corner in next.keys.sorted()) if (corner !in distances) flood(listOf(corner))
    }

    private fun collect(hex: HexCoord): FloatArray {
        class Arm(val x: Float, val y: Float, val distance: Int)
        class Corner(val x: Float, val y: Float, val distance: Int) { val arms = LinkedHashMap<Long, Arm>() }
        val corners = LinkedHashMap<Long, Corner>()
        val originX = HexGeometry.centerX(hex)
        val originY = HexGeometry.centerY(hex)
        forDisc(hex.x, hex.y, 2) { x, y ->
            for (edge in 0..2) if (hasRiver(x, y, edge)) {
                val keys = longArrayOf(cornerKey(x, y, 3 + edge), cornerKey(x, y, 4 + edge))
                val xs = FloatArray(2) { HexGeometry.centerX(x, y) + HexGeometry.cornerX[(3 + edge + it) % 6] - originX }
                val ys = FloatArray(2) { HexGeometry.centerY(x, y) + HexGeometry.cornerY[(3 + edge + it) % 6] - originY }
                for (i in 0..1) corners.getOrPut(keys[i]) { Corner(xs[i], ys[i], distances.getValue(keys[i])) }
                    .arms[keys[1 - i]] = Arm((xs[0] + xs[1]) / 2, (ys[0] + ys[1]) / 2, distances.getValue(keys[1 - i]))
            }
        }
        val out = ArrayList<Float>()
        fun line(ax: Float, ay: Float, bx: Float, by: Float) {
            // Pieces out of reach are of no interest
            if (min(ax * ax + ay * ay, bx * bx + by * by) < 4.4f) { out += ax; out += ay; out += bx - ax; out += by - ay }
        }
        for (corner in corners.values) {
            val downstream = corner.arms.values.filter { it.distance < corner.distance }
            val upstream = corner.arms.values.filter { it.distance >= corner.distance }
            fun curve(from: Arm, to: Arm) {
                var px = from.x
                var py = from.y
                for (step in 1..CURVE_STEPS) {
                    val t = step / CURVE_STEPS.toFloat()
                    val u = 1 - t
                    val x = u * u * from.x + 2 * u * t * corner.x + t * t * to.x
                    val y = u * u * from.y + 2 * u * t * corner.y + t * t * to.y
                    line(px, py, x, y)
                    px = x
                    py = y
                }
            }
            when {
                downstream.isEmpty() -> upstream.forEach { line(it.x, it.y, corner.x, corner.y) }
                upstream.isEmpty() -> downstream.forEach { line(corner.x, corner.y, it.x, it.y) }
                else -> for (from in upstream) for (to in downstream) curve(from, to)
            }
        }
        return out.toFloatArray()
    }

    /** Distance to the nearest centerline, at most [limit]. Exact up to at least 0.8. */
    fun distance(x: Float, y: Float, limit: Float): Float {
        if (pieces.isEmpty()) return limit
        var best = limit * limit
        forPieces(x, y) { squared, _, _ -> best = min(best, squared) }
        return sqrt(best)
    }

    /** Writes the direction of flow to [out], length up to 1 */
    fun flow(x: Float, y: Float, out: FloatArray) {
        out[0] = 0f
        out[1] = 0f
        var total = 0f
        forPieces(x, y) { squared, vx, vy ->
            val near = 1 / (squared + 0.01f)
            val weight = near * near
            val length = sqrt(vx * vx + vy * vy)
            total += weight
            out[0] += weight * vx / length
            out[1] += weight * vy / length
        }
        if (total == 0f) return
        val length = max(sqrt(out[0] * out[0] + out[1] * out[1]), total * 0.35f)
        out[0] /= length
        out[1] /= length
    }

    private inline fun forPieces(x: Float, y: Float, action: (Float, Float, Float) -> Unit) {
        val hex = HexGeometry.nearest(x, y)
        val list = pieces[normalizeWrapped(hex.x, hex.y, map.wrapColumns)] ?: return
        val px = x - HexGeometry.centerX(hex)
        val py = y - HexGeometry.centerY(hex)
        for (i in list.indices step 4) {
            val vx = list[i + 2]
            val vy = list[i + 3]
            val t = (((px - list[i]) * vx + (py - list[i + 1]) * vy) / (vx * vx + vy * vy)).coerceIn(0f, 1f)
            val dx = px - list[i] - t * vx
            val dy = py - list[i + 1] - t * vy
            action(dx * dx + dy * dy, vx, vy)
        }
    }

    private companion object {
        const val CURVE_STEPS = 5
    }
}
