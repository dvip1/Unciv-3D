package com.unciv.renderer3d.map

import com.unciv.logic.map.HexCoord

enum class Biome { Grass, Plains, Desert, Tundra, Snow, Coast, Ocean, Lake;
    val isWater get() = this >= Coast
}
enum class Relief { Flat, Hill, Mountain }
enum class Vegetation { None, Forest, Jungle }

/** What shapes the ground of a tile, beyond its [Relief] */
enum class Feature(val title: String?) {
    None(null), Marsh("Marsh"), Oasis("Oasis"), FloodPlains("Flood plains"), Ice("Ice"), Atoll("Atoll"),
    Reef("Great Barrier Reef"), Lake("Lake Victoria"), Spring(null)
}

/** [title] is the name in the rulesets. Others are left to the 2D map. */
enum class Improvement(val title: String) {
    Farm("Farm"), LumberMill("Lumber mill"), Mine("Mine"), TradingPost("Trading post"), Camp("Camp"), OilWell("Oil well"),
    OffshorePlatform("Offshore Platform"), Pasture("Pasture"), Plantation("Plantation"), Quarry("Quarry"), FishingBoats("Fishing Boats"),
    Fort("Fort"), Academy("Academy"), Landmark("Landmark"), Manufactory("Manufactory"), CustomsHouse("Customs house"),
    HolySite("Holy site"), Citadel("Citadel"), Moai("Moai"), TerraceFarm("Terrace farm"), Polder("Polder"),
    AncientRuins("Ancient ruins"), CityRuins("City ruins"), BarbarianCamp("Barbarian encampment");

    companion object {
        private val byTitle = values().associateBy { it.title }
        fun of(title: String?) = byTitle[title]
    }
}

/** Natural wonders with a model of their own. Two more are a [Feature]. */
enum class Wonder(val title: String, val inWater: Boolean = false) {
    Fuji("Mount Fuji"), Kilimanjaro("Mount Kilimanjaro"), Krakatoa("Krakatoa", true), Gibraltar("Rock of Gibraltar"),
    Potosi("Cerro de Potosi"), Kailash("Mount Kailash"), Sinai("Mount Sinai"), SriPada("Sri Pada"), Uluru("Uluru"),
    GrandMesa("Grand Mesa"), Crater("Barringer Crater"), Geyser("Old Faithful"), ElDorado("El Dorado"),
    Solomon("King Solomon's Mines"), Fountain("Fountain of Youth");

    companion object {
        private val byTitle = values().associateBy { it.title }
        fun of(title: String?) = byTitle[title]
    }
}

/** What there is to be found on a tile, by the name in the rulesets */
enum class Resource {
    Cattle, Sheep, Deer, Bananas, Wheat, Stone, Fish, Bison, Horses, Iron, Coal, Oil, Aluminum, Uranium, Furs, Cotton, Dyes, Gems, Gold, Silver, Incense, Ivory, Silk, Spices, Wine, Sugar,
    Marble, Whales, Pearls, Citrus, Copper, Cocoa, Crab, Salt, Truffles;

    companion object {
        private val byTitle = values().associateBy { it.name }
        fun of(title: String?) = if (title == "Gold Ore") Gold else byTitle[title]
    }
}

/** Wonders built in cities, as far as there is anything to be seen of them */
enum class WorldWonder(val title: String) {
    Pyramids("The Pyramids"), Stonehenge("Stonehenge"), Artemis("Temple of Artemis"), GreatLibrary("The Great Library"), Mausoleum("Mausoleum of Halicarnassus"),
    Zeus("Statue of Zeus"), Lighthouse("The Great Lighthouse"), HangingGardens("Hanging Gardens"), TerracottaArmy("Terracotta Army"), Oracle("The Oracle"),
    Petra("Petra"), GreatWall("Great Wall"), Colossus("Colossus"), HagiaSophia("Hagia Sophia"), Djenne("Great Mosque of Djenne"),
    ChichenItza("Chichen Itza"), MachuPicchu("Machu Picchu"), AngkorWat("Angkor Wat"), Alhambra("Alhambra"), NotreDame("Notre Dame"),
    SistineChapel("Sistine Chapel"), ForbiddenPalace("Forbidden Palace"), LeaningTower("Leaning Tower of Pisa"), Himeji("Himeji Castle"), TajMahal("Taj Mahal"),
    PorcelainTower("Porcelain Tower"), Kremlin("Kremlin"), Louvre("The Louvre"), BigBen("Big Ben"), BrandenburgGate("Brandenburg Gate"),
    Eiffel("Eiffel Tower"), Liberty("Statue of Liberty"), Neuschwanstein("Neuschwanstein"), Cristo("Cristo Redentor"), Pentagon("Pentagon"),
    SydneyOpera("Sydney Opera House"), CnTower("CN Tower"), UnitedNations("United Nations");

