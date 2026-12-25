package com.unciv.renderer3d.units

import com.badlogic.gdx.math.Vector3
import com.unciv.renderer3d.render.EffectLayer
import com.unciv.renderer3d.render.EffectLayer.Kind
import com.unciv.renderer3d.render.EffectLayer.Particle
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What weapons, hooves and ships leave in the air and on the water */
class BattleEffects(private val effects: EffectLayer) {
    private val random = Random(7)
    private fun vary(range: Float) = (random.nextFloat() * 2 - 1) * range
    private fun around(range: Float) = Vector3(vary(range), vary(range) * 0.4f, vary(range))

    /** @param muzzles Where shots come from
     *  @param delays When each of them does, as not all shoot at the same moment
     *  @param flight How long they take */
    fun fire(weapon: Weapon, muzzles: List<Vector3>, delays: List<Float>, target: Vector3, flight: Float) {
        for ((i, muzzle) in muzzles.withIndex()) {
            val delay = delays.getOrElse(i) { 0f }
            val aim = Vector3(target).sub(muzzle).nor()
            when (weapon) {
                Weapon.None -> {}
                Weapon.Bow -> repeat(2) {
                    shoot(Kind.Streak, muzzle, Vector3(target).add(around(0.32f)), flight, delay + it * 0.07f, ARROW, 0.0065f, 2.4f, 0.075f)
                }
                Weapon.Stone -> shoot(Kind.Ball, muzzle, target, flight, delay, STONE, 0.035f, 2.6f)
                Weapon.Gun -> {
                    val end = Vector3(muzzle).mulAdd(aim, 0.05f)
                    flash(end, 0.055f, delay)
                    puffs(end, Vector3(aim).scl(0.55f), 4, 0.024f, 0.10f, 0.62f, delay)
                }
                Weapon.Cannon -> {
                    val end = Vector3(muzzle).mulAdd(aim, 0.08f)
                    val isSalvo = muzzles.size > 3
                    flash(end, if (isSalvo) 0.10f else 0.15f, delay)
                    puffs(end, Vector3(aim).scl(1.2f), if (isSalvo) 5 else 8, 0.045f, 0.19f, 0.72f, delay)
                    sparks(end, aim, if (isSalvo) 3 else 7, 1.1f, delay)
                    shoot(Kind.Ball, end, target, flight, delay, IRON, 0.018f, 0.6f)
                }
                Weapon.Rocket -> repeat(2) {
                    val delay = delay + it * 0.14f
                    val hit = Vector3(target).add(around(0.2f))
                    shoot(Kind.Streak, muzzle, hit, flight, delay, METAL, 0.012f, 1.2f, 0.055f)
                    // Its trail: smoke left behind along the same curve
                    for (i in 0 until 9) {
                        val t = i / 9f
                        val y = muzzle.y + (hit.y - muzzle.y) * t + 0.6f * flight * flight * t * (1 - t)
                        effects.add(Particle(Kind.Cloud, Vector3(muzzle.x + (hit.x - muzzle.x) * t, y, muzzle.z + (hit.z - muzzle.z) * t), around(0.05f), SMOKE, 0.55f, 0.9f,
                            0.028f, 0.11f, drag = 0.2f, delay = delay + t * flight))
                    }
                    flash(muzzle, 0.08f, delay)
                    puffs(muzzle, Vector3(aim).scl(-0.8f), 4, 0.03f, 0.14f, 0.6f, delay)
                }
                Weapon.Torpedo -> for (i in 0 until 10) {
                    val t = i / 10f
                    effects.add(Particle(Kind.Foam, Vector3(muzzle).lerp(target, t).apply { y = target.y + 0.01f }, Vector3(), FOAM, 0.5f, 1f, 0.03f, 0.09f, delay = t * flight))
                }
            }
        }
    }

