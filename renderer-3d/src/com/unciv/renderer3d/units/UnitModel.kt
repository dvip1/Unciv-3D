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
    Warrior("warrior", names = "Warrior, Maori Warrior, Brute, Marauder"),
    Spearman("spearman", names = "Spearman, Pictish Warrior"),
    Swordsman("swordsman", names = "Swordsman"),
    Pikeman("pikeman", names = "Pikeman"),
    Longswordsman("longswordsman", names = "Longswordsman"),
    Archer("archer", names = "Archer, Bowman, Atlatlist, Composite Bowman"),
    Longbowman("longbowman", names = "Longbowman"),
    Crossbowman("crossbowman", names = "Crossbowman"),
    Musketman("musketman", names = "Musketman, Carolean, Mehal Sefari"),
    Rifleman("rifleman", names = "Rifleman"),
    Infantry("infantry", names = "Great War Infantry, Infantry"),
    ModernInfantry("modern", names = "Paratrooper, Marine"),
    Scout("scout", 1, 1.25f, names = "Scout"),

    Horseman("horseman", 4, names = "Horseman, Companion Cavalry"),
    HorseArcher("horse_archer", 4, names = "Skirmisher, Horse Archer"),
    Knight("knight", 4, names = "Knight"),
    Lancer("lancer", 4, names = "Lancer, Hakkapeliitta"),
    Cavalry("cavalry", 4, names = "Cavalry"),
    Camel("camel", 4, names = "Camel Archer"),
    Elephant("elephant", 2, names = "War Elephant, African Forest Elephant, Naresuan's Elephant"),
    Chariot("chariot", 2, names = "Chariot Archer, War Chariot"),

    Ram("ram", 1, 1.35f, "warrior", "Battering Ram"),
    Catapult("catapult", 1, 1.35f, "swordsman", "Catapult"),
    Trebuchet("trebuchet", 1, 1.15f, "pikeman", "Trebuchet"),
    Cannon("cannon", 2, 1.2f, "musketman", "Cannon"),
    Artillery("artillery", 2, 1.2f, "infantry", "Artillery"),
    RocketArtillery("rocket_artillery", 2, names = "Rocket Artillery"),
    GatlingGun("gatling", 1, 1.4f, "rifleman", "Gatling Gun"),
    MachineGun("machine_gun", 1, 1.6f, "infantry", "Machine Gun"),
    AntiTankGun("at_gun", 1, 1.4f, "modern", "Anti-Tank Gun"),
    AntiAircraftGun("aa_gun", 2, names = "Anti-Aircraft Gun"),
    MobileSam("sam", 2, names = "Mobile SAM"),
    Landship("landship", 2, names = "Landship"),
    Tank("tank", 3, names = "Tank"),
    ModernArmor("modern_tank", 3, names = "Modern Armor"),
    MechanizedInfantry("apc", 2, 1f, "modern", "Mechanized Infantry"),
    DeathRobot("robot", 1, 1.25f, names = "Giant Death Robot"),
    Helicopter("helicopter", 2, names = "Helicopter Gunship"),

    Galley("galley", 1, names = "Trireme, Galley"),
    Dromon("dromon", 1, names = "Dromon, Galleass"),
    Caravel("caravel", 1, names = "Caravel"),
    Privateer("privateer", 1, names = "Privateer, Sea Beggar"),
    Frigate("frigate", 1, 1.05f, names = "Frigate, Great Admiral"),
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
    SpaceshipPart("rocket_part", 1, 1.1f, names = "SS Booster, SS Cockpit, SS Engine, SS Stasis Chamber"),

    // Unique to nations, but behaving like a common one
    Jaguar("jaguar", Warrior, "Jaguar"),
    Hoplite("hoplite", Spearman, "Hoplite"),
    Immortal("immortal", Spearman, "Persian Immortal"),
    Legion("legion", Swordsman, "Legion"),
    Mohawk("mohawk", Swordsman, "Mohawk Warrior"),
    Landsknecht("landsknecht", Pikeman, "Landsknecht"),
    Samurai("samurai", Longswordsman, "Samurai"),
    Berserker("berserker", Longswordsman, "Berserker"),
    Slinger("slinger", Archer, "Slinger"),
    ChuKoNu("chukonu", Crossbowman, "Chu-Ko-Nu"),
    Musketeer("musketeer", Musketman, "Musketeer"),
    Janissary("janissary", Musketman, "Janissary"),
    Tercio("tercio", Musketman, "Tercio"),
    Minuteman("minuteman", Musketman, "Minuteman"),
    SkiInfantry("ski", Rifleman, "Norwegian Ski Infantry"),
    ForeignLegion("foreign_legion", Infantry, "Foreign Legion"),
    Keshik("keshik", HorseArcher, "Keshik"),
    Conquistador("conquistador", Knight, "Conquistador"),
    Cataphract("cataphract", Knight, "Cataphract"),
    Mandekalu("mandekalu", Knight, "Mandekalu Cavalry"),
    Sipahi("sipahi", Lancer, "Sipahi"),
    Cossack("cossack", Cavalry, "Cossack"),
    Hussar("hussar", Cavalry, "Hussar"),
    Ballista("ballista", Catapult, "Ballista"),
    Hwacha("hwacha", Trebuchet, "Hwach'a"),
    Panzer("panzer", Tank, "Panzer"),
    Quinquereme("quinquereme", Galley, "Quinquereme"),
    ShipOfTheLine("ship_of_the_line", Frigate, "Ship of the Line");

    constructor(model: String, like: UnitModel, names: String) : this(model, like.figures, like.scale, like.crew, names) { kind = like }

    /** What it behaves like, for models unique to a nation. Itself for all others. */
    var kind: UnitModel = this
        private set

    /** How it fights from afar, or [Weapon.None] if it has to get close */
    val weapon get() = if (this == Ballista) Weapon.Bow else if (this == Hwacha) Weapon.Rocket else when (kind) {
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
    val hasBroadside get() = kind in Caravel..TurtleShip

    /** Name of the sound it makes when moving, from assets-src/make_sounds.py */
    val movementSound get() = when (kind) {
        Horseman, HorseArcher, Knight, Lancer, Cavalry, Camel, Elephant, General -> "moveHorses"
        Chariot, Ram, Catapult, Trebuchet, Cannon, Artillery, GatlingGun, AntiTankGun, Settler, SpaceshipPart -> "moveWheels"
        RocketArtillery, AntiAircraftGun, MobileSam, Landship, Tank, ModernArmor, MechanizedInfantry, DeathRobot -> "moveEngine"
        Helicopter -> "moveHelicopter"
        Galley, Dromon, WorkBoats, Transport -> "moveOars"
        Caravel, Privateer, Frigate, TurtleShip -> "moveSail"
        Ironclad, Destroyer, Battleship, MissileCruiser, Carrier, Submarine, ModernTransport -> "moveSteamer"
        else -> "moveMarch"
    }

    val isShip get() = kind in Galley..ModernTransport
    val isVehicle get() = kind in Ram..Helicopter || this == SpaceshipPart || this == Settler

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
