package com.unciv.renderer3d.sandbox

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.viewport.ScreenViewport
import com.badlogic.gdx.graphics.Color
import com.unciv.logic.map.HexCoord
import com.unciv.renderer3d.map.CityLook
import com.unciv.renderer3d.map.CityStyle
import com.unciv.renderer3d.map.HexGeometry
import com.unciv.renderer3d.map.RenderMap
import com.unciv.renderer3d.map.OverlayGrid
import com.unciv.renderer3d.map.normalizeWrapped
import com.unciv.ui.screens.worldscreen.worldmap.MapArrow3D
import com.unciv.ui.screens.worldscreen.worldmap.TileOverlay3D
import com.unciv.renderer3d.render.LookPreset
import com.unciv.renderer3d.render.MapRenderer3D
import com.unciv.renderer3d.render.ShaderLibrary
import com.unciv.renderer3d.terrain.TerrainField
import com.unciv.renderer3d.units.Fight
import com.unciv.renderer3d.units.PlacedUnit
import com.unciv.renderer3d.units.UnitModel
import com.unciv.ui.screens.basescreen.TextureArraySpriteBatch
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

/** Standalone look-dev harness for [MapRenderer3D], independent of a running game */
class Sandbox(private val options: SandboxOptions) : ApplicationAdapter() {
    private class View(val name: String, val column: Int, val row: Int, val zoom: Float, val yaw: Float = 0f)
    private val views = if (options.showcase) listOf(
        View("1-works-a", 2, 1, 0.1f), View("2-works-b", 8, 1, 0.1f), View("3-works-c", 14, 1, 0.1f), View("4-works-d", 20, 1, 0.1f),
        View("5-wonders-a", 6, 6, 0.35f), View("6-wonders-b", 17, 6, 0.35f), View("7-features-a", 3, 11, 0.12f), View("8-features-b", 11, 11, 0.12f),
        View("9-features-c", 18, 12, 0.12f), View("10-roads", 4, 15, 0.12f), View("11-roads", 10, 15, 0.12f),
        View("12-units-a", 2, 20, 0.03f), View("13-units-b", 7, 20, 0.03f), View("14-units-c", 12, 20, 0.03f), View("15-ships-a", 3, 22, 0.03f), View("16-ships-b", 8, 22, 0.03f), View("17-ships-c", 13, 22, 0.03f),
    ) + CityStyle.values().flatMap { style -> (1..CityLook.LARGEST).map { size -> View("city-${style.name}-$size", 1 + style.ordinal * 3, ShowcaseMap.CITY_ROW + size * 2, 0f) } } +
        (0 until 4).map { View("unique-$it", 2 + it % 2 * 4, ShowcaseMap.UNIQUE_ROW + it / 2 * 2, 0f) } + View("unique-4", 1, ShowcaseMap.UNIT_ROW + 4, 0f) + View("unique-5", 4, ShowcaseMap.UNIQUE_ROW + 3, 0f) + (0 until 8).map { View("world-$it", 1 + it * 3, ShowcaseMap.WONDER_ROW + 1, 0f) } +
        (0 until 12).map { View("region-$it", 1 + it % 4 * 6 + it / 4 % 2 * 3, ShowcaseMap.REGION_ROW + 1 + it / 4 * 2, 0f) } + (0 until 12).map { View("resource-$it", 2 + it % 4 * 6, ShowcaseMap.RESOURCE_ROW + it / 4 * 3, 0.03f) } +
        (0 until 3).map { View("city-site-$it", 22, ShowcaseMap.CITY_ROW + 2 + it * 3, 0f) } + View("fallout", 2, ShowcaseMap.REGION_ROW + 6, 0.08f) + View("cities", 10, 30, 0.45f)
    else listOf(
        View("1-close", 7, 11, 0f),
        View("2-normal", 7, 9, 0.5f),
        View("3-strategic", 9, 9, 1f),
        View("4-mountains-yaw", 10, 13, 0.25f, 0.5f),
        View("5-fog-edge", 15, 11, 0.45f),
        View("6-coast", 4, 5, 0.2f),
        View("7-jungle", 6, 5, 0.45f),
        View("8-snow", 9, 17, 0.45f),
        View("9-desert", 13, 5, 0.45f),
    )