    /** On a curve that ends at [to] */
    private fun shoot(kind: Kind, from: Vector3, to: Vector3, seconds: Float, delay: Float, color: Vector3, size: Float, gravity: Float, length: Float = 0f) {
        val velocity = Vector3(to).sub(from).scl(1 / seconds)
        velocity.y += gravity * seconds / 2
        effects.add(Particle(kind, Vector3(from), velocity, color, 1f, seconds, size, size, gravity, delay = delay, length = length, fadeIn = 0f))
    }

    private fun flash(at: Vector3, size: Float, delay: Float) =
        effects.add(Particle(Kind.Fire, Vector3(at), Vector3(), FLAME, 1f, 0.11f, size, size * 1.5f, delay = delay, fadeIn = 0f))

    private fun puffs(at: Vector3, velocity: Vector3, count: Int, size: Float, endSize: Float, opacity: Float, delay: Float = 0f, color: Vector3 = SMOKE) = repeat(count) {
        effects.add(Particle(Kind.Cloud, Vector3(at).add(around(size * 0.4f)), Vector3(velocity).scl(0.4f + 0.6f * random.nextFloat()).add(around(0.12f)).add(0f, 0.08f, 0f), color,
            opacity, 0.7f + 0.8f * random.nextFloat(), size, endSize * (0.7f + 0.6f * random.nextFloat()), fall = -0.05f, drag = 0.08f, delay = delay))
    }

    fun hit(weapon: Weapon, at: Vector3, isWater: Boolean) {
        val explodes = weapon == Weapon.Cannon || weapon == Weapon.Rocket || weapon == Weapon.Torpedo
        if (isWater && (explodes || weapon == Weapon.Stone)) {
            repeat(16) {
                val angle = random.nextFloat() * 2 * PI.toFloat()
                val speed = 0.1f + 0.3f * random.nextFloat()
                effects.add(Particle(Kind.Cloud, Vector3(at).add(around(0.05f)), Vector3(cos(angle) * speed, 0.7f + 0.8f * random.nextFloat(), sin(angle) * speed), FOAM, 0.55f, 0.8f, 0.03f, 0.08f, fall = 2.6f))
            }
            effects.add(Particle(Kind.Foam, Vector3(at), Vector3(), FOAM, 0.6f, 1.6f, 0.08f, 0.36f))
        }
        if (explodes) explode(at)
        if (!isWater) when (weapon) {
            Weapon.Stone, Weapon.Cannon, Weapon.Rocket -> {
                // A ring of dust along the ground
                for (i in 0 until 9) {
                    val angle = (i + random.nextFloat()) * 2 * PI.toFloat() / 9
                    effects.add(Particle(Kind.Cloud, Vector3(at), Vector3(cos(angle) * 1.1f, 0.10f, sin(angle) * 1.1f), DUST, 0.6f, 0.9f + 0.5f * random.nextFloat(), 0.05f, 0.17f, drag = 0.02f))
                }
                // Earth thrown up, falling back
                repeat(6) {
                    effects.add(Particle(Kind.Cloud, Vector3(at).add(around(0.03f)), Vector3(vary(0.28f), 1.0f + 0.7f * random.nextFloat(), vary(0.28f)), SOIL, 0.9f, 0.7f, 0.035f, 0.11f, fall = 3.0f, fadeIn = 0.02f))
                }
                repeat(16) {
                    val angle = random.nextFloat() * 2 * PI.toFloat()
                    val speed = 0.2f + 0.6f * random.nextFloat()
                    val size = 0.008f + 0.010f * random.nextFloat()
                    effects.add(Particle(Kind.Ball, Vector3(at), Vector3(cos(angle) * speed, 0.8f + 1.0f * random.nextFloat(), sin(angle) * speed), SOIL, 1f, 0.65f, size, size * 0.6f, fall = 3.8f, fadeIn = 0f))
                }
            }
            Weapon.None -> {
                puffs(at, Vector3(0f, 0.12f, 0f), 7, 0.045f, 0.18f, 0.45f, color = DUST)
                // Blades that meet
                repeat(3) { sparks(Vector3(at).add(around(0.16f)).add(0f, 0.14f, 0f), UP, 3, 0.6f, it * 0.09f) }
            }
            Weapon.Gun -> repeat(6) {
                val place = Vector3(at).add(vary(0.26f), 0f, vary(0.26f))
                puffs(place, Vector3(0f, 0.4f, 0f), 2, 0.018f, 0.08f, 0.6f, it * 0.045f, DUST)
            }
            else -> {}
        }
    }

