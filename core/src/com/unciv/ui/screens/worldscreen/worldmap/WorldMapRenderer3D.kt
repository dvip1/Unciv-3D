package com.unciv.ui.screens.worldscreen.worldmap

import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Disposable
import com.unciv.UncivGame
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import com.unciv.logic.map.TileMap
import com.unciv.models.UncivSound
import com.unciv.utils.Concurrency
import com.unciv.utils.Log
import com.unciv.utils.PlatformSpecific
import com.unciv.view.CivView
import com.unciv.view.CombatantView
import com.unciv.view.ForeignMapUnitView
import java.lang.ref.WeakReference

/**
 *  Draws the terrain and units of the world map in 3D. Everything else on the map is still Scene2D, see [WorldMapProjection3D].
 *
 *  Implemented outside of `:core`, see [PlatformSpecific.createWorldMapRenderer3D].
 *  All methods must be called on the GL thread.
 *
 *  Coordinates: [HexMath.hex2WorldCoords] gives the ground plane. In 3D, X is its x, Z is its **negated** y, and Y is height.
 *
 *  Outlives [WorldScreen][com.unciv.ui.screens.worldscreen.WorldScreen]s and [GameInfo][com.unciv.logic.GameInfo] clones -
 *  implementations must not keep references to any part of either.
 */
interface WorldMapRenderer3D : Disposable {
    /** Shows what [civView] knows of [tileMap]. Cheap if little has changed.
     *  When the game or the viewing civ is a different one than last time, nothing of the previous map may remain visible. */
    fun updateMap(tileMap: TileMap, civView: CivView)

    /** Replaces all markings on the ground. [updateMap] for another game or civ removes them, too. */
    fun setOverlays(tiles: List<TileOverlay3D>, arrows: List<MapArrow3D>)

    /** @param worldX,worldY Center of the view on the ground plane
     *  @param scale Size of one world unit there, in the same units as [viewWidth] and [viewHeight]
     *  @param yaw Counterclockwise from north, in radians */
    fun setCamera(worldX: Float, worldY: Float, scale: Float, yaw: Float, viewWidth: Float, viewHeight: Float)

    /** Valid `scale` arguments for [setCamera] */
    fun getScaleRange(viewHeight: Float): ClosedFloatingPointRange<Float>

    /** From 3D to normalized device coordinates, as set by the last [setCamera] */
    val viewProjection: Matrix4

    /** Fills the entire back buffer */
    fun render()

    /** Approximate height of the ground (or water surface) within a tile, which may be unexplored */
    fun getHeight(position: HexCoord): Float

    /** @return Coordinates of the hex drawn at a point in normalized device coordinates. Not necessarily an existing tile. */
    fun pick(deviceX: Float, deviceY: Float): HexCoord?

    /** Whether a terrain, natural wonder or improvement is part of the landscape, so its 2D image is not needed.
     *  Not the case for most of what mods add. */
    fun hasModel(name: String): Boolean

    /** The same for a resource, whose icon can be smaller then */
    fun hasResourceModel(name: String): Boolean

    /** @param has2DImage Whether there is an image of this very unit, which is then better than a model of a similar one
     *  @return What to use for [UnitOnMap3D], or `null` to show the 2D image */
    fun getUnitModel(unit: ForeignMapUnitView, has2DImage: Boolean): String?

    /** @return What to hear when it moves, or `null` for the same as in 2D */
    fun getMovementSound(unit: ForeignMapUnitView): UncivSound?

    /** @return What to hear when an attack hits, in addition to the sound of the attack itself. Call it after the damage was dealt. */
    fun getImpactSound(attacker: CombatantView, defender: CombatantView): UncivSound?

    /** To be called right before the results of an attack get known, so units don't disappear before they were hit */
    fun prepareAttack()

    /** Shows an attack, after [prepareAttack] and once its results are known
     *  @return Seconds by which it takes longer than in 2D until the blow lands */
    fun startAttack(attacker: CombatantView, defender: CombatantView): Float

    /** All units to be shown by the next [render], which must not modify or keep them */
    fun setUnits(units: List<UnitOnMap3D>)

    companion object {
        /** Which way the camera looks, and which way it turns to. Kept while screens come and go, but not saved. */
        internal var yaw = 0f
        internal var targetYaw = 0f

        /** Overlays belong to one of several screens. Weak, or it would keep that one with its game. */
        private var shownBy = WeakReference<Any>(null)

        /** @return Whether it was somebody else before */
        internal fun setShownBy(owner: Any): Boolean {
            if (shownBy.get() === owner) return false
            shownBy = WeakReference(owner)
            return true
        }

        private var instance: WorldMapRenderer3D? = null
        private var hasFailed = false

        /** Whether the map will be in 3D, as far as known before [getIfEnabled] */
        fun isExpected() = !hasFailed && UncivGame.Current.settings.worldMap3D && PlatformSpecific.current.canShowWorldMap3D == true

        /** @return The shared renderer, or `null` if the map should be shown in 2D */
        fun getIfEnabled(): WorldMapRenderer3D? {
            if (!UncivGame.Current.settings.worldMap3D) release()
            // Turned on just now, but the window was made without what 3D needs: wait for the restart the options ask for
            else if (PlatformSpecific.current.canShowWorldMap3D != true) return null
            else if (instance == null && !hasFailed) try {
                instance = PlatformSpecific.current.createWorldMapRenderer3D()
            } catch (ex: Exception) {
                onFailure(ex)
            } catch (ex: LinkageError) {
                onFailure(ex)
            }
            return instance
        }

        private fun onFailure(ex: Throwable) {
            Log.error("3D world map failed, using 2D", ex)
            hasFailed = true
            release()
        }

        /** Falls back to 2D for the remainder of this session, because [renderer] has thrown [ex] */
        internal fun abandon(renderer: WorldMapRenderer3D, ex: Throwable) {
            if (renderer !== instance) return // It was released already, but its last screen is not gone yet
            onFailure(ex)
            Concurrency.run("Leave3D") { UncivGame.Current.reloadWorldscreen() }
        }

        fun release() {
            val renderer = instance ?: return
            instance = null
            yaw = 0f
            targetYaw = 0f
            try {
                renderer.dispose()
            } catch (ex: Exception) {
                Log.error("Could not dispose 3D world map", ex)
            }
        }
    }
}
