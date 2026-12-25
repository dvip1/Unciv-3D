package com.unciv.ui.screens.worldscreen.worldmap

import com.badlogic.gdx.math.Rectangle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Keeps what floats above the 3D map from covering each other */
object MapLabels {
    /** @property x Center on the stage, changed by [spread]. The same for [y]. */
    open class Flag(var x: Float, var y: Float, val radius: Float) {
        internal val originalX = x
        internal val originalY = y
    }

    private const val ROUNDS = 4
    /** How far a flag may get from its unit, in multiples of its radius */
    const val MAX_SHIFT = 1.7f
    private const val GAP = 1f

    /** Moves [flags] apart from each other and out from under the [labels], but never far. The same positions always give the same result. */
    fun spread(flags: List<Flag>, labels: List<Rectangle>) {
        if (flags.size > 1 || labels.isNotEmpty()) for (round in 0 until ROUNDS) {
            separate(flags)
            for (flag in flags) for (label in labels) avoid(flag, label)
            for (flag in flags) limit(flag)
        }
    }

    private fun separate(flags: List<Flag>) {
        // Only those close by in one direction need a closer look
        val sorted = flags.sortedBy { it.x }
        for (i in sorted.indices) for (k in i + 1 until sorted.size) {
            val a = sorted[i]
            val b = sorted[k]
            val reach = a.radius + b.radius + GAP
            if (b.x - a.x >= reach) break
            val dx = b.x - a.x
            val dy = b.y - a.y
            val distance = sqrt(dx * dx + dy * dy)
            if (distance >= reach) continue
            val push = (reach - distance) / 2
            // Beside each other rather than above, if they are in the same place
            val alongX = if (distance < 0.5f) 1f else dx / distance
            val alongY = if (distance < 0.5f) 0f else dy / distance
            a.x -= alongX * push; a.y -= alongY * push
            b.x += alongX * push; b.y += alongY * push
        }
    }

    /** By the shortest way out, as long as that is possible */
    private fun avoid(flag: Flag, label: Rectangle) {
        val left = label.x - flag.radius
        val right = label.x + label.width + flag.radius
        val bottom = label.y - flag.radius
        val top = label.y + label.height + flag.radius
        if (flag.x <= left || flag.x >= right || flag.y <= bottom || flag.y >= top) return
        val shortest = minOf(min(flag.x - left, right - flag.x), min(flag.y - bottom, top - flag.y))
        when (shortest) {
            flag.y - bottom -> flag.y = bottom
            top - flag.y -> flag.y = top
            flag.x - left -> flag.x = left
            else -> flag.x = right
        }
    }

    private fun limit(flag: Flag) {
        val dx = flag.x - flag.originalX
        val dy = flag.y - flag.originalY
        val most = max(abs(dx), abs(dy))
        val limit = MAX_SHIFT * flag.radius
        if (most <= limit) return
        flag.x = flag.originalX + dx * limit / most
        flag.y = flag.originalY + dy * limit / most
    }
}