    private val shaderDir = System.getProperty("renderer3d.shaderDir")?.let { File(it) }?.takeIf { it.isDirectory }
    private lateinit var shaders: ShaderLibrary
    private lateinit var renderer: MapRenderer3D
    private lateinit var map: RenderMap
    private lateinit var field: TerrainField
    private lateinit var stage: Stage
    private lateinit var skin: Skin
    private lateinit var icons: TextureAtlas
    private lateinit var status: Label
    private lateinit var tileInfo: Label
    private var drawer: LookDevDrawer? = null
    /** Actors following a 3D position */
    private val markers = ArrayList<Pair<Actor, Vector3>>()

    override fun create() {
        println("GL: ${Gdx.gl.glGetString(GL20.GL_RENDERER)} | ${Gdx.gl.glGetString(GL20.GL_VERSION)}")
        shaders = ShaderLibrary(shaderDir)
        renderer = MapRenderer3D(shaders, options.quality)
        if (options.preset.exists()) renderer.look = LookPreset.fromJson(options.preset.readText())
        map = if (options.showcase) ShowcaseMap() else FixtureMap(options.columns, options.rows, options.wrap)
        field = TerrainField(map)
        val start = System.nanoTime()
        renderer.setMap(map)
        (map as? ShowcaseMap)?.let { renderer.units.update(it.units(), 0f, height = field::height) }
        println("Meshed ${map.explored.size} explored tiles in ${(System.nanoTime() - start) / 1_000_000} ms")

        if (options.overlays) showOverlays()

        // Unciv's own batch, to prove that it works on this context and after our rendering
        stage = Stage(ScreenViewport(), TextureArraySpriteBatch(1000))
        skin = createSkin()
        icons = TextureAtlas(Gdx.files.internal("ConstructionIcons.atlas"))
        createHud()
        jumpTo(views[1])
        if (options.capture == null) {
            installInput()
            if (options.drawer) Gdx.app.postRunnable(::toggleDrawer)
        }
    }

    private fun showOverlays() {
        fun around(center: HexCoord, radius: Int) = (-radius..radius).flatMap { x -> (-radius..radius).map { y -> x to y } }
            .filter { (x, y) -> abs(x - y) <= radius }.map { (x, y) -> normalizeWrapped(center.x + x, center.y + y, map.wrapColumns) }
        val colors = listOf(Color(0.27f, 0f, 0.47f, 1f) to Color(1f, 0.8f, 0f, 1f), Color(1f, 1f, 1f, 1f) to Color(0.25f, 0.55f, 1f, 1f))
        val owners = HashMap<HexCoord, Int>()
        map.explored.filter { map.get(it.x, it.y)!!.settlement }.forEachIndexed { i, city -> around(city, 2).forEach { owners.putIfAbsent(it, i % 2) } }
        val unit = map.explored.filter { map.get(it.x, it.y)!!.unitIcon != null }
        val area = unit.take(1).flatMap { around(it, 2) }.toSet() - unit
        val overlays = (map.explored + area).toSet().map { hex ->
            val owner = owners[hex].takeIf { map.get(hex.x, hex.y) != null }
            var edges = 0
            if (owner != null) for (i in 0 until 6) {
                val neighbor = normalizeWrapped(hex.x + HexGeometry.neighborX[i], hex.y + HexGeometry.neighborY[i], map.wrapColumns)
                if (map.get(neighbor.x, neighbor.y) != null && owners[neighbor] != owner) edges = edges or (1 shl i)
            }
            TileOverlay3D(hex, edges, owner?.let { colors[it].first }, owner?.let { colors[it].second }, Color.WHITE.takeIf { hex in area },
                when (hex) { unit.getOrNull(0) -> Color(1f, 1f, 1f, 0.3f); unit.getOrNull(1) -> Color(0.93f, 0.16f, 0.22f, 0.3f); else -> null }, hex == unit.firstOrNull())
        }
        renderer.overlays.set(OverlayGrid.of(overlays, map))
        renderer.overlays.setArrows(unit.zipWithNext { a, b -> MapArrow3D(HexGeometry.centerX(a), HexGeometry.centerY(a), HexGeometry.centerX(b), HexGeometry.centerY(b), Color.WHITE) }) {
            x, y -> max(field.height(x, y), 0f) }
    }

