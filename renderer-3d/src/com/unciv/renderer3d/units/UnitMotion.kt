package com.unciv.renderer3d.units

import com.badlogic.gdx.math.Vector3

/** How a model from units.glb moves, for unit.vert. The movable parts were marked by make_units.py.
 *  @property pivot Shoulder or axle, in units of the model */
class UnitMotion private constructor(val attack: Attack, val body: Body, val pivot: Vector3) {
    /** In the order of the constants in unit.vert */
    enum class Attack { None, Slash, Thrust, Draw, Gun, Couch, Sling, Swing }
    enum class Body { Person, Rider, Vehicle, Ship }

    companion object {
        private const val PERSON = 0.118f * 1.38f
        private const val RIDER = 0.118f * 1.2f
        private const val MACHINE = 0.118f

        /** Shoulder of someone whose feet are at these coordinates, which are meters as in make_units.py */
        private fun shoulder(scale: Float, x: Float = 0f, back: Float = 0f, z: Float = 0f) =
            Vector3(x - 0.29f, z + 1.42f, -back).scl(scale)

        private val seated = shoulder(RIDER, back = 0.05f, z = 0.62f)

        private val byModel = HashMap<String, UnitMotion>().apply {
            fun put(names: String, attack: Attack, body: Body, pivot: Vector3) { for (name in names.split(' ')) this[name] = UnitMotion(attack, body, pivot) }
            put("warrior swordsman longswordsman worker scout jaguar legion mohawk samurai berserker", Attack.Slash, Body.Person, shoulder(PERSON))
            put("spearman pikeman hoplite immortal landsknecht", Attack.Thrust, Body.Person, shoulder(PERSON))
            put("archer longbowman crossbowman slinger chukonu", Attack.Draw, Body.Person, shoulder(PERSON))
            put("musketman rifleman infantry modern musketeer janissary tercio minuteman ski foreign_legion", Attack.Gun, Body.Person, shoulder(PERSON))
            put("settler pilgrim scholar", Attack.None, Body.Person, shoulder(PERSON))
            put("horseman lancer sipahi mandekalu", Attack.Thrust, Body.Rider, seated)
            put("cavalry cossack hussar conquistador", Attack.Slash, Body.Rider, seated)
            put("knight cataphract", Attack.Couch, Body.Rider, seated)
            put("general", Attack.None, Body.Rider, seated)
            put("horse_archer keshik", Attack.Draw, Body.Rider, seated)
            put("camel", Attack.Draw, Body.Rider, shoulder(RIDER, back = 0.02f, z = 1.06f))
            put("elephant", Attack.Draw, Body.Rider, shoulder(RIDER, back = 0.10f, z = 2.05f))
            put("chariot", Attack.Draw, Body.Vehicle, shoulder(RIDER, 0.05f, 1.02f, 0.62f))
            put("catapult", Attack.Sling, Body.Vehicle, Vector3(0f, 0.70f, -0.02f).scl(MACHINE))
            put("trebuchet", Attack.Swing, Body.Vehicle, Vector3(0f, 2.55f, 0f).scl(MACHINE))
        }
        private val ship = UnitMotion(Attack.None, Body.Ship, Vector3())
        private val vehicle = UnitMotion(Attack.None, Body.Vehicle, Vector3())
        private val ships = UnitModel.values().filter { it.isShip }.map { it.model }.toSet()

        fun of(model: String) = byModel[model] ?: if (model in ships) ship else vehicle
    }
}
