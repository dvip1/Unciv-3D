// The world screen keeps most of what a player can do internal
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.unciv.renderer3d.dev

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.CountingGL30
import com.badlogic.gdx.graphics.GL30
import com.badlogic.gdx.math.Vector3
import com.unciv.UncivGame
import com.unciv.logic.GameStarter
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.map.MapShape
import com.unciv.logic.map.MapSize
import com.unciv.logic.map.tile.RoadStatus
import com.unciv.logic.map.tile.Tile
import com.unciv.models.metadata.GameParameters
import com.unciv.models.metadata.GameSetupInfo
import com.unciv.models.metadata.Player
import com.unciv.renderer3d.dev.GameHarness.capture
import com.unciv.renderer3d.dev.GameHarness.check
import com.unciv.renderer3d.dev.GameHarness.closePopups
import com.unciv.renderer3d.dev.GameHarness.map
import com.unciv.renderer3d.dev.GameHarness.onGL
import com.unciv.renderer3d.dev.GameHarness.settle
import com.unciv.renderer3d.dev.GameHarness.world
import com.unciv.renderer3d.game.MapSnapshot
import com.unciv.renderer3d.render.MapRenderer3D
import com.unciv.renderer3d.render.StrategyCamera
import com.unciv.renderer3d.terrain.ChunkMesher
import com.unciv.renderer3d.terrain.PropType
import com.unciv.ui.screens.worldscreen.worldmap.WorldMapRenderer3D
import java.util.TreeMap

/** A huge map with 8 civilizations, 40 cities and 200 units, for finding out what a frame costs besides drawing */
internal object LateGame {
    private val units = listOf("Infantry", "Tank", "Artillery", "Musketman", "Cavalry", "Cannon", "Longswordsman", "Knight", "Worker", "Pikeman", "Crossbowman", "Rifleman", "Great General", "Anti-Aircraft Gun", "Lancer", "Trebuchet")
    private val ships = listOf("Destroyer", "Ironclad", "Frigate", "Submarine", "Battleship", "Caravel")
    private val nations = listOf("Rome", "Greece", "Egypt", "China", "France", "Germany", "Persia", "Aztecs")
    /** From information back to classical */
    private val eras = listOf(6, 5, 4, 4, 3, 5, 2, 3)

    fun play(options: Map<String, String>) {
        val game = GameStarter.startNewGame(GameSetupInfo(GameParameters().apply {
            players = ArrayList(nations.mapIndexed { i, nation -> Player(nation, if (i == 0) PlayerType.Human else PlayerType.AI) })
            numberOfCityStates = 0
            noBarbarians = true
        }).apply {
            mapParameters.mapSize = MapSize(options["radius"]?.toInt() ?: 40)
            mapParameters.shape = MapShape.hexagonal
            mapParameters.worldWrap = true
            mapParameters.seed = options["seed"]?.toLong() ?: 7
        })
        GameHarness.load(game)
        closePopups()
        onGL { populate() }
        settle("late game", 300)
        closePopups()
        val cities = world.gameInfo.civilizations.sumOf { it.cities.size }
        val count = world.gameInfo.civilizations.sumOf { it.units.getCivUnits().count() }
        check("$cities cities and $count units on ${world.gameInfo.tileMap.values.size} tiles", cities >= 38 && count >= 190)
        val range = map.projection3D?.getScaleRange(world.stage.height)
        // Where it is most crowded
        val center = onGL { world.gameInfo.tileMap.values.maxByOrNull { tile -> tile.getTilesInDistance(5).sumOf { (if (it.isCityCenter()) 4 else 0) + it.getUnits().count().toInt() } }!! }
        for ((name, zoom) in listOf("near" to 0.75f, "middle" to 0.35f, "far" to 0f)) {
            onGL {
                if (range != null) map.zoom(range.start * Math.pow((range.endInclusive / range.start).toDouble(), zoom.toDouble()).toFloat())
                map.setCenterPosition(center.position, immediately = true, selectUnit = false)
                world.bottomUnitTable.selectUnit()
            }
            settle(name)
            capture("late-$name")
            measure(name)
        }
        System.gc()
        println("HARNESS ${Runtime.getRuntime().run { totalMemory() - freeMemory() } shr 20} MB of heap in use, ${chunkCount()} chunks")
        measureTurn()
        measureMeshing()
    }

    private fun chunkCount() = onGL { WorldMapRenderer3D.getIfEnabled()?.read("renderer")?.read("chunks")?.let { (it as Collection<*>).size } }
    private fun Any.read(field: String) = javaClass.getDeclaredField(field).apply { isAccessible = true }.get(this)!!

