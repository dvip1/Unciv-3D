package com.unciv.renderer3d.units

import com.unciv.models.ruleset.unit.BaseUnit

enum class Weapon { None, Bow, Stone, Gun, Cannon, Rocket, Torpedo }

/**
 * What a unit looks like. [figures] of [model] stand on its tile, fewer when it has lost health, along with two of [crew].
 *
 * Models are in resources/models3d/units.glb, see assets-src/make_units.py.
 * Aircraft and missiles are missing as the game never shows them on the map.
 */
enum class UnitModel(val model: String, val figures: Int = 6, val scale: Float = 1f, val crew: String? = null, private val names: String = "") {
    Warrior("warrior", names = "Warrior, Maori Warrior, Jaguar, Brute, Marauder"),
    Spearman("spearman", names = "Spearman, Hoplite, Persian Immortal, Pictish Warrior"),
    Swordsman("swordsman", names = "Swordsman, Legion, Mohawk Warrior"),
    Pikeman("pikeman", names = "Pikeman, Landsknecht"),
    Longswordsman("longswordsman", names = "Longswordsman, Samurai, Berserker"),
    Archer("archer", names = "Archer, Bowman, Slinger, Atlatlist, Composite Bowman"),
    Longbowman("longbowman", names = "Longbowman"),
    Crossbowman("crossbowman", names = "Crossbowman, Chu-Ko-Nu"),
    Musketman("musketman", names = "Musketman, Musketeer, Janissary, Minuteman, Tercio, Carolean, Mehal Sefari"),
    Rifleman("rifleman", names = "Rifleman, Norwegian Ski Infantry"),
    Infantry("infantry", names = "Great War Infantry, Foreign Legion, Infantry"),
    ModernInfantry("modern", names = "Paratrooper, Marine"),
    Scout("scout", 1, 1.25f, names = "Scout"),

    Horseman("horseman", 4, names = "Horseman, Companion Cavalry"),
    HorseArcher("horse_archer", 4, names = "Skirmisher, Horse Archer, Keshik"),
    Knight("knight", 4, names = "Knight, Conquistador, Cataphract"),
    Lancer("lancer", 4, names = "Lancer, Sipahi, Hakkapeliitta"),
    Cavalry("cavalry", 4, names = "Cavalry, Cossack, Hussar"),
    Camel("camel", 4, names = "Camel Archer, Mandekalu Cavalry"),
    Elephant("elephant", 2, names = "War Elephant, African Forest Elephant, Naresuan's Elephant"),
    Chariot("chariot", 2, names = "Chariot Archer, War Chariot"),

    Ram("ram", 1, 1.35f, "warrior", "Battering Ram"),
    Catapult("catapult", 1, 1.35f, "swordsman", "Catapult, Ballista"),
    Trebuchet("trebuchet", 1, 1.15f, "pikeman", "Trebuchet, Hwach'a"),
    Cannon("cannon", 2, 1.2f, "musketman", "Cannon"),
    Artillery("artillery", 2, 1.2f, "infantry", "Artillery"),
    RocketArtillery("rocket_artillery", 2, names = "Rocket Artillery"),
    GatlingGun("gatling", 1, 1.4f, "rifleman", "Gatling Gun"),
    MachineGun("machine_gun", 1, 1.6f, "infantry", "Machine Gun"),
    AntiTankGun("at_gun", 1, 1.4f, "modern", "Anti-Tank Gun"),
    AntiAircraftGun("aa_gun", 2, names = "Anti-Aircraft Gun"),
    MobileSam("sam", 2, names = "Mobile SAM"),
    Landship("landship", 2, names = "Landship"),
    Tank("tank", 3, names = "Tank, Panzer"),
    ModernArmor("modern_tank", 3, names = "Modern Armor"),
    MechanizedInfantry("apc", 2, 1f, "modern", "Mechanized Infantry"),
    DeathRobot("robot", 1, 1.25f, names = "Giant Death Robot"),
    Helicopter("helicopter", 2, names = "Helicopter Gunship"),

