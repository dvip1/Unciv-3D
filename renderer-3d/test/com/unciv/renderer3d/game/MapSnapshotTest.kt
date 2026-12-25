package com.unciv.renderer3d.game

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Files
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.logic.GameInfo
import com.unciv.logic.GameStarter
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.MapShape
import com.unciv.logic.map.MapSize
import com.unciv.logic.map.tile.RoadStatus
import com.unciv.logic.map.tile.Tile
import com.unciv.models.metadata.GameParameters
import com.unciv.models.metadata.GameSettings
import com.unciv.models.metadata.GameSetupInfo
import com.unciv.models.metadata.Player
import com.unciv.models.ruleset.RulesetCache
import com.unciv.models.ruleset.tile.TerrainType
import com.unciv.renderer3d.map.Biome
import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.Culture
import com.unciv.renderer3d.map.Resource
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.Improvement
import com.unciv.renderer3d.map.Relief
import com.unciv.renderer3d.map.Road
import com.unciv.renderer3d.map.Vegetation
import com.unciv.renderer3d.map.WorldWonder
import com.unciv.renderer3d.terrain.ChunkData
import com.unciv.renderer3d.terrain.ChunkKey
import com.unciv.renderer3d.map.normalizeWrapped
import com.unciv.renderer3d.render.ModelLibrary
import com.unciv.renderer3d.terrain.ChunkMesher
import com.unciv.renderer3d.terrain.PropType
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses real games, as the point is to get along with these */
class MapSnapshotTest {
    private val GameInfo.player get() = getCivilization("Rome")
    private fun GameInfo.snapshot() = MapSnapshot.of(tileMap, GameView(this, player).civView)

    private fun createGame(mapSize: MapSize = MapSize(9), mapShape: String = MapShape.hexagonal, wrap: Boolean = true): GameInfo {
        Gdx.files = Lwjgl3Files()
        UncivGame.Current = UncivGame()
        UncivGame.Current.settings = GameSettings()
        if (RulesetCache.isEmpty()) RulesetCache.loadRulesets(noMods = true)
        return GameStarter.startNewGame(GameSetupInfo(GameParameters().apply {
            players = arrayListOf(Player("Rome", PlayerType.Human), Player("Greece", PlayerType.AI))
            numberOfCityStates = 0
        }).apply {
            mapParameters.mapSize = mapSize
            mapParameters.shape = mapShape
            mapParameters.worldWrap = wrap
            mapParameters.seed = 5
        }).also { UncivGame.Current.gameInfo = it }
    }

    private fun GameInfo.exploreAll() = tileMap.values.forEach { it.setExplored(player, true) }

    private fun Tile.setTerrain(terrain: String, vararg features: String) {
        naturalWonder = null
        baseTerrain = terrain
        setTerrainFeatures(features.toList())
        setTerrainTransients()
    }

    private fun MapSnapshot.get(tile: Tile) = get(tile.position.x, tile.position.y)

    @Test
    fun `only explored tiles are known`() {
        val game = createGame()
        val snapshot = game.snapshot()
        val explored = game.tileMap.values.count { it.isExplored(game.player) }
        assertTrue(explored in 1 until game.tileMap.values.size)
        assertEquals(explored, snapshot.explored.size)
        for (tile in game.tileMap.values)
            assertEquals("$tile", tile.isExplored(game.player), snapshot.get(tile) != null)
        assertNull(snapshot.get(100, 0))
        assertNull(snapshot.get(0, -100))
    }

    @Test
    fun `what happens on unexplored tiles makes no difference`() {
        val game = createGame()
        // Next to a mountain, as those depend on their neighbors
        val explored = game.tileMap.values.first { tile -> tile.isExplored(game.player) && tile.neighbors.any { !it.isExplored(game.player) } }
        explored.setTerrain(Constants.mountain)
        val before = game.snapshot()
        for (tile in game.tileMap.values) if (!tile.isExplored(game.player)) {
            tile.setTerrain(Constants.snow, Constants.forest)
            tile.hasBottomRiver = true
        }
        val after = game.snapshot()
        assertTrue(before.hasSameContent(after))
        assertEquals(ChunkHashes(before).chunks, ChunkHashes(after).chunks)
    }

