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
     *  @param flight How long they take */
    fun fire(weapon: Weapon, muzzles: List<Vector3>, target: Vector3, flight: Float) {
        for (muzzle in muzzles) {
            val aim = Vector3(target).sub(muzzle).nor()
            when (weapon) {
                Weapon.None -> {}
                Weapon.Bow -> repeat(2) {
                    val delay = random.nextFloat() * 0.12f
                    shoot(Kind.Streak, muzzle, Vector3(target).add(around(0.32f)), flight, delay, ARROW, 0.0065f, 2.4f, 0.075f)
                }
                Weapon.Stone -> shoot(Kind.Ball, muzzle, target, flight, 0f, STONE, 0.035f, 2.6f)
                Weapon.Gun -> {
                    val delay = random.nextFloat() * 0.16f
                    val end = Vector3(muzzle).mulAdd(aim, 0.05f)
                    flash(end, 0.035f, delay)
                    puffs(end, Vector3(aim).scl(0.35f), 3, 0.028f, 0.09f, 0.38f, delay)
                }
                Weapon.Cannon -> {
                    val end = Vector3(muzzle).mulAdd(aim, 0.08f)
                    flash(end, 0.08f, 0f)
                    puffs(end, Vector3(aim).scl(0.8f), if (muzzles.size > 3) 4 else 6, 0.045f, 0.17f, 0.42f)
                    shoot(Kind.Ball, end, target, flight, 0f, IRON, 0.018f, 0.6f)
                }
                Weapon.Rocket -> repeat(2) {
                    val delay = it * 0.14f
                    val hit = Vector3(target).add(around(0.2f))
                    shoot(Kind.Streak, muzzle, hit, flight, delay, METAL, 0.012f, 1.2f, 0.055f)
                    // Its trail: smoke left behind along the same curve
                    for (i in 0 until 9) {
                        val t = i / 9f
                        val y = muzzle.y + (hit.y - muzzle.y) * t + 0.6f * flight * flight * t * (1 - t)
                        effects.add(Particle(Kind.Cloud, Vector3(muzzle.x + (hit.x - muzzle.x) * t, y, muzzle.z + (hit.z - muzzle.z) * t), around(0.05f), SMOKE, 0.30f, 0.8f,
                            0.03f, 0.10f, drag = 0.2f, delay = delay + t * flight))
                    }
                    puffs(muzzle, Vector3(aim).scl(-0.5f), 2, 0.03f, 0.12f, 0.3f, delay)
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
        effects.add(Particle(Kind.Fire, Vector3(at), Vector3(), FLAME, 0.9f, 0.10f, size, size * 1.4f, delay = delay, fadeIn = 0f))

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
        if (explodes) {
            flash(Vector3(at).add(0f, 0.06f, 0f), 0.16f, 0f)
            puffs(at, Vector3(0f, 0.55f, 0f), 7, 0.08f, 0.24f, 0.55f, color = SOOT)
        }
        if (!isWater) when (weapon) {
            Weapon.Stone, Weapon.Cannon, Weapon.Rocket -> {
                puffs(at, Vector3(0f, 0.3f, 0f), 8, 0.08f, 0.26f, 0.5f, color = DUST)
                repeat(9) {
                    val angle = random.nextFloat() * 2 * PI.toFloat()
                    val speed = 0.3f + 0.5f * random.nextFloat()
                    effects.add(Particle(Kind.Ball, Vector3(at), Vector3(cos(angle) * speed, 0.7f + 0.7f * random.nextFloat(), sin(angle) * speed), SOIL, 1f, 0.55f, 0.012f, 0.007f, fall = 3.6f, fadeIn = 0f))
                }
            }
            Weapon.None -> puffs(at, Vector3(0f, 0.12f, 0f), 5, 0.05f, 0.18f, 0.28f, color = DUST)
            Weapon.Gun -> puffs(at, Vector3(0f, 0.15f, 0f), 4, 0.03f, 0.10f, 0.3f, color = DUST)
            else -> {}
        }
    }

    /** Behind something that moves over land. [amount] is 1 for a vehicle. */
    fun dust(at: Vector3, amount: Float) = puffs(at, Vector3(0f, 0.06f, 0f), 1, 0.05f * amount, 0.17f * amount, 0.22f * amount, color = DUST)

    /** Behind a ship */
    fun wake(at: Vector3, directionX: Float, directionZ: Float) {
        for (side in -1..1 step 2) effects.add(Particle(Kind.Foam, Vector3(at).add(-directionZ * side * 0.05f, 0f, directionX * side * 0.05f),
            Vector3(-directionZ * side * 0.10f, 0f, directionX * side * 0.10f), FOAM, 0.40f, 1.5f, 0.05f, 0.14f, drag = 0.4f))
    }

    /** Of a destroyed machine or ship */
    fun wreck(at: Vector3) = repeat(8) {
        effects.add(Particle(Kind.Cloud, Vector3(at).add(around(0.10f)), Vector3(vary(0.05f), 0.22f + 0.12f * random.nextFloat(), vary(0.05f)), SOOT, 0.5f, 1.3f, 0.07f, 0.24f, drag = 0.4f, delay = it * 0.10f))
    }

    companion object {
        private val SMOKE = Vector3(0.34f, 0.33f, 0.32f)
        private val SOOT = Vector3(0.13f, 0.12f, 0.115f)
        private val DUST = Vector3(0.30f, 0.235f, 0.155f)
        private val SOIL = Vector3(0.10f, 0.07f, 0.045f)
        private val FOAM = Vector3(0.72f, 0.77f, 0.78f)
        private val ARROW = Vector3(0.16f, 0.10f, 0.05f)
        private val STONE = Vector3(0.24f, 0.23f, 0.21f)
        private val IRON = Vector3(0.03f, 0.03f, 0.03f)
        private val METAL = Vector3(0.30f, 0.30f, 0.30f)
        private val FLAME = Vector3(1.5f, 0.85f, 0.32f)
    }
}
