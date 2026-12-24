package com.unciv.renderer3d.terrain

import com.unciv.renderer3d.map.Wonder
import com.unciv.renderer3d.map.WorldWonder

/** Models in resources/models3d, see assets-src/make_models.py, make_structures.py, make_cities.py, make_styles.py and make_resources.py */
enum class PropType(val file: String, val model: String) {
    Broadleaf0("nature", "broadleaf0"), Broadleaf1("nature", "broadleaf1"), Broadleaf2("nature", "broadleaf2"),
    Conifer0("nature", "conifer0"), Conifer1("nature", "conifer1"),
    Jungle0("nature", "jungle0"), Jungle1("nature", "jungle1"), Palm("nature", "palm0"),
    Bush("nature", "bush0"), Tuft("nature", "tuft0"), Rock0("nature", "rock0"), Rock1("nature", "rock1"),

    Hut("city", "hut"), LongHut("city", "long_hut"), MudHouse("city", "mud_house"), RaisedStore("city", "raised_store"), GreatHall("city", "great_hall"),
    Palisade0("city", "palisade0"), Palisade1("city", "palisade1"), House0("city", "house0"), House1("city", "house1"), House2("city", "house2"),
    Temple("city", "temple"), Amphitheatre("city", "amphitheatre"), Timbered0("city", "timbered0"), Timbered1("city", "timbered1"), Timbered2("city", "timbered2"),
    Church("city", "church"), Keep("city", "keep"), Townhouse0("city", "townhouse0"), Townhouse1("city", "townhouse1"), Townhouse2("city", "townhouse2"),
    Townhouse3("city", "townhouse3"), Duomo("city", "duomo"), Loggia("city", "loggia"), Terrace0("city", "terrace0"), Terrace1("city", "terrace1"),
    Tenement("city", "tenement"), Factory("city", "factory"), TownHall("city", "town_hall"), Apartments("city", "apartments"), Office("city", "office"),
    Deco("city", "deco"), Slab("city", "slab"), Bungalow0("city", "bungalow0"), Bungalow1("city", "bungalow1"), Capitol("city", "capitol"),
    Stadium("city", "stadium"), Twist("city", "twist"), Shell("city", "shell"), Gardens("city", "gardens"), Villa("city", "villa"),
    Needle("city", "needle"), Biodome("city", "biodome"), GroundDirt0("city", "ground_dirt0"), GroundDirt1("city", "ground_dirt1"), GroundCobble0("city", "ground_cobble0"),
    GroundCobble1("city", "ground_cobble1"), GroundGrid0("city", "ground_grid0"), GroundGrid1("city", "ground_grid1"), Walls0("city", "walls0"), Walls1("city", "walls1"), Bastions0("city", "bastions0"), Bastions1("city", "bastions1"),
    Jetty("city", "jetty"), Quay("city", "quay"), Warehouse0("city", "warehouse0"), Warehouse1("city", "warehouse1"), Park("city", "park"),

    Barn("works", "barn"), Haystack("works", "haystack"), Fence("works", "fence"), Sheep("works", "sheep"), Cow("works", "cow"),
    MineEntrance("works", "mine"), Cart("works", "cart"), Headframe("works", "headframe"), Quarry("works", "quarry"), Crane("works", "crane"),
    Sawmill("works", "sawmill"), Logs("works", "logs"), Stump("works", "stump"), Tent("works", "tent"), RedTent("works", "tent_red"),
    Stall0("works", "stall0"), Stall1("works", "stall1"), Crates("works", "crates"), Campfire("works", "campfire"), Rack("works", "rack"),
    Pumpjack("works", "pumpjack"), Derrick("works", "derrick"), Platform("works", "platform"), Boat("works", "boat"), Buoys("works", "buoys"),
    Fort("works", "fort"), Citadel("works", "citadel"), Academy("works", "academy"), Landmark("works", "landmark"),
    Manufactory("works", "manufactory"), Customs("works", "customs"), Shrine("works", "shrine"), Moai("works", "moai"),
    Windmill("works", "windmill"), Ruin("works", "ruin"), Rubble("works", "rubble"),
    Barbarians("works", "barbarians"), Bridge("works", "bridge"), Ice0("works", "ice0"), Ice1("works", "ice1"),

    AsiaHouse0("styles", "asia_house0"), AsiaHouse1("styles", "asia_house1"), AsiaHouse2("styles", "asia_house2"), AsiaPalace("styles", "asia_palace"), Pagoda("styles", "pagoda"), AsiaTemple("styles", "asia_temple"),
    EastHouse0("styles", "east_house0"), EastHouse1("styles", "east_house1"), EastHouse2("styles", "east_house2"), Ziggurat("styles", "ziggurat"), Mosque("styles", "mosque"), Bazaar("styles", "bazaar"),
    MayaHouse0("styles", "maya_house0"), MayaHouse1("styles", "maya_house1"), MayaPalace("styles", "maya_palace"), StepPyramid("styles", "step_pyramid"), BallCourt("styles", "ball_court"),

