package com.unciv.renderer3d

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Files
import com.badlogic.gdx.graphics.Color
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.render.EffectLayer
import com.unciv.renderer3d.render.ModelLibrary
import com.unciv.renderer3d.render.PropGeometry
import com.unciv.renderer3d.units.BattleEffects
import com.unciv.renderer3d.units.Fight
import com.unciv.renderer3d.units.PlacedUnit
import com.unciv.renderer3d.units.UnitLayer
import com.unciv.renderer3d.units.UnitModel
import com.unciv.renderer3d.units.UnitMotion
import com.unciv.renderer3d.units.Weapon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class UnitLayerTest {
    @Test
    fun `whoever takes the place of an enemy attacks from outside of it`() {
        for (weapon in Weapon.values()) {
            val fight = Fight(weapon, -HexGeometry.SQRT3, 0f, 0f, 0f)
            fight.time = fight.strikeAt
            assertTrue("$weapon", fight.offsetX < -0.5f)
            assertEquals("$weapon", 1f, fight.aimX, 0.001f)
            fight.time = fight.endAt
            assertEquals("$weapon", 0f, fight.offsetX, 0.001f)
        }
    }

    private val effects = EffectLayer()
    private val layer = UnitLayer(BattleEffects(effects))
    private fun unit(model: UnitModel, health: Int = 100, id: Int = 1, x: Float = 0f, isWorking: Boolean = false) =
        PlacedUnit(id, model, x, 0f, health = health, first = Color.RED, second = Color.WHITE, isWorking = isWorking)

    /** @return Seconds until nothing moves any more */
    private fun run(vararg units: PlacedUnit, step: Float = 1 / 30f, each: (time: Float) -> Unit = {}): Float {
        var time = 0f
        do {
            time += step
            layer.update(units.toList(), step) { _, _ -> 0.1f }
            effects.update(step)
            each(time)
            assertTrue("$units are still moving", time < 10f)
        } while (layer.isAnimating || effects.isActive)
        return time
    }

    @Test
    fun `fights start and end where the unit is`() {
        for (weapon in Weapon.values()) for ((targetX, targetY) in listOf(0f to 0f, 0f to HexGeometry.SQRT3, 5f to -3f)) {
            if (weapon == Weapon.None && targetX > 2f) continue // Only possible next to each other
            val fight = Fight(weapon, -1.5f, 0.8f, targetX, targetY)
            assertEquals(-1.5f, fight.offsetX, 1e-3f)
            assertEquals(0.8f, fight.offsetY, 1e-3f)
            assertTrue(fight.strikeAt >= Fight.MIN_WINDUP && fight.hitAt >= fight.strikeAt && fight.endAt > fight.hitAt)
            assertTrue("$weapon takes ${fight.endAt} s", fight.endAt < 3.5f)
            var progress = 0f
            var x = fight.offsetX
            while (!fight.isOver) {
                fight.time += 0.01f
                assertTrue(fight.progress() >= progress)
                progress = fight.progress()
                assertTrue("$weapon jumps at ${fight.time}", abs(fight.offsetX - x) < 0.12f)
                x = fight.offsetX
            }
            assertEquals(0f, fight.offsetX, 0.02f)
            assertEquals(0f, fight.offsetY, 0.02f)
            assertEquals(1f, progress, 0.03f)
        }
    }

    @Test
    fun `every unit can attack, and then everything comes to rest`() {
        for (model in UnitModel.values()) {
            layer.reset()
            run(unit(model))
            val fight = Fight(model.weapon, 0f, 0f, HexGeometry.SQRT3, 0f)
            layer.attack(1, fight)
            var hadEffect = false
            run(unit(model)) { if (it < fight.hitAt - 0.05f && effects.isActive) hadEffect = true }
            assertTrue("$model was still fighting", fight.isOver)
            assertTrue("$model shoots without anything to be seen", hadEffect || model.weapon == Weapon.None || model.weapon == Weapon.Gun)
            layer.update(listOf(unit(model)), 1 / 30f) { _, _ -> 0.1f }
            assertFalse(layer.hasChanged)
        }
    }

    @Test
    fun `a faster pace only takes less time`() {
        for (weapon in Weapon.values()) {
            val fight = Fight(weapon, -1.5f, 0.8f, 0f, HexGeometry.SQRT3)
            val fast = Fight(weapon, -1.5f, 0.8f, 0f, HexGeometry.SQRT3, Fight.FAST)
            assertEquals(fight.endAt / Fight.FAST, fast.endAt, 1e-3f)
            for (share in 0..20) {
                fight.time = fight.endAt * share / 20
                fast.time = fast.endAt * share / 20
                assertEquals(fight.offsetX, fast.offsetX, 0.01f)
                assertEquals(fight.progress(0.5f), fast.progress(0.5f), 0.01f)
            }
        }
    }

    @Test
    fun `figures of a unit do not move as one, but arrive together`() {
        for (weapon in Weapon.values()) {
            val fight = Fight(weapon, -1.5f, 0.8f, 0f, HexGeometry.SQRT3)
            var most = 0f
            while (!fight.isOver) {
                fight.time += 0.02f
                most = maxOf(most, abs(fight.lagX(1f)))
                assertEquals(0f, fight.lagX(0f), 1e-4f)
            }
            assertTrue("$weapon: $most", most in 0.05f..0.6f)
            assertEquals(0f, fight.lagX(1f), 0.01f)
            // The last ones finish what they do
            assertTrue(fight.progress(1f) > 0.9f)
        }
    }

    @Test
    fun `working goes on without changing anything, and nobody out of sight is drawn`() {
        layer.idleTime = 1f
        val units = List(20) { unit(UnitModel.Worker, id = it, x = it * 2f, isWorking = true) }
        run(*units.toTypedArray())
        layer.idleTime += 0.5f
        layer.update(units, 1 / 30f) { _, _ -> 0.1f }
        assertFalse(layer.hasChanged)
        assertEquals(40, layer.positions.size)
        layer.update(units, 1 / 30f, { x, _ -> x < 9f }) { _, _ -> 0.1f }
        assertTrue(layer.hasChanged)
        assertEquals(10, layer.positions.size)
    }

    @Test
    fun `figures fall when they are hit, not before`() {
        run(unit(UnitModel.Swordsman))
        layer.hitAfter(1, 0.5f)
        run(unit(UnitModel.Swordsman, 45)) { if (it < 0.45f) assertEquals(0, layer.fallenCount) else if (it in 0.6f..1.5f) assertEquals(3, layer.fallenCount) }
        assertEquals(0, layer.fallenCount)
        layer.hitAfter(1, 0f)
        layer.update(listOf(unit(UnitModel.Swordsman, 0)), 1 / 30f) { _, _ -> 0.1f }
        assertEquals(3, layer.fallenCount)
        run()
    }

    @Test
    fun `losses nobody has seen happening leave no one lying around`() {
        run(unit(UnitModel.Swordsman))
        run(unit(UnitModel.Swordsman, 20)) { assertEquals(0, layer.fallenCount) }
        // Gone without having been hit, such as into the fog
        run { assertEquals(0, layer.fallenCount) }
    }

    @Test
    fun `workers only work while there is time to idle`() {
        run(unit(UnitModel.Worker, isWorking = true))
        layer.update(listOf(unit(UnitModel.Worker, isWorking = true)), 1 / 30f) { _, _ -> 0.1f }
        assertFalse(layer.hasChanged)
        layer.idleTime = 0.5f
        layer.update(listOf(unit(UnitModel.Worker, isWorking = true)), 1 / 30f) { _, _ -> 0.1f }
        assertTrue(layer.hasChanged)
        assertFalse(layer.isAnimating)
    }

    /** See code() in make_units.py: the limb is above the lowest two bits, which are the team */
    @Test
    fun `models have the parts which their attack moves`() {
        Gdx.files = Lwjgl3Files()
        for (type in UnitModel.values()) {
            val motion = UnitMotion.of(type.model)
            if (motion.attack == UnitMotion.Attack.None) continue
            val vertices = ModelLibrary.get("units", type.model, 0)!!.vertices
            val limbs = (0 until vertices.size / PropGeometry.FLOATS).map { (vertices[it * PropGeometry.FLOATS + 8].toRawBits() ushr 24) / 2 / 4 }.toSet()
            val moving = if (motion.attack == UnitMotion.Attack.Sling || motion.attack == UnitMotion.Attack.Swing) setOf(8) else setOf(5, 6)
            assertTrue("${type.model} only has $limbs", limbs.any { it in moving })
        }
    }
}