    private fun hexOf(view: View) = if (options.showcase) ShowcaseMap.at(view.column, view.row) else HexGeometry.fromColumnRow(view.column - options.columns / 2, view.row - options.rows / 2)
    private fun jumpTo(view: View) = hexOf(view).let { renderer.camera.jump(HexGeometry.centerX(it), HexGeometry.centerY(it), view.zoom, view.yaw) }

    private fun createHud() {
        status = Label("", skin)
        tileInfo = Label("Click a tile", skin)
        stage.addActor(Table(skin).apply {
            setFillParent(true)
            top().left()
            add(Table(skin).apply { background = skin.getDrawable("panel"); pad(6f, 12f, 6f, 12f); add(status) }).growX().row()
            add().grow().row()
            add(Table(skin).apply { background = skin.getDrawable("panel"); pad(8f, 12f, 8f, 12f); add(tileInfo) }).left()
        })
        for (hex in map.explored) {
            val tile = map.get(hex.x, hex.y)!!
            val x = HexGeometry.centerX(hex)
            val y = HexGeometry.centerY(hex)
            if (tile.settlement) addMarker(Label(" Rome  7 ", Label.LabelStyle(skin.get(Label.LabelStyle::class.java)).apply {
                background = skin.getDrawable("panel")
            }), x, y, 0.75f)
            if (tile.unitIcon != null && tile.visible) addMarker(Table(skin).apply {
                background = skin.getDrawable("panel")
                add(Image(icons.findRegion(tile.unitIcon))).size(26f).pad(5f)
                pack()
            }, x, y, 0.35f)
        }
    }

    private fun addMarker(actor: Actor, x: Float, y: Float, lift: Float) {
        stage.addActor(actor)
        actor.toBack()
        markers += actor to Vector3(x, max(field.height(x, y), 0f) + lift, -y)
    }

    private fun toggleDrawer() {
        drawer?.let { it.remove(); drawer = null; return }
        drawer = LookDevDrawer(skin, renderer.look, ::savePreset, ::loadPreset, ::reloadShaders).also {
            it.setSize(350f, stage.height - 50)
            it.setPosition(stage.width, stage.height - 40, Align.topRight)
            stage.addActor(it)
        }
    }

    private fun savePreset() {
        options.preset.absoluteFile.parentFile.mkdirs()
        options.preset.writeText(renderer.look.toJson())
        tileInfo.setText("Saved ${options.preset.canonicalPath}")
    }

    private fun loadPreset() {
        if (!options.preset.exists()) return tileInfo.setText("No preset at ${options.preset.canonicalPath}")
        renderer.look = LookPreset.fromJson(options.preset.readText())
        toggleDrawer()
        toggleDrawer()
    }

    private fun reloadShaders() {
        shaders.reload()
        tileInfo.setText(shaders.error ?: "Shaders reloaded")
    }

    private fun installInput() {
        Gdx.input.inputProcessor = InputMultiplexer(stage, object : InputAdapter() {
            private var lastX = 0
            private var lastY = 0
            private var moved = 0
            override fun touchDown(x: Int, y: Int, pointer: Int, button: Int): Boolean {
                stage.scrollFocus = null
                lastX = x; lastY = y; moved = 0
                return true
            }
            override fun touchDragged(x: Int, y: Int, pointer: Int): Boolean {
                moved += abs(x - lastX) + abs(y - lastY)
                renderer.camera.pan((x - lastX).toFloat(), (y - lastY).toFloat())
                lastX = x; lastY = y
                return true
            }
            override fun touchUp(x: Int, y: Int, pointer: Int, button: Int): Boolean {
                if (moved < 6) select(x, y)
                return true
            }
            override fun scrolled(amountX: Float, amountY: Float): Boolean {
                renderer.camera.targetZoom += amountY * 0.06f
                return true
            }
            override fun keyDown(key: Int): Boolean {
                when (key) {
                    Input.Keys.F5 -> reloadShaders()
                    Input.Keys.TAB -> toggleDrawer()
                    Input.Keys.G -> renderer.look.gridOpacity = if (renderer.look.gridOpacity > 0) 0f else 0.4f
                    Input.Keys.R -> renderer.camera.targetYaw = 0f
                    Input.Keys.ESCAPE -> Gdx.app.exit()
                    in Input.Keys.NUM_1..Input.Keys.NUM_6 -> jumpTo(views[key - Input.Keys.NUM_1])
                    else -> return false
                }
                return true
            }
        })
        tileInfo.setText("Drag: pan | Wheel: zoom | Q/E: rotate, R: north | G: grid | 1-6: views | Tab: look-dev | Click: tile")
    }