    companion object {
        private val byTitle = values().associateBy { it.title }
        fun of(title: String) = byTitle[title]
    }
}

enum class Road { None, Road, Railroad }

/** How cities of an era are built */
enum class CityStyle { Ancient, Classical, Medieval, Renaissance, Industrial, Modern, Future }

/** Where in the world a city could be, which makes a difference until industry makes them all look alike. [Village] is about building with wood and thatch. */
enum class Culture { Western, Asian, Eastern, American, Village }

/** @property size 1 to [LARGEST]
 *  @property wonders in the order of the enum */
data class CityLook(val size: Int = 3, val style: CityStyle = CityStyle.Classical, val walls: Boolean = false, val wonders: List<WorldWonder> = emptyList(),
    val culture: Culture = Culture.Western) {
    companion object {
        const val LARGEST = 4
        fun sizeOf(population: Int) = if (population < 5) 1 else if (population < 10) 2 else if (population < 17) 3 else LARGEST
    }
}

/**
 * Everything the renderer may know about one tile.
 * Instances exist only for tiles the player has explored, see [RenderMap.get].
 */
data class RenderTile(
    val biome: Biome,
    val relief: Relief = Relief.Flat,
    val vegetation: Vegetation = Vegetation.None,
    val hasBottomRightRiver: Boolean = false,
    val hasBottomRiver: Boolean = false,
    val hasBottomLeftRiver: Boolean = false,
    /** Currently observed; `false` means explored but under fog of war */
    val visible: Boolean = true,
    /** The city whose center this is */
    val city: CityLook? = null,
    val feature: Feature = Feature.None,
    val improvement: Improvement? = null,
    val pillaged: Boolean = false,
    val wonder: Wonder? = null,
    val fallout: Boolean = false,
    /** Only if the player has the technology to see it */
    val resource: Resource? = null,
    /** Two bits per neighbor, see [roadTo] */
    val roads: Int = 0,
    /** Atlas region of a visible unit's icon */
    val unitIcon: String? = null,
) {
    val settlement get() = city != null

    /** The road leaving the tile across an edge, indexed like [HexGeometry.neighborX] */
    fun roadTo(neighbor: Int): Road = roadKinds[roads shr (neighbor * 2) and 3]

    companion object {
        private val roadKinds = Road.values()
        fun packRoads(roadTo: (Int) -> Road) = (0 until 6).fold(0) { packed, i -> packed or (roadTo(i).ordinal shl (i * 2)) }
    }
}

/**
 * The renderer's only source of map data.
 *
 * Implementations must return `null` both for unexplored tiles and for coordinates outside the map, so that nothing derived
 * from it - terrain, normals, shadows, mesh extents - can depend on information hidden from the player.
 */
interface RenderMap {
    /** [hexX]/[hexY] may be any coordinate, implementations of wrapping maps normalize it */
    fun get(hexX: Int, hexY: Int): RenderTile?
    /** Canonical coordinates of all explored tiles */
    val explored: Collection<HexCoord>
    /** Number of columns after which the map repeats horizontally, or 0. Always even, as in Unciv. */
    val wrapColumns: Int
}

/** Shifts by whole map widths into columns `-wrap/2 until wrap/2` */
fun normalizeWrapped(hexX: Int, hexY: Int, wrapColumns: Int): HexCoord {
    if (wrapColumns == 0) return HexCoord.of(hexX, hexY)
    val half = wrapColumns / 2
    // One map width is `half` steps along each of the opposing axes, which keeps x + y, thus the height on screen
    val shift = Math.floorDiv(HexGeometry.column(hexX, hexY) + half, wrapColumns) * half
    return HexCoord.of(hexX + shift, hexY - shift)
}