    @Test
    fun `visibility follows the viewing civ`() {
        val game = createGame()
        game.exploreAll()
        val snapshot = game.snapshot()
        for (tile in game.tileMap.values) assertEquals(tile in game.player.viewableTiles, snapshot.get(tile)!!.visible)
        val otherView = MapSnapshot.of(game.tileMap, GameView(game, game.getCivilization("Greece")).civView)
        assertTrue(otherView.explored.size < snapshot.explored.size)
    }

    @Test
    fun `terrain is converted`() {
        val game = createGame()
        game.exploreAll()
        val tile = game.tileMap[0, 0]
        fun convert(terrain: String, vararg features: String) = tile.setTerrain(terrain, *features).let { game.snapshot().get(0, 0)!! }
        assertEquals(Biome.Tundra, convert(Constants.tundra).biome)
        assertEquals(Biome.Coast, convert(Constants.coast).biome)
        assertEquals(Biome.Ocean, convert(Constants.ocean).biome)
        assertEquals(Biome.Lake, convert("Lakes").biome)
        assertEquals(Relief.Flat, convert(Constants.plains).relief)
        convert(Constants.plains, Constants.hill, Constants.jungle).let {
            assertEquals(Biome.Plains, it.biome)
            assertEquals(Relief.Hill, it.relief)
            assertEquals(Vegetation.Jungle, it.vegetation)
        }
        assertEquals(Vegetation.Forest, convert(Constants.grassland, Constants.forest).vegetation)

        for (neighbor in tile.neighbors) neighbor.setTerrain(Constants.desert)
        convert(Constants.mountain).let {
            assertEquals(Biome.Desert, it.biome)
            assertEquals(Relief.Mountain, it.relief)
        }
    }

    @Test
    fun `everything in the base rulesets that needs a model has one`() {
        createGame()
        val withoutModel = setOf("City center", "Road", "Railroad", "Repair", "Cancel improvement order")
        val handledElsewhere = setOf(Constants.hill, Constants.forest, Constants.jungle, Constants.river)
        for (ruleset in RulesetCache.values) {
            val improvements = ruleset.tileImprovements.keys.filter { !it.startsWith(Constants.remove) }
            val terrains = ruleset.terrains.values.filter { it.type == TerrainType.NaturalWonder || it.type == TerrainType.TerrainFeature }.map { it.name }
            assertEquals(emptyList<String>(), (improvements + terrains).filter { it !in withoutModel && it !in handledElsewhere && !MapSnapshot.isShown(it) })
        }
        for (type in PropType.values()) assertNotNull("$type", ModelLibrary.get(type.file, type.model, 0))
    }

    @Test
    fun `cities look like what is known about them`() {
        val game = createGame()
        game.exploreAll()
        val greece = game.getCivilization("Greece")
        val tile = game.tileMap.values.first { it !in game.player.viewableTiles && it.isLand && !it.isImpassible() && it.getOwner() == null }
        val city = greece.addCity(tile.position)
        fun look() = game.snapshot().get(tile)!!.city
        val before = game.snapshot()
        assertEquals(CityLook(1, CityStyle.Ancient, false), look())
        city.population.addPopulation(9)
        assertEquals(3, look()!!.size)
        city.cityConstructions.addBuilding("Walls")
        assertEquals(CityLook(3, CityStyle.Ancient, true), look())
        greece.tech.addTechnology("Theology")
        assertEquals(CityStyle.Medieval, look()!!.style)
        assertFalse(ChunkHashes(before).chunks == ChunkHashes(game.snapshot()).chunks)
        val withoutWonders = game.snapshot()
        for (building in listOf("The Pyramids", "National College", "Library")) city.cityConstructions.addBuilding(building)
        assertEquals(listOf(WorldWonder.Pyramids), look()!!.wonders) // The others are nobody else's business
        assertFalse(ChunkHashes(withoutWonders).chunks == ChunkHashes(game.snapshot()).chunks)
        tile.setExplored(game.player, false)
        assertNull(game.snapshot().get(tile))
    }