    private fun select(screenX: Int, screenY: Int) {
        val hit = renderer.camera.pick(renderer.camera.getPickRay(screenX.toFloat(), screenY.toFloat()), field) ?: return
        val hex = HexGeometry.nearest(hit.first, hit.second)
        val tile = map.get(hex.x, hex.y)
        renderer.selected = HexGeometry.centerX(hex) to HexGeometry.centerY(hex)
        tileInfo.setText("(${hex.x}, ${hex.y}) " + if (tile == null) "Unexplored" else listOfNotNull(
            tile.biome.name, tile.relief.name, tile.vegetation.name.takeIf { it != "None" }, "fog of war".takeIf { !tile.visible }
        ).joinToString())
    }

    override fun render() {
        if (options.capture != null) {
            capture(options.capture)
            Gdx.app.exit()
            return
        }
        val delta = Gdx.graphics.deltaTime
        if (stage.keyboardFocus == null) {
            if (Gdx.input.isKeyPressed(Input.Keys.Q)) renderer.camera.targetYaw += delta * 1.5f
            if (Gdx.input.isKeyPressed(Input.Keys.E)) renderer.camera.targetYaw -= delta * 1.5f
        }
        status.setText("Unciv 3D sandbox    ${Gdx.graphics.framesPerSecond} fps    ${renderer.drawnTriangles / 1000}k triangles")
        frame(delta, null, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
    }

    private fun frame(delta: Float, target: FrameBuffer?, width: Int, height: Int) {
        renderer.update(delta)
        renderer.render(target, width, height)
        val point = Vector3()
        for ((actor, position) in markers) {
            renderer.camera.project(point.set(position), 0f, 0f, stage.width, stage.height)
            actor.setPosition(round(point.x), round(point.y), Align.center)
        }
        target?.begin()
        stage.viewport.apply()
        stage.act(delta)
        stage.draw()
        target?.end()
    }

    override fun resize(width: Int, height: Int) {
        if (options.capture == null) stage.viewport.update(width, height, true)
    }

    // region Capture

    private fun capture(directory: File) {
        directory.mkdirs()
        val width = options.width
        val height = options.height
        val target = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
        stage.viewport.update(width, height, true)
        status.setText("Unciv 3D sandbox    HUD drawn with Unciv's own sprite batch")
        if (options.drawer) toggleDrawer()
        if (options.battle) return captureBattle(directory, target)
        for (view in views.filter { options.views in it.name }) {
            jumpTo(view)
            if (options.atmosphere) repeat(600) {
                renderer.update(1 / 30f)
                renderer.atmosphere.update(1 / 30f, map, renderer.camera.targetX, renderer.camera.targetY, renderer.camera.targetZoom, field::height)
            }
            repeat(3) { frame(1 / 60f, target, width, height) }
            save(target, File(directory, "${view.name}.png"))
            println("${view.name}: ${renderer.drawnTriangles / 1000}k triangles")
            check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR) { "GL error while drawing ${view.name}" }
        }
        if (options.seconds > 0) for (view in views.take(3)) measure(view, target)
        measureShadowStability()
        target.dispose()
    }

    private fun save(target: FrameBuffer, file: File) {
        target.begin()
        val pixmap = Pixmap.createFromFrameBuffer(0, 0, target.width, target.height)
        target.end()
        PixmapIO.writePNG(FileHandle(file), pixmap, 1, true)
        pixmap.dispose()
    }

