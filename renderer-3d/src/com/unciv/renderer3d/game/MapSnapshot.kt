package com.unciv.renderer3d.game

import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.MapShape
import com.unciv.logic.map.TileMap
import com.unciv.logic.map.tile.RoadStatus
import com.unciv.models.ruleset.tech.Era
import com.unciv.models.ruleset.tile.Terrain
import com.unciv.models.ruleset.tile.TerrainType
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.Culture
import com.unciv.renderer3d.map.Feature
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Improvement
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.RenderTile
import com.unciv.renderer3d.map.Resource
import com.unciv.renderer3d.map.Road
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.map.Wonder
import com.unciv.renderer3d.map.WorldWonder
import com.unciv.renderer3d.map.normalizeWrapped
import com.unciv.view.CivView
import com.unciv.view.ForeignCityView
import com.unciv.view.TileView
import com.unciv.view.getBaseTerrain
import com.unciv.view.isHill

/**
 * What one civilization knew of the map at one point in time.
 *
 * Immutable and free of references to the game, so it can be used by other threads and be kept while the game moves on.
 */
class MapSnapshot(tiles: Map<HexCoord, RenderTile>, override val wrapColumns: Int) : RenderMap {
    private val minColumn: Int
    private val minRow: Int
    private val columns: Int
    /** Meshing looks up tiles millions of times, so they are in a dense array covering the explored area */
    private val grid: Array<RenderTile?>

    /** In the coordinates given by [normalizeWrapped], which may differ from those of the actual tile at the edge of a wrapping map */
    override val explored: Collection<HexCoord>

    init {
        val normalized = tiles.mapKeys { normalizeWrapped(it.key.x, it.key.y, wrapColumns) }
        explored = normalized.keys.toList()
        minColumn = explored.minOfOrNull { HexGeometry.column(it.x, it.y) } ?: 0
        minRow = explored.minOfOrNull { HexGeometry.row(it.x, it.y) } ?: 0
        columns = (explored.maxOfOrNull { HexGeometry.column(it.x, it.y) } ?: -1) - minColumn + 1
        val rows = (explored.maxOfOrNull { HexGeometry.row(it.x, it.y) } ?: -1) - minRow + 1
        grid = arrayOfNulls(columns * rows)
        for ((hex, tile) in normalized) grid[index(HexGeometry.column(hex.x, hex.y), HexGeometry.row(hex.x, hex.y))] = tile
    }

    private fun index(column: Int, row: Int) = (row - minRow) * columns + column - minColumn

    override fun get(hexX: Int, hexY: Int): RenderTile? {
        var column = HexGeometry.column(hexX, hexY)
        // Wrapping does not change the row, see normalizeWrapped
        if (wrapColumns > 0) column = Math.floorMod(column + wrapColumns / 2, wrapColumns) - wrapColumns / 2
        if (column < minColumn || column >= minColumn + columns) return null
        val index = index(column, HexGeometry.row(hexX, hexY))
        return if (index in grid.indices) grid[index] else null
    }

    fun hasSameContent(other: MapSnapshot) = wrapColumns == other.wrapColumns && minColumn == other.minColumn && minRow == other.minRow
        && columns == other.columns && grid.contentEquals(other.grid)