    private fun populate() {
        val gameInfo = world.gameInfo
        val tileMap = gameInfo.tileMap
        val taken = ArrayList<Tile>()
        val major = gameInfo.civilizations.filter { it.isMajorCiv }
        val techs = gameInfo.ruleset.technologies.values
        for ((i, civ) in major.withIndex())
            for (tech in techs) if (gameInfo.ruleset.eras[tech.era()]!!.eraNumber <= eras[i] && !civ.tech.isResearched(tech.name)) civ.tech.addTechnology(tech.name, false)
        for (civ in major) {
            val start = civ.units.getCivUnits().first().getTile()
            // Neighbors of what is there already, so civilizations meet
            for (tile in start.getTilesInDistance(16).filter { it.isLand && !it.isImpassible() && it.naturalWonder == null }) {
                if (civ.cities.size == 5) break
                if (taken.any { it.aerialDistanceTo(tile) < 4 } || tile.getOwner() != null) continue
                val city = civ.addCity(tile.position)
                taken += tile
                city.population.setPopulation(4 + civ.cities.size * 5)
                for (building in listOf("Walls", "Monument")) if (!city.cityConstructions.isBuilt(building)) city.cityConstructions.addBuilding(building)
                for (near in tile.getTilesInDistance(3)) if (near.getOwner() == null && near.aerialDistanceTo(tile) <= 2 + civ.cities.size % 2) city.expansion.takeOwnership(near)
                for (near in tile.getTilesInDistance(3)) if (near.getCity() == city && !near.isCityCenter() && near.isLand && !near.isImpassible()) {
                    val i = near.position.x * 7 + near.position.y * 3
                    if (i % 3 == 0) near.roadStatus = if (i % 2 == 0) RoadStatus.Railroad else RoadStatus.Road
                    if (i % 4 != 0) near.improvement = if (near.isHill()) "Mine" else if ("Forest" in near.terrainFeatures) "Lumber mill" else if (i % 2 == 0) "Farm" else "Trading post"
                }
            }
            var n = 0
            for (city in civ.cities) for (k in 0 until 6) {
                if (civ.units.getCivUnits().count() >= 26) break
                val name = units[(n++ * 5 + civ.civName.length) % units.size]
                civ.units.placeUnitNearTile(city.getCenterTile().neighbors.elementAt(k % city.getCenterTile().neighbors.count()).position, name)
            }
            civ.cities.firstNotNullOfOrNull { city -> city.getTiles().firstOrNull { it.isWater } }?.let { water -> for (ship in ships.take(3)) civ.units.placeUnitNearTile(water.position, ship) }
        }
        val civ = world.viewingCiv
        for (tile in tileMap.values) { tile.setExplored(civ, true); civ.setLastSeenImprovement(tile.position, tile.improvement) }
        for (other in major) if (other != civ && !civ.knows(other)) civ.diplomacyFunctions.makeCivilizationsMeet(other)
        // Spies everywhere: sees whatever is within reach of any city
        UncivGame.Current.settings.showTutorials = false
        com.unciv.utils.DebugUtils.VISIBLE_MAP = true
        for (one in major) one.cache.updateViewableTiles()
        world.shouldUpdate = true
    }

    //region Measuring

    /** Passes on everything but the drawing itself. So what is left is the time a frame takes to prepare. */
    private fun withoutDrawing(counter: CountingGL30, action: () -> Unit) {
        val real = Gdx.gl30!!
        fun use(gl: GL30) { Gdx.gl = gl; Gdx.gl20 = gl; Gdx.gl30 = gl }
        try { use(counter); action() } finally { use(real) }
    }

    /** What the main thread does while [action] runs there, by the methods of Unciv it is in */
    private fun sample(name: String, action: () -> Unit) {
        val thread = onGL { Thread.currentThread() }
        val done = java.util.concurrent.atomic.AtomicBoolean()
        val running = java.util.concurrent.atomic.AtomicBoolean()
        val self = HashMap<String, Int>()
        val within = HashMap<String, Int>()
        var samples = 0
        val sampler = kotlin.concurrent.thread {
            while (!done.get()) {
                val stack = thread.stackTrace.filter { "LateGame" !in it.className && "GameHarness" !in it.className }
                // Not the frames before and after, which do draw
                if (running.get() && stack.any { it.methodName == "render" }) {
                    samples++
                    self.merge(stack.first().let { "${it.className.substringAfterLast('.')}.${it.methodName}" }, 1, Int::plus)
                    stack.filter { it.className.startsWith("com.unciv") }.map { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }.distinct().forEach { within.merge(it, 1, Int::plus) }
                }
                Thread.sleep(1)
            }
        }
        onGL { running.set(true); action(); running.set(false) }
        done.set(true)
        sampler.join()
        fun print(what: String, counts: Map<String, Int>, limit: Int) = println("HARNESS $name $what: " + counts.entries.sortedByDescending { it.value }.take(limit).joinToString { "${it.key} ${it.value * 100 / samples.coerceAtLeast(1)}%" })
        print("within", within, 40)
        print("self", self, 12)
    }

