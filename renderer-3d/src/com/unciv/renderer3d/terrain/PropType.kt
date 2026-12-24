package com.unciv.renderer3d.terrain

import com.unciv.renderer3d.map.Wonder

/** Models in resources/models3d, see assets-src/make_models.py and make_structures.py */
enum class PropType(val file: String, val model: String) {
    Broadleaf0("nature", "broadleaf0"), Broadleaf1("nature", "broadleaf1"), Broadleaf2("nature", "broadleaf2"),
    Conifer0("nature", "conifer0"), Conifer1("nature", "conifer1"),
    Jungle0("nature", "jungle0"), Jungle1("nature", "jungle1"), Palm("nature", "palm0"),
    Bush("nature", "bush0"), Tuft("nature", "tuft0"), Rock0("nature", "rock0"), Rock1("nature", "rock1"),
    City("city", "city"), House0("city", "house0"), House1("city", "house1"), House2("city", "house2"),

    Barn("works", "barn"), Haystack("works", "haystack"), Fence("works", "fence"), Sheep("works", "sheep"), Cow("works", "cow"),
    MineEntrance("works", "mine"), Cart("works", "cart"), Headframe("works", "headframe"), Quarry("works", "quarry"), Crane("works", "crane"),
    Sawmill("works", "sawmill"), Logs("works", "logs"), Stump("works", "stump"), Tent("works", "tent"), RedTent("works", "tent_red"),
    Stall0("works", "stall0"), Stall1("works", "stall1"), Crates("works", "crates"), Campfire("works", "campfire"), Rack("works", "rack"),
    Pumpjack("works", "pumpjack"), Derrick("works", "derrick"), Platform("works", "platform"), Boat("works", "boat"), Buoys("works", "buoys"),
    Fort("works", "fort"), Citadel("works", "citadel"), Academy("works", "academy"), Landmark("works", "landmark"),
    Manufactory("works", "manufactory"), Customs("works", "customs"), Shrine("works", "shrine"), Moai("works", "moai"),
    Windmill("works", "windmill"), Ruin("works", "ruin"), Rubble("works", "rubble"),
    Barbarians("works", "barbarians"), Bridge("works", "bridge"), Ice0("works", "ice0"), Ice1("works", "ice1"),

    Fuji("wonders", "fuji"), Kilimanjaro("wonders", "kilimanjaro"), Krakatoa("wonders", "krakatoa"), Gibraltar("wonders", "gibraltar"),
    Potosi("wonders", "potosi"), Kailash("wonders", "kailash"), Sinai("wonders", "sinai"), SriPada("wonders", "sri_pada"),
    Uluru("wonders", "uluru"), GrandMesa("wonders", "grand_mesa"), Crater("wonders", "crater"), Geyser("wonders", "geyser"),
    ElDorado("wonders", "el_dorado"), Solomon("wonders", "solomon"), Fountain("wonders", "fountain");

    /** Not worth a shadow from far away */
    val small get() = this in Bush..Rock1
    /** What units standing there hide */
    val yields get() = this <= Rock1
    val isWonder get() = this >= Fuji

    companion object {
        fun of(wonder: Wonder) = valueOf(wonder.name)
    }
}