    companion object {
        val EMPTY = MapSnapshot(emptyMap(), 0)
        private const val FALLOUT = "Fallout"

        /** The only place where game data enters the renderer. Applies the same rules for what may be seen as the 2D map, see TileGroup.update. */
        fun of(tileMap: TileMap, civView: CivView): MapSnapshot {
            val tileMapView = civView.gameView.tileMapView
            val wrapColumns = getWrapColumns(tileMap)
            val tiles = HashMap<HexCoord, RenderTile>()
            for (tile in tileMap.values) {
                val tileView = tileMapView.getTile(tile)
                if (!isKnown(tileView, civView)) continue
                tiles[tileView.position()] = convert(tileView, civView, wrapColumns)
            }
            return MapSnapshot(tiles, wrapColumns)
        }

        private fun getWrapColumns(tileMap: TileMap): Int {
            val parameters = tileMap.mapParameters
            return when {
                !parameters.worldWrap -> 0
                parameters.shape == MapShape.rectangular -> parameters.mapSize.width / 2 * 2
                else -> parameters.mapSize.radius * 2
            }
        }

        private fun isKnown(tileView: TileView, civView: CivView) = tileView.isForceVisible() || civView.hasExplored(tileView)

        private fun convert(tileView: TileView, civView: CivView, wrapColumns: Int): RenderTile {
            val base = tileView.getBaseTerrain()
            val wonder = Wonder.of(tileView.naturalWonder)
            val feature = getFeature(tileView)
            // Has a shape of its own, whatever the terrain counts as
            val isLevel = wonder != null || feature == Feature.Lake
            val showImprovements = UncivGame.Current.settings.showPixelImprovements
            return RenderTile(
                biome = when {
                    wonder != null && wonder.inWater -> Biome.Coast
                    base.isMountain || isLevel -> getSurroundingBiome(tileView, civView)
                    else -> getBiome(base)
                },
                relief = when {
                    isLevel -> Relief.Flat
                    base.isMountain -> Relief.Mountain
                    tileView.isHill() -> Relief.Hill
                    else -> Relief.Flat
                },
                vegetation = when {
                    Constants.jungle in tileView.terrainFeatures -> Vegetation.Jungle
                    Constants.forest in tileView.terrainFeatures -> Vegetation.Forest
                    else -> Vegetation.None
                },
                hasBottomRightRiver = tileView.hasBottomRightRiver,
                hasBottomRiver = tileView.hasBottomRiver,
                hasBottomLeftRiver = tileView.hasBottomLeftRiver,
                visible = tileView.isForceVisible() || civView.canSeeTile(tileView) || civView.isSpectator(),
                city = if (tileView.isCityCenter()) tileView.getCity()?.let(::getCityLook) else null,
                feature = feature,
                improvement = if (showImprovements) Improvement.of(tileView.getShownImprovement()) else null,
                pillaged = showImprovements && tileView.improvementIsPillaged,
                wonder = wonder,
                fallout = FALLOUT in tileView.terrainFeatures,
                resource = Resource.of(tileView.getViewableResource(civView)?.name),
                roads = getRoads(tileView, civView, wrapColumns)
            )
        }

        /** Population, defense and era are shown to everybody who knows of a city, whether or not it is in sight - see CityButton and TileSetStrings.
         *  So are its wonders, in WonderOverviewTab. */
        private fun getCityLook(city: ForeignCityView) = CityLook(CityLook.sizeOf(city.getPopulationCount()), getStyle(city.owningCiv().getEra()), city.hasWalls(),
            city.getBuiltWonders().mapNotNull { WorldWonder.of(it) }.distinct().sorted(), getCulture(city.owningCiv().getStyleOrCivName()))

        /** By nation, or what mods declare it to be similar to */
        private fun getCulture(style: String): Culture = cultures.entries.firstOrNull { style in it.value }?.key ?: Culture.Western
        private val cultures = mapOf(
            Culture.Asian to setOf("China", "Japan", "Korea", "Mongolia", "Siam", "The Huns", "Vietnam", "Tibet", "Kathmandu", "Lhasa", "Hanoi", "Singapore", "Hong Kong", "Manila", "Kuala Lumpur", "Almaty", "Colombo"),
            Culture.Eastern to setOf("Babylon", "Egypt", "Arabia", "India", "The Ottomans", "Persia", "Songhai", "Carthage", "Ethiopia", "Assyria", "Morocco", "Akkad", "Kabul", "Mogadishu", "Mombasa", "Zanzibar",
                "Ur", "Sidon", "Tyre", "Jerusalem", "Samarkand", "Marrakech"),
            Culture.American to setOf("Aztecs", "Inca", "The Maya", "La Venta", "Cahokia"),
            Culture.Village to setOf("Iroquois", "Polynesia", "Shoshone", "Zulu", "M'Banza-Kongo"))

        private fun getStyle(era: Era): CityStyle = cityStyles[era.name] ?: when (era.eraNumber) { // Eras of mods, most of which start with those we know
            in 0..5 -> CityStyle.values()[era.eraNumber]
            6 -> CityStyle.Modern
            else -> if (era.eraNumber < 0) CityStyle.Ancient else CityStyle.Future
        }
        private val cityStyles = mapOf("Ancient era" to CityStyle.Ancient, "Classical era" to CityStyle.Classical, "Medieval era" to CityStyle.Medieval,
            "Renaissance era" to CityStyle.Renaissance, "Industrial era" to CityStyle.Industrial, "Modern era" to CityStyle.Modern, "Atomic era" to CityStyle.Modern,
            "Information era" to CityStyle.Future, "Future era" to CityStyle.Future)

        private fun getFeature(tileView: TileView): Feature {
            if (tileView.naturalWonder == Wonder.Fountain.title) return Feature.Spring
            return features.firstOrNull { it.title == tileView.naturalWonder || it.title in tileView.terrainFeatures } ?: Feature.None
        }
        private val features = Feature.values().filter { it.title != null }

        /** Same rules as TileLayerFeatures: where neither end is in sight there may be a road we do not know of, so none is shown */
        private fun getRoads(tileView: TileView, civView: CivView, wrapColumns: Int): Int {
            if (tileView.roadStatus == RoadStatus.None) return 0
            val canSee = civView.canSeeTile(tileView)
            val neighbors = tileView.getNeighbors().filter { it.roadStatus != RoadStatus.None && isKnown(it, civView) && (canSee || civView.canSeeTile(it)) }
                .associateBy { it.position().run { normalizeWrapped(x, y, wrapColumns) } }
            val position = tileView.position()
            return RenderTile.packRoads { i ->
                val other = neighbors[normalizeWrapped(position.x + HexGeometry.neighborX[i], position.y + HexGeometry.neighborY[i], wrapColumns)]
                when {
                    other == null -> Road.None
                    tileView.roadStatus == RoadStatus.Road || other.roadStatus == RoadStatus.Road -> Road.Road
                    else -> Road.Railroad
                }
            }
        }

        /** Whether something from the rulesets has a 3D representation, which makes its 2D image obsolete */
        fun isShown(name: String) = Improvement.of(name) != null || Wonder.of(name) != null || features.any { it.title == name } || name == FALLOUT

        private fun getBiome(terrain: Terrain): Biome = when {
            terrain.type == TerrainType.Water -> if (terrain.isFreshwater) Biome.Lake else if (terrain.isCoast) Biome.Coast else Biome.Ocean
            else -> landBiomes[terrain.name] ?: getMostSimilarBiome(terrain)
        }

        private val landBiomes = mapOf(Constants.grassland to Biome.Grass, Constants.plains to Biome.Plains, Constants.desert to Biome.Desert,
            Constants.tundra to Biome.Tundra, Constants.snow to Biome.Snow)

        /** For terrains from mods */
        private fun getMostSimilarBiome(terrain: Terrain): Biome {
            val rgb = terrain.RGB ?: return Biome.Grass
            // Colors as in our base rulesets
            return listOf(Biome.Grass to intArrayOf(0, 163, 0), Biome.Plains to intArrayOf(153, 180, 51), Biome.Desert to intArrayOf(230, 172, 0),
                Biome.Tundra to intArrayOf(124, 62, 57), Biome.Snow to intArrayOf(230, 238, 255))
                .minByOrNull { (_, color) -> color.indices.sumOf { (rgb[it] - color[it]) * (rgb[it] - color[it]) } }!!.first
        }

        /** Mountains are a base terrain, so what's at their foot has to come from their surroundings - only known ones, of course */
        private fun getSurroundingBiome(tileView: TileView, civView: CivView): Biome =
            tileView.getNeighbors().filter { isKnown(it, civView) }.map { it.getBaseTerrain() }
                .filter { it.type == TerrainType.Land && !it.isMountain }.map { getBiome(it) }
                .groupingBy { it }.eachCount().entries
                .minWithOrNull(compareBy({ -it.value }, { it.key }))?.key ?: Biome.Grass
    }
}