    private fun sparks(at: Vector3, direction: Vector3, count: Int, speed: Float, delay: Float = 0f) = repeat(count) {
        val velocity = Vector3(direction).add(vary(0.7f), vary(0.6f) + 0.2f, vary(0.7f)).nor().scl(speed * (0.6f + 0.8f * random.nextFloat()))
        effects.add(Particle(Kind.Spark, Vector3(at), velocity, FLAME, 1f, 0.22f + 0.25f * random.nextFloat(), 0.0055f, 0.002f, fall = 2.2f, drag = 0.3f, delay = delay, length = 0.028f, fadeIn = 0f))
    }

    /** A ball of fire that turns into smoke */
    private fun explode(at: Vector3) {
        flash(Vector3(at).add(0f, 0.07f, 0f), 0.26f, 0f)
        repeat(6) {
            effects.add(Particle(Kind.Cloud, Vector3(at).add(around(0.05f)).add(0f, 0.05f, 0f), Vector3(vary(0.45f), 0.35f + 0.55f * random.nextFloat(), vary(0.45f)), SOOT, 0.92f, 0.75f + 0.35f * random.nextFloat(),
                0.08f, 0.23f, fall = -0.15f, drag = 0.06f, fadeIn = 0.01f, heat = 1f))
        }
        puffs(at, Vector3(0f, 0.8f, 0f), 5, 0.07f, 0.23f, 0.7f, 0.10f, SOOT)
        sparks(Vector3(at).add(0f, 0.04f, 0f), UP, 12, 1.5f)
    }

    /** Behind something that moves over land. [amount] is 1 for a vehicle. */
    fun dust(at: Vector3, amount: Float) = puffs(at, Vector3(0f, 0.06f, 0f), 1, 0.05f * amount, 0.17f * amount, 0.22f * amount, color = DUST)

    /** Behind a ship */
    fun wake(at: Vector3, directionX: Float, directionZ: Float) {
        for (side in -1..1 step 2) effects.add(Particle(Kind.Foam, Vector3(at).add(-directionZ * side * 0.05f, 0f, directionX * side * 0.05f),
            Vector3(-directionZ * side * 0.10f, 0f, directionX * side * 0.10f), FOAM, 0.40f, 1.5f, 0.05f, 0.14f, drag = 0.4f))
    }

    /** Of a destroyed machine or ship */
    fun wreck(at: Vector3) {
        explode(at)
        repeat(8) {
            effects.add(Particle(Kind.Cloud, Vector3(at).add(around(0.08f)), Vector3(vary(0.05f), 0.24f + 0.14f * random.nextFloat(), vary(0.05f)), SOOT, 0.7f, 1.4f, 0.06f, 0.22f, drag = 0.4f, delay = 0.15f + it * 0.10f,
                heat = if (it < 4) 0.8f else 0f))
        }
    }

    companion object {
        private val UP = Vector3(0f, 1f, 0f)
        private val SMOKE = Vector3(0.35f, 0.34f, 0.325f)
        private val SOOT = Vector3(0.135f, 0.112f, 0.092f)
        private val DUST = Vector3(0.30f, 0.235f, 0.155f)
        private val SOIL = Vector3(0.10f, 0.07f, 0.045f)
        private val FOAM = Vector3(0.72f, 0.77f, 0.78f)
        private val ARROW = Vector3(0.16f, 0.10f, 0.05f)
        private val STONE = Vector3(0.24f, 0.23f, 0.21f)
        private val IRON = Vector3(0.03f, 0.03f, 0.03f)
        private val METAL = Vector3(0.30f, 0.30f, 0.30f)
        private val FLAME = Vector3(1.9f, 1.15f, 0.45f)
    }
}
