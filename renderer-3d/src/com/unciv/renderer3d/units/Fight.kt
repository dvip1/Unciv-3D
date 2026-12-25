package com.unciv.renderer3d.units

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * One unit attacking something, over time. Positions are map plane coordinates relative to where the unit is afterwards.
 *
 * It first walks from where it was to where it attacks from. Without a projectile it then stands right before its enemy.
 *
 * @param fromX,fromY Where it was seen last
 * @param targetX,targetY The enemy. Both 0 if it takes the enemy's place.
 * @param pace How much faster than usual, for players in a hurry. All times are as they are seen.
 */
class Fight(val weapon: Weapon, fromX: Float, fromY: Float, val targetX: Float, val targetY: Float, private val pace: Float = 1f) {
    private val startX: Float
    private val startY: Float
    private val strikeX: Float
    private val strikeY: Float
    /** Direction to face in the end */
    val aimX: Float
    val aimY: Float
    /** When the weapon is used, in seconds from the start */
    val strikeAt: Float
    /** When the enemy feels it */
    val hitAt: Float
    val endAt: Float
    var time = 0f
    /** At the usual pace */
    private val strike: Float
    private val end: Float

    init {
        val isNear = fromX * fromX + fromY * fromY < MAX_WALK * MAX_WALK
        startX = if (isNear) fromX else 0f
        startY = if (isNear) fromY else 0f
        // When taking the enemy's place, it comes from where it was
        val conquers = targetX == 0f && targetY == 0f
        val x = if (conquers) -startX else targetX
        val y = if (conquers) -startY else targetY
        val distance = max(sqrt(x * x + y * y), 0.01f)
        aimX = x / distance
        aimY = y / distance
        val isMelee = weapon == Weapon.None
        // Nobody shoots from the place that is still to be taken
        val reach = if (isMelee) REACH else min(distance, SHORT_RANGE)
        strikeX = if (isMelee || conquers) targetX - aimX * reach else 0f
        strikeY = if (isMelee || conquers) targetY - aimY * reach else 0f
        val flight = if (conquers) reach else distance
        val walk = sqrt((startX - strikeX) * (startX - strikeX) + (startY - strikeY) * (startY - strikeY))
        strike = max(MIN_WINDUP, walk / SPEED + 0.12f)
        val hit = strike + when (weapon) {
            Weapon.None -> 0f
            // While they are shooting
            Weapon.Gun -> 0.10f
            Weapon.Bow -> 0.22f + 0.12f * flight
            Weapon.Stone -> 0.40f + 0.16f * flight
            Weapon.Cannon -> 0.06f + 0.05f * flight
            Weapon.Rocket -> 0.20f + 0.13f * flight
            Weapon.Torpedo -> 0.20f + 0.25f * flight
        }
        end = hit + RETURN
        strikeAt = strike / pace
        hitAt = hit / pace
        endAt = end / pace
    }

    val isOver get() = time >= endAt

    /** Share of the way between start and strike that is left, or of the way back */
    private fun part(time: Float) = when {
        time < strike - 0.12f -> 1 - smooth(time / (strike - 0.12f))
        time < strike + 0.25f -> 0f
        else -> smooth((time - strike - 0.25f) / (end - strike - 0.25f))
    }
    private fun offset(time: Float, startAt: Float, strikeAt: Float) = if (time < strike) strikeAt + (startAt - strikeAt) * part(time) else strikeAt * (1 - part(time))
    val offsetX get() = offset(time * pace, startX, strikeX)
    val offsetY get() = offset(time * pace, startY, strikeY)
    val isWalking get() = part(time * pace).let { it > 0.02f && it < 0.98f }

    /** How far a single figure is behind the others when it moves, from 0 to 1 for [random]. Nobody is late in the end. */
    private fun late(random: Float): Float {
        val now = time * pace
        return now - random * WALK_STAGGER * ((end - now) / 0.3f).coerceIn(0f, 1f)
    }
    /** Where one figure is, compared to its unit */
    fun lagX(random: Float) = offset(late(random), startX, strikeX) - offsetX
    fun lagY(random: Float) = offset(late(random), startY, strikeY) - offsetY

    /** By how many seconds one figure uses its weapon later than the first */
    fun delay(random: Float) = random * (if (weapon == Weapon.Gun || weapon == Weapon.Bow || weapon == Weapon.None) STAGGER else STAGGER * 0.5f) / pace

    /** For the animation of arms: 0.5 when the weapon is used. */
    fun progress(random: Float = 0f): Float {
        val late = delay(random) * pace
        val now = time * pace - late
        // Those who begin late have to hurry
        return if (now < strike) 0.5f * max(0f, 1 - (strike - now) / WINDUP) else min(1f, 0.5f + 0.5f * (now - strike) / min(FOLLOW_THROUGH, end - strike - late))
    }

    companion object {
        /** As long as it takes the 2D map's units to lunge at each other */
        const val MIN_WINDUP = 0.3f
        /** For [pace] */
        const val FAST = 2.2f
        private const val STAGGER = 0.26f
        private const val WALK_STAGGER = 0.09f
        private const val WINDUP = 0.45f
        private const val FOLLOW_THROUGH = 0.7f
        private const val RETURN = 0.75f
        /** Distance to the center of an enemy's tile */
        private const val REACH = 0.62f
        /** The same for those who shoot before they move in */
        private const val SHORT_RANGE = 1.1f
        /** Hexes are 1.7 apart */
        private const val SPEED = 4.2f
        private const val MAX_WALK = 6f
        private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    }
}