    @Test
    fun `world wonders have the names of the rulesets`() {
        val names = RulesetCache.values.flatMap { it.buildings.keys }.toSet()
        assertEquals(emptyList<String>(), WorldWonder.values().map { it.title }.filter { it !in names })
    }

    @Test
    fun `resources are only shown to those who can see them`() {
        val game = createGame()
        game.exploreAll()
        val tile = game.tileMap.values.first { it.isLand && !it.isCityCenter() }
        tile.setTerrain(Constants.plains)
        fun shown(resource: String): Resource? {
            tile.setTileResource(resource)
            tile.setTerrainTransients()
            return game.snapshot().get(tile)!!.resource
        }
        assertEquals(Resource.Cattle, shown("Cattle"))
        val without = game.snapshot().apply { assertNull(shown("Uranium")) }
        // Nor may its hash or mesh tell that there is something
        val hidden = game.snapshot()
        tile.setTileResource(null as String?)
        tile.setTerrainTransients()
        val nothing = game.snapshot()
        assertEquals(ChunkHashes(nothing).chunks, ChunkHashes(hidden).chunks)
        assertFalse(ChunkHashes(without).chunks == ChunkHashes(nothing).chunks)
        assertTrue(hidden.hasSameContent(nothing))
        for (name in game.ruleset.tileResources.getValue("Uranium").revealedBy?.let { listOf(it) } ?: emptyList()) game.player.tech.addTechnology(name)
        assertEquals(Resource.Uranium, shown("Uranium"))
        val names = RulesetCache.values.flatMap { it.tileResources.values }.filter { it.name != "Jewelry" && it.name != "Porcelain" }.map { it.name }.toSet()
        assertEquals(emptyList<String>(), names.filter { Resource.of(it) == null })
    }

    @Test
    fun `cities are built in the style of their nation`() {
        val game = createGame()
        game.exploreAll()
        val greece = game.getCivilization("Greece")
        val tile = game.tileMap.values.first { it.isLand && !it.isImpassible() && it.getOwner() == null }
        greece.addCity(tile.position)
        fun culture() = game.snapshot().get(tile)!!.city!!.culture
        assertEquals(Culture.Western, culture())
        val nations = game.ruleset.nations
        for ((name, expected) in listOf("Japan" to Culture.Asian, "Egypt" to Culture.Eastern, "The Maya" to Culture.American, "Iroquois" to Culture.Village)) {
            greece.setNation(nations.getValue(name))
            assertEquals(expected, culture())
        }
    }

    @Test
    fun `improvements are shown as last seen`() {
        val game = createGame()
        game.exploreAll()
        val hidden = game.tileMap.values.first { it !in game.player.viewableTiles && it.isLand }
        val visible = game.tileMap.values.first { it in game.player.viewableTiles && it.isLand && !it.isCityCenter() }
        for (tile in listOf(hidden, visible)) {
            game.player.setLastSeenImprovement(tile.position, null)
            tile.setImprovement("Fort")
        }
        game.player.setLastSeenImprovement(hidden.position, null)
        game.player.setLastSeenImprovement(visible.position, "Fort")
        val snapshot = game.snapshot()
        assertNull(snapshot.get(hidden)!!.improvement)
        assertEquals(Improvement.Fort, snapshot.get(visible)!!.improvement)
        UncivGame.Current.settings.showPixelImprovements = false
        assertNull(game.snapshot().get(visible)!!.improvement)
    }