    Horse("resources", "horse"), WhiteHorse("resources", "horse_white"), Deer("resources", "deer"), Bison("resources", "bison"), Elephant("resources", "elephant"), Fox("resources", "fox"),
    Fish("resources", "fish"), Whale("resources", "whale"), Crab("resources", "crab"), Iron("resources", "iron"), Coal("resources", "coal"), Copper("resources", "copper"), Aluminum("resources", "aluminum"),
    Uranium("resources", "uranium"), Gold("resources", "gold"), Silver("resources", "silver"), Gems("resources", "gems"), Salt("resources", "salt"), Marble("resources", "marble"), Stone("resources", "stone"),
    Oil("resources", "oil"), Cotton("resources", "cotton"), Dyes("resources", "dyes"), Spices("resources", "spices"), Cocoa("resources", "cocoa"), Citrus("resources", "citrus"), Silk("resources", "silk"),
    Incense("resources", "incense"), Truffles("resources", "truffles"), Sugar("resources", "sugar"), Wine("resources", "wine"), Wheat("resources", "wheat"),
    Toxic("resources", "toxic"), DeadTree0("resources", "dead_tree0"), DeadTree1("resources", "dead_tree1"), DeadTree2("resources", "dead_tree2"),

    Fuji("wonders", "fuji"), Kilimanjaro("wonders", "kilimanjaro"), Krakatoa("wonders", "krakatoa"), Gibraltar("wonders", "gibraltar"),
    Potosi("wonders", "potosi"), Kailash("wonders", "kailash"), Sinai("wonders", "sinai"), SriPada("wonders", "sri_pada"),
    Uluru("wonders", "uluru"), GrandMesa("wonders", "grand_mesa"), Crater("wonders", "crater"), Geyser("wonders", "geyser"),
    ElDorado("wonders", "el_dorado"), Solomon("wonders", "solomon"), Fountain("wonders", "fountain"),

    Pyramids("world_wonders", "pyramids"), Stonehenge("world_wonders", "stonehenge"), Artemis("world_wonders", "artemis"), GreatLibrary("world_wonders", "great_library"),
    Mausoleum("world_wonders", "mausoleum"), Zeus("world_wonders", "zeus"), Lighthouse("world_wonders", "lighthouse"), HangingGardens("world_wonders", "hanging_gardens"),
    TerracottaArmy("world_wonders", "terracotta_army"), Oracle("world_wonders", "oracle"), Petra("world_wonders", "petra"), GreatWall("world_wonders", "great_wall"),
    Colossus("world_wonders", "colossus"), HagiaSophia("world_wonders", "hagia_sophia"), Djenne("world_wonders", "djenne"), ChichenItza("world_wonders", "chichen_itza"),
    MachuPicchu("world_wonders", "machu_picchu"), AngkorWat("world_wonders", "angkor_wat"), Alhambra("world_wonders", "alhambra"), NotreDame("world_wonders", "notre_dame"),
    SistineChapel("world_wonders", "sistine_chapel"), ForbiddenPalace("world_wonders", "forbidden_palace"), LeaningTower("world_wonders", "leaning_tower"), Himeji("world_wonders", "himeji"),
    TajMahal("world_wonders", "taj_mahal"), PorcelainTower("world_wonders", "porcelain_tower"), Kremlin("world_wonders", "kremlin"), Louvre("world_wonders", "louvre"),
    BigBen("world_wonders", "big_ben"), BrandenburgGate("world_wonders", "brandenburg_gate"), Eiffel("world_wonders", "eiffel"), Liberty("world_wonders", "liberty"),
    Neuschwanstein("world_wonders", "neuschwanstein"), Cristo("world_wonders", "cristo"), Pentagon("world_wonders", "pentagon"), SydneyOpera("world_wonders", "sydney_opera"),
    CnTower("world_wonders", "cn_tower"), UnitedNations("world_wonders", "united_nations");

    /** Not worth a shadow from far away */
    val small get() = this in Bush..Rock1
    /** What units standing there hide */
    val yields get() = this <= Rock1
    val isWonder get() = this >= Fuji

    companion object {
        fun of(wonder: Wonder) = valueOf(wonder.name)
        fun of(wonder: WorldWonder) = valueOf(wonder.name)
    }
}