    private fun measure(name: String) {
        val frames = 200
        onGL {
            withoutDrawing(CountingGL30()) { repeat(200) { UncivGame.Current.render() } }
            val counter = CountingGL30()
            val times = LongArray(frames)
            val before = allocatedBytes()
            withoutDrawing(counter) {
                for (i in 0 until frames) {
                    val start = System.nanoTime()
                    UncivGame.Current.render()
                    times[i] = System.nanoTime() - start
                }
            }
            val garbage = (allocatedBytes() - before) / frames / 1024
            times.sort()
            println("HARNESS $name: ${counter.draws / frames} draw calls, ${counter.triangles / frames / 1000}k triangles with shadows, ${counter.bytes / frames / 1024} KB uploaded, " +
                "${times[frames / 2] / 1000} us besides drawing (9 of 10 below ${times[frames * 9 / 10] / 1000}), $garbage KB garbage per frame")
            // GPU-inclusive frame timing with actual drawing and glFinish (for real 1440p p95 tracking)
            val drawFrames = 40
            val drawTimes = LongArray(drawFrames)
            repeat(5) { UncivGame.Current.render(); Gdx.gl.glFinish() }
            for (i in 0 until drawFrames) {
                val start = System.nanoTime()
                UncivGame.Current.render()
                Gdx.gl.glFinish()
                drawTimes[i] = System.nanoTime() - start
            }
            drawTimes.sort()
            val p50Ms = drawTimes[drawFrames / 2] / 1_000_000.0
            val p95Ms = drawTimes[(drawFrames * 95 / 100).coerceAtMost(drawFrames - 1)] / 1_000_000.0
            println("HARNESS $name GPU-inclusive: p50=%.2f ms, p95=%.2f ms".format(p50Ms, p95Ms))
        }
        listTriangles(name)
        sample(name) { withoutDrawing(CountingGL30()) { repeat(300) { UncivGame.Current.render() } } }
    }

    /** What the triangles in sight belong to, without shadows */
    private fun listTriangles(name: String) = onGL {
        val renderer = WorldMapRenderer3D.getIfEnabled()?.read("renderer") as MapRenderer3D? ?: return@onGL
        val isSimple = StrategyCamera.distance(renderer.camera.zoom) > 17f * renderer.quality.detail
        val counts = TreeMap<String, Long>()
        for (chunk in renderer.read("chunks") as List<*>) {
            val center = chunk!!.read("center") as Vector3
            val half = chunk.read("halfSize") as Vector3
            if (!renderer.camera.frustum.boundsInFrustum(center, Vector3(half).scl(2f))) continue
            fun add(kind: String, part: Any) = counts.merge(kind, (part.read("triangles") as Int).toLong() * (part.read("instances") as Int), Long::plus)
            add("terrain", chunk.read("terrain"))
            for (prop in chunk.read("props") as List<*>) add((prop!!.read("type") as PropType).name, prop.read(if (isSimple) "simple" else "full"))
            for (decal in chunk.read("decals") as List<*>) add("decals", decal!!)
        }
        counts["units"] = renderer.units.triangles
        println("HARNESS $name: ${counts.values.sum() / 1000}k triangles in sight: " + counts.entries.sortedByDescending { it.value }.take(30).joinToString { "${it.key} ${it.value / 1000}k" })
    }

    private fun allocatedBytes() = (java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean).getThreadAllocatedBytes(Thread.currentThread().id)

    /** What a change on the map costs */
    private fun measureTurn() = onGL {
        val civView = world.selectedGameView.civView
        map.projection3D?.let { projection ->
            repeat(3) { projection.updateMap(civView) }
            val start = System.nanoTime()
            repeat(3) { projection.updateMap(civView) }
            println("HARNESS map update without changes: ${(System.nanoTime() - start) / 3000} us")
        }
    }

    private fun measureMeshing() {
        val snapshot = onGL { WorldMapRenderer3D.getIfEnabled()?.read("snapshot") } as MapSnapshot? ?: return
        val mesher = ChunkMesher(snapshot)
        val chunks = mesher.chunks().values.toList()
        val times = chunks.map { val start = System.nanoTime(); mesher.build(it); (System.nanoTime() - start) / 1_000_000 }.sorted()
        println("HARNESS meshing on one thread: ${times.sum()} ms for ${times.size} chunks, half of them below ${times[times.size / 2]} ms, at most ${times.last()} ms")
    }

    //endregion
}