    @Test
    fun `roads connect to the right neighbors, but not out of sight`() {
        val game = createGame()
        game.exploreAll()
        val viewable = game.player.viewableTiles
        val hidden = game.tileMap.values.first { tile -> tile !in viewable && tile.neighbors.count() == 6 && tile.neighbors.none { it in viewable } }
        // Includes tiles at the seam of the map
        val visible = game.tileMap.values.first { tile -> tile in viewable && tile.neighbors.count() == 6 }
        val seam = game.tileMap.values.first { tile -> kotlin.math.abs(tile.position.x - tile.position.y) == 9 && tile.neighbors.count() == 6 }
        for (tile in listOf(hidden, visible, seam)) {
            tile.roadStatus = RoadStatus.Railroad
            for (neighbor in tile.neighbors) {
                // Only roads where BOTH endpoints are visible connect; a fogged neighbor never leaks a road edge
                game.player.viewableTiles = if (tile == hidden) viewable else viewable + tile + neighbor
                neighbor.roadStatus = RoadStatus.Road
                val snapshot = game.snapshot()
                val roads = snapshot.get(tile)!!
                val directions = (0 until 6).filter { roads.roadTo(it) != Road.None }
                if (tile == hidden) assertEquals(0, roads.roads)
                else {
                    assertEquals(1, directions.size)
                    assertEquals(Road.Road, roads.roadTo(directions[0]))
                    val towards = HexCoord.of(tile.position.x + HexGeometry.neighborX[directions[0]], tile.position.y + HexGeometry.neighborY[directions[0]])
                    // The neighbor agrees
                    assertEquals(normalizeWrapped(neighbor.position.x, neighbor.position.y, snapshot.wrapColumns), normalizeWrapped(towards.x, towards.y, snapshot.wrapColumns))
                    assertEquals(Road.Road, snapshot.get(neighbor)!!.roadTo((directions[0] + 3) % 6))
                }
                neighbor.roadStatus = RoadStatus.None
            }
            tile.roadStatus = RoadStatus.None
        }
        // Verify a road on an unseen neighbor does NOT leak into a visible tile
        game.player.viewableTiles = setOf(visible)
        visible.roadStatus = RoadStatus.Road
        val unseenNeighbor = visible.neighbors.first()
        unseenNeighbor.roadStatus = RoadStatus.Road
        assertEquals(0, game.snapshot().get(visible)!!.roads)
        visible.roadStatus = RoadStatus.None
        unseenNeighbor.roadStatus = RoadStatus.None
    }

    @Test
    fun `hidden pillaging and unseen AI improvements do not leak through fog`() {
        val game = createGame()
        game.exploreAll()
        val hidden = game.tileMap.values.first { it !in game.player.viewableTiles && it.isLand && !it.isCityCenter() }
        hidden.setTerrain(Constants.plains)
        hidden.improvement = "Farm"
        hidden.improvementIsPillaged = false
        game.player.setLastSeenImprovement(hidden.position, "Farm")

        val before = game.snapshot()
        hidden.improvementIsPillaged = true
        val afterPillage = game.snapshot()
        assertFalse(afterPillage.get(hidden)!!.pillaged)
        assertTrue(before.hasSameContent(afterPillage))
        assertEquals(ChunkHashes(before).chunks, ChunkHashes(afterPillage).chunks)

        // Spectator-selected AI viewer must remember its last-seen improvement (e.g. Farm) even if replaced & pillaged in fog
        val greece = game.getCivilization("Greece")
        val hiddenForGreece = game.tileMap.values.first { it !in greece.viewableTiles && it.isLand && !it.isCityCenter() }
        hiddenForGreece.setExplored(greece, true)
        hiddenForGreece.setTerrain(Constants.plains)
        hiddenForGreece.improvement = "Farm"
        hiddenForGreece.improvementIsPillaged = false
        greece.setLastSeenImprovement(hiddenForGreece.position, "Farm")
        val greeceBefore = MapSnapshot.of(game.tileMap, GameView(game, greece).civView)
        assertEquals(Improvement.Farm, greeceBefore.get(hiddenForGreece)!!.improvement)

        hiddenForGreece.improvement = "Fort"
        hiddenForGreece.improvementIsPillaged = true
        val greeceAfter = MapSnapshot.of(game.tileMap, GameView(game, greece).civView)
        assertEquals(Improvement.Farm, greeceAfter.get(hiddenForGreece)!!.improvement)
        assertFalse(greeceAfter.get(hiddenForGreece)!!.pillaged)
        assertTrue(greeceBefore.hasSameContent(greeceAfter))
    }