    Galley("galley", 1, names = "Trireme, Galley, Quinquereme"),
    Dromon("dromon", 1, names = "Dromon, Galleass"),
    Caravel("caravel", 1, names = "Caravel"),
    Privateer("privateer", 1, names = "Privateer, Sea Beggar"),
    Frigate("frigate", 1, 1.05f, names = "Frigate, Ship of the Line, Great Admiral"),
    TurtleShip("turtle_ship", 1, 1.1f, names = "Turtle Ship"),
    Ironclad("ironclad", 1, 1.1f, names = "Ironclad"),
    Destroyer("destroyer", 1, names = "Destroyer"),
    Battleship("battleship", 1, 1.1f, names = "Battleship"),
    MissileCruiser("missile_cruiser", 1, 1.1f, names = "Missile Cruiser"),
    Carrier("carrier", 1, 1.12f, names = "Carrier"),
    Submarine("submarine", 1, names = "Submarine, Nuclear Submarine"),
    WorkBoats("work_boat", 1, 1.1f, names = "Work Boats"),
    Transport("transport", 1),
    ModernTransport("transport_modern", 1),

    Worker("worker", 2, 1.1f, names = "Worker"),
    Settler("wagon", 1, 1.05f, "settler", "Settler"),
    Pilgrim("pilgrim", 1, 1.3f, names = "Missionary, Inquisitor, Great Prophet"),
    Scholar("scholar", 1, 1.3f, names = "Great Artist, Great Scientist, Great Merchant, Great Engineer"),
    General("general", 1, 1.25f, names = "Great General, Khan"),
    SpaceshipPart("rocket_part", 1, 1.1f, names = "SS Booster, SS Cockpit, SS Engine, SS Stasis Chamber");

    /** How it fights from afar, or [Weapon.None] if it has to get close */
    val weapon get() = when (this) {
        Archer, Longbowman, Crossbowman, HorseArcher, Camel, Chariot, Elephant, Galley, Dromon -> Weapon.Bow
        Catapult, Trebuchet -> Weapon.Stone
        Musketman, Rifleman, Infantry, ModernInfantry, GatlingGun, MachineGun, MechanizedInfantry -> Weapon.Gun
        Cannon, Artillery, AntiTankGun, AntiAircraftGun, Landship, Tank, ModernArmor -> Weapon.Cannon
        RocketArtillery, MobileSam, DeathRobot, MissileCruiser, Helicopter -> Weapon.Rocket
        Submarine -> Weapon.Torpedo
        in Caravel..Carrier -> Weapon.Cannon
        else -> Weapon.None
    }

    /** Has its guns at the sides */
    val hasBroadside get() = this in Caravel..TurtleShip

    /** Name of the sound it makes when moving, from assets-src/make_sounds.py */
    val movementSound get() = when (this) {
        Horseman, HorseArcher, Knight, Lancer, Cavalry, Camel, Elephant, General -> "moveHorses"
        Chariot, Ram, Catapult, Trebuchet, Cannon, Artillery, GatlingGun, AntiTankGun, Settler, SpaceshipPart -> "moveWheels"
        RocketArtillery, AntiAircraftGun, MobileSam, Landship, Tank, ModernArmor, MechanizedInfantry, DeathRobot -> "moveEngine"
        Helicopter -> "moveHelicopter"
        Galley, Dromon, WorkBoats, Transport -> "moveOars"
        Caravel, Privateer, Frigate, TurtleShip -> "moveSail"
        Ironclad, Destroyer, Battleship, MissileCruiser, Carrier, Submarine, ModernTransport -> "moveSteamer"
        else -> "moveMarch"
    }

    val isShip get() = this in Galley..ModernTransport
    val isVehicle get() = this in Ram..Helicopter || this == SpaceshipPart || this == Settler

    companion object {
        private val byName = values().flatMap { model -> model.names.split(", ").filter { it.isNotEmpty() }.map { it to model } }.toMap()

        /** For units of mods, when nothing better is known */
        private val byType = mapOf(
            "Civilian" to Worker, "Scout" to Scout, "Sword" to Swordsman, "Archery" to Archer, "Mounted" to Horseman, "Siege" to Catapult,
            "Gunpowder" to Rifleman, "Ranged Gunpowder" to MachineGun, "Armored" to Tank, "Helicopter" to Helicopter,
            "Civilian Water" to WorkBoats, "Melee Water" to Caravel, "Ranged Water" to Frigate, "Submarine" to Submarine, "Aircraft Carrier" to Carrier,
        )

        fun of(name: String): UnitModel? = byName[name]

        fun similarTo(unit: BaseUnit): UnitModel? = of(unit.name) ?: unit.replaces?.let { of(it) } ?: byType[unit.unitType]
    }
}