    /** Every unit walks up a little and then attacks whoever stands south of it. One picture per moment. */
    private fun captureBattle(directory: File, target: FrameBuffer) {
        val showcase = map as ShowcaseMap
        for ((name, column, row) in listOf(Triple("a", 1, 20), Triple("b", 6, 20), Triple("c", 11, 20), Triple("d", 2, 22), Triple("e", 8, 22)).filter { options.views in it.first }) {
            renderer.units.reset()
            renderer.units.idleTime = 1f
            jumpTo(View(name, column, row, 0f))
            var time = 0f
            var shot = 0
            val moments = listOf(0.35f, 0.75f, 0.98f, 1.08f, 1.3f, 1.55f, 1.9f, 2.4f)
            // All of them at once would be too much smoke
            val before = showcase.units().filter { it.id < 200 }.sortedBy { abs(it.x - renderer.camera.targetX) + abs(it.y - renderer.camera.targetY) }.take(16)
            while (shot < moments.size) {
                val delta = 1 / 40f
                time += delta
                renderer.units.idleTime += delta
                val start = 0.6f
                if (time >= start && time < start + delta) for (unit in before) {
                    renderer.units.attack(unit.id, Fight(unit.model.weapon, 0f, 0f, 0f, -HexGeometry.SQRT3))
                    renderer.units.hitAfter(unit.id, 0.5f)
                }
                renderer.units.update(before.map {
                    // Arriving from the side
                    val x = it.x - 1.2f * max(0f, 1 - time / 0.5f)
                    PlacedUnit(it.id, it.model, x, it.y, 0f, 0f, if (time < start) 100 else if (it.id % 3 == 0) 0 else 45, it.first, it.second, isWorking = it.model == UnitModel.Worker)
                }, delta, height = field::height)
                renderer.update(delta)
                if (time < moments[shot]) continue
                repeat(2) { frame(0f, target, target.width, target.height) }
                println("$name at $time: ${renderer.effectCount} particles, ${before.size} units")
                save(target, File(directory, "battle-$name-${shot++}.png"))
                check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR) { "GL error while drawing $name" }
            }
        }
        target.dispose()
    }

    /** glFinish makes each sample cover the whole CPU + GPU cost of a frame, which is pessimistic compared to normal play */
    private fun measure(view: View, target: FrameBuffer) {
        jumpTo(view)
        repeat(30) { frame(1 / 60f, target, target.width, target.height) }
        Gdx.gl.glFinish()
        val samples = ArrayList<Double>()
        val end = System.nanoTime() + options.seconds * 1_000_000_000L
        while (System.nanoTime() < end) {
            val start = System.nanoTime()
            renderer.camera.targetX += 0.01f
            frame(1 / 60f, target, target.width, target.height)
            Gdx.gl.glFinish()
            samples += (System.nanoTime() - start) / 1e6
        }
        samples.sort()
        val worst = samples.takeLast(max(1, samples.size / 100)).average()
        println(String.format(Locale.ROOT, "%-12s %dx%d avg %.2f ms (%.0f fps), 1%% low %.2f ms (%.0f fps), %d frames, %dk triangles",
            view.name, target.width, target.height, samples.average(), 1000 / samples.average(), worst, 1000 / worst, samples.size, renderer.drawnTriangles / 1000))
    }

    /** While panning, the ground must only ever move by whole shadow texels. Otherwise shadow edges crawl. */
    private fun measureShadowStability() {
        var worst = 0f
        for (view in views.take(3)) {
            jumpTo(view)
            val first = renderer.shadowTexelPosition(0f, 0f)
            for (step in 1..200) {
                renderer.camera.jump(renderer.camera.targetX + 0.0137f, renderer.camera.targetY + 0.0071f, view.zoom)
                val now = renderer.shadowTexelPosition(0f, 0f)
                for (moved in listOf(now.x - first.x, now.y - first.y)) worst = max(worst, abs(moved - round(moved)))
            }
        }
        println(String.format(Locale.ROOT, "Shadow stability: worst sub-texel drift %.4f texels over 600 camera steps", worst))
    }

    // endregion

    override fun dispose() {
        stage.batch.dispose()
        stage.dispose()
        skin.dispose()
        icons.dispose()
        renderer.dispose()
        shaders.dispose()
    }
}