    @Test
    fun `rivers are on the right edges`() {
        val game = createGame()
        game.exploreAll()
        for (tile in game.tileMap.values) {
            tile.hasBottomLeftRiver = false
            tile.hasBottomRiver = false
            tile.hasBottomRightRiver = false
        }
        val center = game.tileMap[0, 0]
        for (neighbor in center.neighbors) {
            center.setConnectedByRiver(neighbor, true)
            val snapshot = game.snapshot()
            val withRiver = snapshot.explored.flatMap { hex ->
                val tile = snapshot.get(hex.x, hex.y)!!
                val (x, y) = HexGeometry.centerX(hex) to HexGeometry.centerY(hex)
                // The middles of the three edges, y points north
                listOfNotNull(
                    if (tile.hasBottomLeftRiver) x - 0.75f to y - HexGeometry.SQRT3 / 4 else null,
                    if (tile.hasBottomRiver) x to y - HexGeometry.SQRT3 / 2 else null,
                    if (tile.hasBottomRightRiver) x + 0.75f to y - HexGeometry.SQRT3 / 4 else null)
            }.single()
            assertEquals(HexGeometry.centerX(neighbor.position) / 2, withRiver.first, 0.01f)
            assertEquals(HexGeometry.centerY(neighbor.position) / 2, withRiver.second, 0.01f)
            center.setConnectedByRiver(neighbor, false)
        }
    }

    @Test
    fun `wrapping agrees with the game`() {
        for ((size, shape) in listOf(MapSize(9) to MapShape.hexagonal, MapSize(20, 12) to MapShape.rectangular, MapSize(21, 13) to MapShape.rectangular)) {
            val game = createGame(size, shape)
            game.exploreAll()
            // Something to tell tiles apart by
            game.tileMap.values.forEachIndexed { index, tile -> tile.setTerrain(biomes.keys.elementAt(index * 7 / 3 % 5)) }
            val snapshot = game.snapshot()
            assertTrue(snapshot.wrapColumns > 0)
            assertEquals(game.tileMap.values.size, snapshot.explored.size)
            for (tile in game.tileMap.values) for (i in 0 until 6) {
                val x = tile.position.x + HexGeometry.neighborX[i]
                val y = tile.position.y + HexGeometry.neighborY[i]
                val expected = game.tileMap.getIfTileExistsOrNull(x, y)
                assertEquals("$shape $x,$y", expected?.let { biomes[it.baseTerrain] }, snapshot.get(x, y)?.biome)
            }
            // What picking returns must lead back to the tile
            for (hex in snapshot.explored)
                assertEquals(biomes[game.tileMap.getIfTileExistsOrNull(hex.x, hex.y)!!.baseTerrain], snapshot.get(hex.x, hex.y)!!.biome)
        }
    }

    private val biomes = mapOf(Constants.grassland to Biome.Grass, Constants.plains to Biome.Plains, Constants.desert to Biome.Desert,
        Constants.tundra to Biome.Tundra, Constants.snow to Biome.Snow)

    @Test
    fun `maps that don't wrap have edges`() {
        val game = createGame(wrap = false)
        game.exploreAll()
        val snapshot = game.snapshot()
        assertEquals(0, snapshot.wrapColumns)
        assertNotNull(snapshot.get(9, 0))
        assertNull(snapshot.get(10, 0))
    }

    @Test
    fun `nothing changes when the game is cloned`() {
        val game = createGame()
        val clone = game.clone().apply { setTransients() }
        val before = game.snapshot()
        val after = clone.snapshot()
        assertTrue(before.hasSameContent(after))
        assertEquals(ChunkHashes(before).chunks, ChunkHashes(after).chunks)
        assertEquals(ChunkHashes(before).parchment, ChunkHashes(after).parchment)
    }

    private fun build(snapshot: MapSnapshot): Map<ChunkKey, ChunkData> {
        val mesher = ChunkMesher(snapshot)
        return mesher.chunks().mapValues { mesher.build(it.value) }
    }

    private fun ChunkData.isSameAs(other: ChunkData) = terrainVertices.contentEquals(other.terrainVertices)
        && terrainIndices.contentEquals(other.terrainIndices) && waterVertices.contentEquals(other.waterVertices)
        && waterIndices.contentEquals(other.waterIndices) && props.keys == other.props.keys
        && props.all { it.value.contentEquals(other.props.getValue(it.key)) } && decals.keys == other.decals.keys
        && decals.all { it.value.vertices.contentEquals(other.decals.getValue(it.key).vertices) && it.value.indices.contentEquals(other.decals.getValue(it.key).indices) }

    /** The most important property: whatever differs has to be detected */
    @Test
    fun `chunks with the same hash have the same mesh`() {
        val game = createGame(MapSize(12))
        val random = kotlin.random.Random(3)
        // About half of the map
        for (tile in game.tileMap.values) if (tile.position.x + tile.position.y > 0 || random.nextInt(5) == 0) tile.setExplored(game.player, true)

        var snapshot = game.snapshot()
        var hashes = ChunkHashes(snapshot).chunks
        var meshes = build(snapshot)
        assertEquals(meshes.keys, hashes.keys)
        var unchanged = 0
        val changes = listOf<(Tile) -> Unit>(
            { it.setExplored(game.player, !it.isExplored(game.player)) },
            { it.setTerrain(Constants.ocean) },
            { it.setTerrain(Constants.mountain) },
            { it.setTerrain(Constants.grassland, Constants.hill, Constants.forest) },
            { it.hasBottomRiver = !it.hasBottomRiver },
            { it.hasBottomLeftRiver = !it.hasBottomLeftRiver },
            { it.setTerrain(Constants.desert, "Oasis") },
            { it.setTerrain(Constants.grassland, "Marsh") },
            { tile -> tile.setTerrain(Constants.plains); tile.improvement = "Farm"; game.player.setLastSeenImprovement(tile.position, "Farm") },
            { it.improvementIsPillaged = !it.improvementIsPillaged },
            { tile -> tile.roadStatus = RoadStatus.Road; tile.neighbors.forEach { it.roadStatus = RoadStatus.Road } },
            { it.setTerrain(Constants.mountain); it.naturalWonder = "Mount Fuji" },
            { it.setTerrain(Constants.plains, "Fallout") },
            { it.setTerrain(Constants.grassland); it.improvement = null; it.setTileResource("Cattle"); it.setTerrainTransients() }
        )
        repeat(36) { round ->
            changes[round % changes.size](game.tileMap.values.random(random))
            val newSnapshot = game.snapshot()
            val newHashes = ChunkHashes(newSnapshot).chunks
            val newMeshes = build(newSnapshot)
            assertEquals(newMeshes.keys, newHashes.keys)
            for ((key, hash) in newHashes) if (hashes[key] == hash) {
                unchanged++
                assertTrue("Undetected change of $key in round $round", newMeshes.getValue(key).isSameAs(meshes.getValue(key)))
            }
            snapshot = newSnapshot
            hashes = newHashes
            meshes = newMeshes
        }
        assertTrue("Only $unchanged of ${hashes.size * 36} did not need to be rebuilt", unchanged > hashes.size * 36 / 2)
    }

    @Test
    fun `exploring a tile only affects its surroundings`() {
        val game = createGame(MapSize(30))
        for (tile in game.tileMap.values) {
            tile.hasBottomLeftRiver = false
            tile.hasBottomRiver = false
            tile.hasBottomRightRiver = false
            tile.setExplored(game.player, tile.position != HexCoord.Zero)
        }
        val before = ChunkHashes(game.snapshot())
        game.tileMap[0, 0].setExplored(game.player, true)
        val after = ChunkHashes(game.snapshot())
        val changed = after.chunks.filter { before.chunks[it.key] != it.value }
        assertTrue("${changed.size}", changed.size in 1..4)
        assertTrue(after.chunks.size > 40)
        assertFalse(before.parchment == after.parchment)
    }
}
