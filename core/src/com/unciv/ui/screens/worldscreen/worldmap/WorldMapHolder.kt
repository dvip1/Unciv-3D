package com.unciv.ui.screens.worldscreen.worldmap

import com.unciv.view.hasMovement
import com.unciv.view.isAirUnit
import com.unciv.view.isCivilian
import com.unciv.view.isExploring
import com.unciv.view.isMoving
import com.unciv.view.isPreparingAirSweep
import com.unciv.view.isPreparingParadrop
import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.*
import com.unciv.UncivGame
import com.unciv.logic.map.*
import com.unciv.logic.map.mapunit.movement.UnitMovement
import com.unciv.models.UncivSound
import com.unciv.view.ForeignCityView
import com.unciv.view.GameView
import com.unciv.view.MapUnitCombatantView
import com.unciv.view.MapUnitView
import com.unciv.view.SpyView
import com.unciv.view.TileView
import com.unciv.view.planGroupMoves
import com.unciv.ui.audio.SoundPlayer
import com.unciv.ui.components.MapArrowType
import com.unciv.ui.components.MiscArrowTypes
import com.unciv.ui.components.extensions.center
import com.unciv.ui.components.extensions.isShiftKeyPressed
import com.unciv.ui.components.extensions.surroundWithCircle
import com.unciv.ui.components.input.*
import com.unciv.ui.components.tilegroups.TileGroup
import com.unciv.ui.components.tilegroups.TileGroupMap
import com.unciv.ui.components.tilegroups.TileSetStrings
import com.unciv.ui.components.tilegroups.WorldTileGroup
import com.unciv.ui.components.tilegroups.citybutton.CityButton
import com.unciv.ui.components.widgets.UnitIconGroup
import com.unciv.ui.components.widgets.ZoomableScrollPane
import com.unciv.ui.popups.ToastPopup
import com.unciv.ui.screens.basescreen.UncivStage
import com.unciv.ui.screens.worldscreen.UndoHandler.Companion.recordUndoCheckpoint
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.bottombar.BattleTable
import com.unciv.ui.screens.worldscreen.bottombar.BattleTableHelpers.battleAnimationDeferred
import com.unciv.utils.Concurrency
import com.unciv.utils.Log
import com.unciv.utils.launchOnGLThread
import java.lang.Float.max
import kotlin.math.sqrt


class WorldMapHolder(
    internal val worldScreen: WorldScreen,
    internal val tileMap: TileMap
) : ZoomableScrollPane(20f, 20f) {
    internal var selectedTile: TileView? = null
    val tileGroups = HashMap<TileView, WorldTileGroup>()

    /** Holds buttons created by [OverlayButtonData] implementations */
    internal val unitActionOverlays: ArrayList<Actor> = ArrayList()

    internal val unitMovementPaths: HashMap<MapUnitView, ArrayList<TileView>> = HashMap()

    /** Planned final destination hex per unit during a multi-unit move preview. */
    internal val plannedGroupDestinations: HashMap<MapUnitView, TileView> = HashMap()

    internal val unitConnectRoadPaths: HashMap<MapUnitView, List<TileView>> = HashMap()

    private var movementOverlayRequestId = 0

    internal fun invalidateMovementPreviews() {
        movementOverlayRequestId++
        unitMovementPaths.clear()
        plannedGroupDestinations.clear()
        unitConnectRoadPaths.clear()
        removeUnitActionOverlay()
    }

    private lateinit var tileGroupMap: TileGroupMap<WorldTileGroup>

    lateinit var currentTileSetStrings: TileSetStrings

    /** Only if the map is shown in 3D */
    internal var projection3D: WorldMapProjection3D? = null
        private set

    init {
        if (Gdx.app.type == Application.ApplicationType.Desktop) this.setFlingTime(0f)
        continuousScrollingX = tileMap.mapParameters.worldWrap
        setupZoomPanListeners()
    }

    /**
     * When scrolling or zooming the world map, there are three unnecessary (at least currently) things happening that take a decent amount of time:
     *
     * 1. Checking which [Actor]'s bounds the pointer (mouse/finger) entered+exited and sending appropriate events to these actors
     * 2. Running all [Actor.act] methods of all child [Actor]s
     * 3. Running all [Actor.hit] methods of all child [Actor]s
     *
     * Disabling them while panning/zooming increases the frame rate by approximately 100%.
     */
    private fun setupZoomPanListeners() {

        fun setActHit() {
            val isEnabled = !isZooming() && !isPanning
            (stage as UncivStage).performPointerEnterExitEvents = isEnabled
            tileGroupMap.shouldAct = isEnabled
            tileGroupMap.shouldHit = isEnabled
        }

        onPanStartListener = { setActHit() }
        onPanStopListener = { setActHit() }
        onZoomStartListener = { setActHit() }
        onZoomStopListener = { setActHit() }
    }


    internal fun addTiles() {
        val tileSetStrings = TileSetStrings(worldScreen.gameInfo.ruleset, worldScreen.game.settings)
        currentTileSetStrings = tileSetStrings
        val tileMapView = worldScreen.selectedGameView.tileMapView
        val renderer3D = WorldMapRenderer3D.getIfEnabled()
        val tileGroupsNew = tileMap.values.map { WorldTileGroup(tileMapView.getTile(it), tileSetStrings, renderer3D != null) }
        tileGroupMap = TileGroupMap(this, tileGroupsNew, continuousScrollingX)

        if (renderer3D != null) {
            projection3D = WorldMapProjection3D(this, tileMap, renderer3D, tileGroupMap, tileGroupsNew) {
                worldScreen.bottomUnitTable.selectedUnits.map { it.getTile().position() }
            }
            tileGroupMap.projection = projection3D
        }

        for (tileGroup in tileGroupsNew) tileGroups[tileGroup.tileView] = tileGroup

        addClickListener()

        actor = tileGroupMap
        setSize(worldScreen.stage.width, worldScreen.stage.height)
        layout() // Fit the scroll pane to the contents - otherwise, setScroll won't work!
    }

    private fun addClickListener() {
        // ActivationListener-like listener to allow us to create only one listener for the entire worldmapholder instead of one per tile
        val listener = object : UncivActorGestureListener() {
            override fun tap(event: InputEvent?, x: Float, y: Float, count: Int, button: Int) {
                val child = tileGroupMap.hit(x, y, true) ?: return

                // The hit actor is a descendant of the city button (e.g. a label inside CityTable), not the button itself.
                // The city button can be below the tilegroup, since it moves down when first clicked
                val cityButton = child.firstAscendant(CityButton::class.java)
                if (cityButton != null) {
                    onTileClicked(cityButton.foreignCityView.getCenterTile())
                    return
                }
                if (child is WorldTileGroup) {
                    Concurrency.runOnGLThread("Sound") { SoundPlayer.play(UncivSound.Click) }

                    if (button == 0) onTileClicked(child.tileView) // Regular click
                    else if (button == 1) { // Right button click = move unit to tile
                        if (!UncivGame.Current.settings.longTapMove) return
                        val unit = worldScreen.bottomUnitTable.selectedUnit
                            ?: return
                        onTileRightClicked(unit, child.tileView)
                    }
                }
            }

            override fun longPress(actor: Actor?, x: Float, y: Float): Boolean {
                if (actor == null) return false
                // See #10050 - when a tap discards its actor or ascendants, Gdx can't cancel the longpress timer
                if (actor.stage == null) return false

                if (!UncivGame.Current.settings.longTapMove) return false
                val unit = worldScreen.bottomUnitTable.selectedUnit
                    ?: return false
                if (Gdx.app.type != Application.ApplicationType.Android) return false

                val child = tileGroupMap.hit(x, y, true) ?: return false
                if (child !is WorldTileGroup) return false

                Concurrency.runOnGLThread("WorldScreenLongPress") {
                    val freshUnit = worldScreen.bottomUnitTable.selectedUnit ?: return@runOnGLThread
                    onTileRightClicked(freshUnit, child.tileView)
                }
                return true
            }
        }

        tileGroupMap.addListener(listener)
    }

    fun onTileClicked(tileView: TileView) {
        invalidateMovementPreviews()
        selectedTile = tileView

        val unitTable = worldScreen.bottomUnitTable
        val shiftHeld = Gdx.input.isShiftKeyPressed()
        val previousSelectedUnitViews = unitTable.selectedUnits.toList() // create copy
        val previousSelectedCity = unitTable.selectedCity
        val previousSelectedUnitIsSwapping = unitTable.selectedUnitIsSwapping
        val previousSelectedUnitIsConnectingRoad = unitTable.selectedUnitIsConnectingRoad
        val movingSpyOnMap = unitTable.selectedSpy != null
        if (!movingSpyOnMap)
            unitTable.tileSelected(tileView)
        val newSelectedUnit = unitTable.selectedUnit
        val selectionChangedByShift = shiftHeld && unitTable.selectedUnits != previousSelectedUnitViews

        if (previousSelectedCity != null && tileView != previousSelectedCity.getCenterTile() && !movingSpyOnMap)
            tileGroups[previousSelectedCity.getCenterTile()]!!.layerCityButton.moveUp()

        // Shift-click that adds/removes a unit is strictly a selection action — never trigger movement
        if (selectionChangedByShift) {
            addTileOverlays(tileView)
            worldScreen.shouldUpdate = true
            return
        }

        if (previousSelectedUnitViews.isNotEmpty()) {
            val isTileDifferent = previousSelectedUnitViews.any { it.getTile() != tileView }
            val isPlayerTurn = worldScreen.isPlayersTurn
            val existsUnitNotPreparingAirSweep = previousSelectedUnitViews.any { !it.isPreparingAirSweep() }

            // Use viewer-safe destination check so fogged/invisible enemies never suppress movement overlays
            val canPerformActionsOnTile = if (previousSelectedUnitIsSwapping) {
                previousSelectedUnitViews.first().canSwapTo(tileView)
            } else if(previousSelectedUnitIsConnectingRoad) {
                true
            } else {
                previousSelectedUnitViews.any {
                    it.isViewerSafeDestinationCandidate(tileView) ||
                        (it.isUnknownTileWeShouldAssumeToBePassable(tileView) && !it.isAirUnit())
                }
            }

            if (isTileDifferent && isPlayerTurn && canPerformActionsOnTile && existsUnitNotPreparingAirSweep) {
                when {
                    previousSelectedUnitIsSwapping -> addTileOverlaysWithUnitSwapping(previousSelectedUnitViews.first(), tileView)
                    previousSelectedUnitIsConnectingRoad -> addTileOverlaysWithUnitRoadConnecting(previousSelectedUnitViews.first(), tileView)
                    else -> addTileOverlaysWithUnitMovement(previousSelectedUnitViews, tileView) // Long-running task
                }
            }
            // Regular "switch unit view to another unit", no special actions
            else addTileOverlays(tileView)
        } else if (movingSpyOnMap) {
            addMovingSpyOverlay(unitTable.selectedSpy!!, tileView)
        } else {
            addTileOverlays(tileView) // no unit movement but display the units in the tile etc.
        }

        if (newSelectedUnit == null || newSelectedUnit.isCivilian()) {
            val unitsInTile = tileView.getVisibleUnits()
            if (previousSelectedCity != null && previousSelectedCity.canBombard()
                    && tileView.getExploredTilesInDistance(2).contains(previousSelectedCity.getCenterTile())
                    && unitsInTile.any()
                    && unitsInTile.first().civ().isAtWarWith(worldScreen.selectedGameView.civView)) {
                // try to select the closest city to bombard this guy
                unitTable.citySelected(previousSelectedCity)
            }
        }
        worldScreen.shouldUpdate = true
    }

    private fun onTileRightClicked(unitView: MapUnitView, tileView: TileView) {
        if (unitView.getTile() == tileView) return
        invalidateMovementPreviews()
        selectedTile = tileView
        if (!worldScreen.canChangeState) return

        // Concurrency might open up a race condition window - if worldScreen.shouldUpdate is on too
        // early, concurrent code might possibly call worldScreen.render() and then our request will be
        // 'consumed' prematurely, and worse, the update might update and show the BattleTable for our
        // right-click attack, and leave it visible after we have resolved the battle here in code -
        // including its onClick closures which will be outdated if the user clicks Attack -> crash!
        var localShouldUpdate = worldScreen.shouldUpdate
        worldScreen.shouldUpdate = false
        // Below, there's 4 outcomes, one of which will have done nothing and will restore the old
        // shouldUpdate - maybe overkill done in a "better safe than sorry" mindset.

        if (worldScreen.bottomUnitTable.selectedUnitIsSwapping) {
            /** ****** Right-click Swap ****** */
            if (unitView.canSwapTo(tileView)) {
                swapMoveUnitToTargetTile(unitView, tileView)
                localShouldUpdate = true
            }
            /** If we are in unit-swapping mode and didn't find a swap partner, we don't want to move or attack */
        } else if (unitView.isPreparingAirSweep()) {
            /** ****** Right-click Air Sweep ****** */
            if (BattleTable.executeAirSweep(worldScreen, unitView, tileView))
                localShouldUpdate = true
        } else {
            // This seems inefficient as the tileToAttack is already known - but the method also calculates tileToAttackFrom
            val attackableTile = unitView
                    .getAttackableEnemies()
                    .firstOrNull { it.getTileToAttack() == tileView }
            // As in Civ V, a ranged unit captures a lone enemy civilian by moving onto it; one on the other domain
            // (a land unit and a civilian at sea) can only be attacked
            val defender = attackableTile?.getCombatant()
            val capturesByMoving = defender is MapUnitCombatantView && defender.getUnitView().isCivilian()
                && unitView.getBaseUnit().isRanged() && tileView.isLand == unitView.getBaseUnit().isLandUnit && unitView.canReachInCurrentTurn(tileView)
            if (capturesByMoving) {
                /** ****** Right-click Move to capture ****** */
                moveUnitToTargetTile(listOf(unitView), tileView)
                localShouldUpdate = true
            } else if (unitView.canAttack() && attackableTile != null) {
                /** ****** Right-click Attack ****** */
                val attackerCombatant = unitView.asCombatant()
                BattleTable.executeAttack(worldScreen, attackerCombatant, attackableTile.getCombatant(), attackableTile)
                localShouldUpdate = true
            } else {
                val unitsSnapshot = worldScreen.bottomUnitTable.selectedUnits.toList().ifEmpty { listOf(unitView) }
                val formationMoves = if (unitsSnapshot.size > 1)
                    planGroupMoves(unitsSnapshot, tileView, requireMovement = true)
                else null
                val formationPlan = formationMoves?.mapValues { it.value?.destination }
                val anyCanMove = if (formationPlan != null)
                    formationPlan.values.any { it != null }
                else unitsSnapshot.any { it.hasMovement() && it.canReach(tileView) }
                if (anyCanMove) {
                    /** ****** Right-click Move ****** */
                    moveUnitToTargetTile(unitsSnapshot, tileView, plannedDestinations = formationPlan)
                    localShouldUpdate = true
                } else if (unitsSnapshot.size > 1) {
                    ToastPopup("[${unitsSnapshot.size}] units could not reach the destination", worldScreen)
                }
            }
        }
        worldScreen.shouldUpdate = localShouldUpdate
    }

    private fun markUnitMoveTutorialComplete(unitView: MapUnitView) {
        val key = if (unitView.isAirUnit()) "Move an air unit" else "Move unit"
        UncivGame.Current.settings.addCompletedTutorialTask(key)
    }

    internal fun moveUnitToTargetTile(
        selectedUnits: List<MapUnitView>,
        targetTileView: TileView,
        recordUndo: Boolean = true,
        strandedCount: Int = 0,
        isGroupOrder: Boolean = selectedUnits.size > 1,
        plannedDestinations: Map<MapUnitView, TileView?>? = null,
        alreadyMovedEscorts: Set<MapUnitView> = emptySet()
    ) {
        val snapshot = selectedUnits.toList()
        if (snapshot.isEmpty()) {
            removeUnitActionOverlay()
            plannedGroupDestinations.clear()
            if (isGroupOrder && strandedCount > 0)
                ToastPopup("[$strandedCount] units could not reach the destination", worldScreen)
            return
        }

        if (!worldScreen.canChangeState) {
            removeUnitActionOverlay()
            plannedGroupDestinations.clear()
            return
        }

        val selectedUnitView = snapshot.first()
        val remainingUnits = snapshot.drop(1)
        markUnitMoveTutorialComplete(selectedUnitView) // not too expensive to have it repeat too often

        fun continueOrFinish(
            nextRecordUndo: Boolean,
            nextStranded: Int,
            nextMovedEscorts: Set<MapUnitView> = alreadyMovedEscorts
        ) {
            if (remainingUnits.isNotEmpty()) {
                moveUnitToTargetTile(
                    remainingUnits,
                    targetTileView,
                    nextRecordUndo,
                    nextStranded,
                    isGroupOrder,
                    plannedDestinations,
                    nextMovedEscorts
                )
            } else {
                removeUnitActionOverlay()
                plannedGroupDestinations.clear()
                if (isGroupOrder && nextStranded > 0)
                    ToastPopup("[$nextStranded] units could not reach the destination", worldScreen)
            }
        }

        // Skip escort partner that was already moved together with its paired unit
        if (selectedUnitView in alreadyMovedEscorts) {
            continueOrFinish(recordUndo, strandedCount)
            return
        }

        // Revalidate unit ownership and existence before dispatching movement
        if (selectedUnitView.hasDisappeared() || selectedUnitView.civ() != worldScreen.selectedGameView.civView) {
            continueOrFinish(recordUndo, strandedCount + 1)
            return
        }

        val unitTargetTileView = if (plannedDestinations != null && selectedUnitView in plannedDestinations) {
            plannedDestinations[selectedUnitView]
        } else {
            targetTileView
        }

        // Enforce per-unit movement & authoritative reachability
        if (unitTargetTileView == null || !selectedUnitView.hasMovement() || !selectedUnitView.canReach(unitTargetTileView)) {
            continueOrFinish(recordUndo, strandedCount + 1)
            return
        }

        // Already standing on its assigned formation slot
        if (selectedUnitView.getTile() == unitTargetTileView) {
            continueOrFinish(recordUndo, strandedCount)
            return
        }

        Concurrency.run("TileToMoveTo") {
            // these are the heavy parts, finding where we want to go
            // Since this runs in a different thread, even if we check movement.canReach()
            // then it might change until we get to the getTileToMoveTo, so we just try/catch it
            val tileToMoveToView: TileView
            var pathToTileViews: List<TileView>? = null
            try {
                tileToMoveToView = selectedUnitView.getTileToMoveToThisTurn(unitTargetTileView)
                if (!selectedUnitView.isAirUnit() && !selectedUnitView.isPreparingParadrop())
                    pathToTileViews = selectedUnitView.getPathToTile(tileToMoveToView)
            } catch (ex: Exception) {
                when (ex) {
                    is UnitMovement.UnreachableDestinationException -> {
                        // This is normal e.g. when selecting an air unit then right-clicking on an empty tile
                        // Or telling a ship to run onto a coastal land tile.
                    }
                    else -> Log.error("Exception in getTileToMoveToThisTurn", ex)
                }
                launchOnGLThread { continueOrFinish(recordUndo, strandedCount + 1) }
                return@run // can't move this unit; continue remaining units in group
            }


            if (recordUndo) worldScreen.recordUndoCheckpoint()

            launchOnGLThread {
                try {
                    if (!worldScreen.canChangeState || selectedUnitView.hasDisappeared() || !selectedUnitView.hasMovement()) {
                        continueOrFinish(recordUndo, strandedCount + 1)
                        return@launchOnGLThread
                    }
                    val previousTileView = selectedUnitView.getTile()
                    val escortPartner = if (selectedUnitView.isEscorting()) selectedUnitView.getOtherEscortUnit() else null
                    selectedUnitView.tryMoveToTile(tileToMoveToView)

                    // If you try to send a unit to a tile that it can't even get nearer to, report it and keep moving the rest
                    if (previousTileView == selectedUnitView.getTile()) {
                        continueOrFinish(false, strandedCount + 1)
                        return@launchOnGLThread
                    }

                    if (selectedUnitView.isExploring() || selectedUnitView.isMoving())
                        selectedUnitView.tryResetAction() // remove explore on manual move
                    SoundPlayer.play(projection3D?.getMovementSound(selectedUnitView) ?: UncivSound.Whoosh)
                    if (selectedUnitView.getTile() != unitTargetTileView)
                        selectedUnitView.trySetMoveToAction(unitTargetTileView)
                    if (selectedUnitView.hasMovement()) worldScreen.bottomUnitTable.selectUnit(selectedUnitView)

                    worldScreen.shouldUpdate = true

                    if (pathToTileViews != null) {
                        animateMovement(previousTileView, selectedUnitView, tileToMoveToView, pathToTileViews)
                        if (escortPartner != null && selectedUnitView.isEscorting()) {
                            animateMovement(previousTileView, escortPartner, tileToMoveToView, pathToTileViews)
                        }
                    }

                    val nextMovedEscorts = if (escortPartner != null) alreadyMovedEscorts + escortPartner else alreadyMovedEscorts
                    continueOrFinish(false, strandedCount, nextMovedEscorts)

                    if (remainingUnits.isEmpty() && UncivGame.Current.settings.autoUnitCycle && !selectedUnitView.hasMovement())
                        worldScreen.switchToNextUnit()

                } catch (ex: Exception) {
                    Log.error("Exception in moveUnitToTargetTile", ex)
                    continueOrFinish(false, strandedCount + 1)
                }
            }
        }
    }

    private fun animateMovement(
        previousTileView: TileView,
        selectedUnit: MapUnitView,
        targetTileView: TileView,
        pathToTile: List<TileView>
    ) {
        val tileGroup = tileGroups[previousTileView]!!

        // Steal the current sprites to our new group
        val duration = projection3D?.getMovementDuration(pathToTile.size) ?: 0.5f
        val unitSpriteAndIcon = Group().apply { setPosition(tileGroup.x, tileGroup.y) }
        val unitSpriteSlot = tileGroup.layerUnitArt.getSpriteSlot(selectedUnit) ?: return

        for (spriteImage in unitSpriteSlot.spriteGroup.children.toList()) // toList because actors added remove themselves from previous parent
            unitSpriteAndIcon.addActor(spriteImage)
        tileGroupMap.addActor(unitSpriteAndIcon)



        unitSpriteAndIcon.addAction(
            Actions.sequence(
                Actions.run {
                    // Disable the final tile, so we won't have one image "merging into" the other
                    // Can only be done after the new group has been updated, to get the spriteGroup
                    val targetTileSpriteSlot = tileGroups[targetTileView]!!.layerUnitArt.getSpriteSlot(selectedUnit)
                    targetTileSpriteSlot?.spriteGroup?.isVisible = false
                },
                *pathToTile.map { tileView ->
                    Actions.moveTo(
                        tileGroups[tileView]!!.x,
                        tileGroups[tileView]!!.y,
                        duration / pathToTile.size
                    )
                }.toTypedArray(),
                Actions.run {
                    // Re-enable the final tile
                    val targetTileSpriteSlot = tileGroups[targetTileView]!!.layerUnitArt.getSpriteSlot(selectedUnit)
                    targetTileSpriteSlot?.spriteGroup?.isVisible = true
                    worldScreen.shouldUpdate = true
                },
                Actions.removeActor(),
            )
        )
    }

    internal fun swapMoveUnitToTargetTile(selectedUnitView: MapUnitView, targetTileView: TileView) {
        markUnitMoveTutorialComplete(selectedUnitView)
        selectedUnitView.trySwapMoveToTile(targetTileView, keepEscorting = true)

        if (selectedUnitView.isExploring() || selectedUnitView.isMoving())
            selectedUnitView.tryResetAction() // remove explore on manual swap-move

        // Play something like a swish-swoosh
        SoundPlayer.play(UncivSound.Swap)

        if (selectedUnitView.hasMovement()) worldScreen.bottomUnitTable.selectUnit(selectedUnitView)

        worldScreen.shouldUpdate = true
        removeUnitActionOverlay()
    }

    private fun addTileOverlaysWithUnitMovement(selectedUnits: List<MapUnitView>, tileView: TileView) {
        val unitsSnapshot = selectedUnits.toList()
        val requestId = ++movementOverlayRequestId
        Concurrency.run("TurnsToGetThere") {
            /** LibGdx sometimes has these weird errors when you try to edit the UI layout from 2 separate threads.
             * And so, all UI editing will be done on the main thread.
             * The only "heavy lifting" that needs to be done is computing the viewer-safe formation plan & paths,
             * so that and that alone will be relegated to the concurrent thread.
             */

            // Use the exact executable plan (requireMovement = true) whenever any unit has movement so
            // preview and confirmation agree 100%; fall back to requireMovement = false only if all units are exhausted.
            val anyHasMovement = unitsSnapshot.any { it.hasMovement() }
            val plannedMoves = planGroupMoves(unitsSnapshot, tileView, requireMovement = anyHasMovement)
            val plannedDestinationsMap = plannedMoves.mapValues { it.value?.destination }

            val unitToTurnsToTile = HashMap<MapUnitView, Int>()
            val computedPaths = HashMap<MapUnitView, ArrayList<TileView>>()
            val computedDestinations = HashMap<MapUnitView, TileView>()

            for (unitView in unitsSnapshot) {
                val move = plannedMoves[unitView]
                if (move == null) {
                    computedPaths[unitView] = ArrayList()
                    unitToTurnsToTile[unitView] = 0
                } else {
                    computedPaths[unitView] = ArrayList(move.path)
                    if (unitsSnapshot.size > 1) {
                        computedDestinations[unitView] = move.destination
                    }
                    unitToTurnsToTile[unitView] = move.turnsEstimate
                }
            }

            launchOnGLThread {
                if (requestId != movementOverlayRequestId || !worldScreen.canChangeState) return@launchOnGLThread
                unitMovementPaths.clear()
                unitMovementPaths.putAll(computedPaths)
                plannedGroupDestinations.clear()
                plannedGroupDestinations.putAll(computedDestinations)

                val unitsWhoCanMoveThere = HashMap(unitToTurnsToTile.filter { it.value != 0 })
                if (unitsWhoCanMoveThere.isEmpty()) { // give the regular tile overlays with no unit movement
                    plannedGroupDestinations.clear()
                    addTileOverlays(tileView)
                    worldScreen.shouldUpdate = true
                    return@launchOnGLThread
                }

                val turnsToGetThere = unitsWhoCanMoveThere.values.maxOrNull()!!

                if (UncivGame.Current.settings.singleTapMove && turnsToGetThere == 1 && anyHasMovement) {
                    moveUnitToTargetTile(
                        unitsSnapshot,
                        tileView,
                        plannedDestinations = if (unitsSnapshot.size > 1) plannedDestinationsMap else null
                    )
                } else {
                    val moveHereButtonDto = MoveHereOverlayButtonData(
                        unitsWhoCanMoveThere,
                        tileView,
                        orderedSelection = unitsSnapshot,
                        plannedDestinations = if (unitsSnapshot.size > 1) plannedDestinationsMap else null
                    )
                    addTileOverlays(tileView, moveHereButtonDto)
                }
                worldScreen.shouldUpdate = true
            }
        }
    }

    private fun addTileOverlaysWithUnitSwapping(selectedUnitView: MapUnitView, tileView: TileView) {
        if (!selectedUnitView.canSwapTo(tileView)) { // give the regular tile overlays with no unit swapping
            addTileOverlays(tileView)
            worldScreen.shouldUpdate = true
            return
        }
        if (UncivGame.Current.settings.singleTapMove) {
            swapMoveUnitToTargetTile(selectedUnitView, tileView)
        }
        else {
            // Add "swap with" button
            val swapWithButtonDto = SwapWithOverlayButtonData(selectedUnitView, tileView)
            addTileOverlays(tileView, swapWithButtonDto)
        }
        worldScreen.shouldUpdate = true
    }

    private fun addTileOverlaysWithUnitRoadConnecting(selectedUnitView: MapUnitView, tileView: TileView){
        Concurrency.run("ConnectRoad") {
           val validTile = tileView.isLand &&
               !tileView.isImpassible() &&
                selectedUnitView.civ().hasExplored(tileView)

            if (validTile) {
                val roadPath: List<TileView>? = selectedUnitView.getRoadPath(tileView)
                launchOnGLThread {
                    if (roadPath == null) { // give the regular tile overlays with no road connection
                        addTileOverlays(tileView)
                        worldScreen.shouldUpdate = true
                        return@launchOnGLThread
                    }
                    unitConnectRoadPaths[selectedUnitView] = roadPath
                    val connectRoadButtonDto = ConnectRoadOverlayButtonData(selectedUnitView, tileView)
                    addTileOverlays(tileView, connectRoadButtonDto)
                    worldScreen.shouldUpdate = true
                }
            }
        }
    }

    private fun addMovingSpyOverlay(spyView: SpyView, tileView: TileView) {
        val cityView = tileView.owningCity()
        val targetCityView: ForeignCityView? = if (tileView.isCityCenter() && cityView != null && spyView.canMoveTo(cityView)) cityView else null
        addTileOverlays(tileView, MoveSpyOverlayButtonData(spyView, targetCityView))
        worldScreen.shouldUpdate = true
    }

    private fun addTileOverlays(tileView: TileView, buttonDto: OverlayButtonData? = null) {
        val table = Table().apply { defaults().pad(10f) }
        if (buttonDto != null && worldScreen.canChangeState)
            table.add(buttonDto.createButton(this))

        val unitList = ArrayList<MapUnitView>()
        val visibleOwnedUnits = tileView.getVisibleUnits()
            .mapNotNull { it.tryGetMapUnitView() }
        
        if (tileView.isCityCenter() || visibleOwnedUnits.any { it.isAirUnit() }) {
            unitList.addAll(visibleOwnedUnits)
        }

        for (unitView in unitList) {
            val unitIconGroup = UnitIconGroup(unitView, 48f).surroundWithCircle(68f, resizeActor = false)
            unitIconGroup.circle.color = Color.GRAY.cpy().apply { a = 0.5f }
            if (!unitView.hasMovement()) unitIconGroup.color.a = 0.66f
            val clickableCircle = ClickableCircle(68f)
            clickableCircle.onClickSuppressive {
                worldScreen.bottomUnitTable.selectUnit(unitView, Gdx.input.isShiftKeyPressed())
                worldScreen.shouldUpdate = true
                removeUnitActionOverlay()
            }
            unitIconGroup.addActor(clickableCircle)
            table.add(unitIconGroup)
        }

        addOverlayOnTileGroup(tileGroups[tileView]!!, table)
        if (UncivGame.Current.settings.unitMovementButtonAnimation) {
            table.color.a = 0f
            table.addAction(Actions.moveBy(0f, 48f, 0.15f, Interpolation.smooth))
            table.addAction(Actions.alpha(1f, 0.15f, Interpolation.smooth))
        }
        else
            table.moveBy(0f, 48f)
    }

    /** Adds [actor] as a direct child of the TileGroupMap, rendered above all layer groups. */
    fun addActorToTileGroupMap(actor: Actor) = tileGroupMap.addActor(actor)

    fun addOverlayOnTileGroup(group: TileGroup, actor: Actor) {

        actor.center(group)
        actor.x += group.x
        actor.y += group.y
        // Add directly to TileGroupMap so toFront() places it above all layer groups
        val overlay = projection3D?.addAnchored(group, actor) ?: actor.also { tileGroupMap.addActor(it) }
        overlay.toFront()

        actor.y += actor.height
        actor.setOrigin(Align.bottom)
        unitActionOverlays.add(overlay)
    }

    /** Where a point given relative to [tileGroup] is currently shown. Modifies and returns [local]. */
    fun tileToStageCoordinates(tileGroup: TileGroup, local: Vector2): Vector2 =
        projection3D?.toStageCoordinates(tileGroup, local) ?: tileGroup.localToStageCoordinates(local)

    /** Clear all arrows to be drawn on the next update. */
    fun resetArrows() {
        for (tile in tileGroups.asSequence())
            tile.value.layerMisc.resetArrows()
    }

    /** Add an arrow to draw on the next update. */
    fun addArrow(fromTileView: TileView, toTileView: TileView, arrowType: MapArrowType) {
        tileGroups[fromTileView]?.layerMisc?.addArrow(toTileView, arrowType)
    }

    /**
     * Add arrows to show all past and planned movements and attacks, if the options setting to do so is enabled.
     *
     * @param gameView Effective fog-of-war perspective for history visibility and arrow endpoints.
     * @param targetVisibleUnits Sequence of units for which the active movement target can be displayed.
     * */
    internal fun updateMovementOverlay(gameView: GameView, targetVisibleUnits: Sequence<MapUnitView>) {
        val tileMapView = gameView.tileMapView
        val selectedUnit = worldScreen.bottomUnitTable.selectedUnit
        for (unitView in gameView.getUnitsWithVisibleMovementHistory()) {
            val movementMemories = unitView.getMovementMemories()
            if (movementMemories.isEmpty()) continue
            if (selectedUnit != null && selectedUnit != unitView) continue // When selecting a unit, show only arrows of that unit
            val stepIter = movementMemories.iterator()
            var previous = stepIter.next()
            while (stepIter.hasNext()) {
                val next = stepIter.next()
                val fromTileView = tileMapView.getTile(previous.position)
                val toTileView = tileMapView.getTile(next.position)
                if (fromTileView != null && toTileView != null) addArrow(fromTileView, toTileView, next.type)
                previous = next
            }
            val fromTileView = tileMapView.getTile(previous.position)
            val unitTileView = tileMapView.getTile(unitView.getTile().position())
            if (fromTileView != null && unitTileView != null) addArrow(fromTileView, unitTileView, unitView.getMostRecentMoveType())
        }
        for (unitView in targetVisibleUnits) {
            if (!unitView.isMoving())
                continue
            val toTileView = unitView.getMovementDestination()
            val fromTileView = tileMapView.getTile(unitView.getTile().position()) ?: continue
            addArrow(fromTileView, toTileView, MiscArrowTypes.UnitMoving)
        }
        for ((from, to) in gameView.getVisibleAttacks()) {
            if (selectedUnit != null
                && selectedUnit.getTile().position() != from
                && selectedUnit.getTile().position() != to) continue
            val fromTileView = tileMapView.getTile(from) ?: continue
            val toTileView = tileMapView.getTile(to) ?: continue
            addArrow(fromTileView, toTileView, MiscArrowTypes.UnitHasAttacked)
        }
    }


    var blinkAction: Action? = null

    /** Scrolls the world map to specified coordinates.
     * @param vector Position to center on
     * @param immediately Do so without animation
     * @param selectUnit Select a unit at the destination
     * @return `true` if scroll position was changed, `false` otherwise
     */
    fun setCenterPosition(vector: HexCoord, immediately: Boolean = false, selectUnit: Boolean = true, forceSelectUnit: MapUnitView? = null): Boolean {
        val tileGroup = tileGroups.values.firstOrNull { it.tileView.position() == vector } ?: return false
        selectedTile = tileGroup.tileView
        if (selectUnit || forceSelectUnit != null)
            worldScreen.bottomUnitTable.tileSelected(selectedTile!!, forceSelectUnit)

        // The Y axis of [scrollY] is inverted - when at 0 we're at the top, not bottom - so we invert it back.
        if (!scrollTo(tileGroup.x + tileGroup.width / 2, maxY - (tileGroup.y + tileGroup.width / 2), immediately))
            return false

        removeAction(blinkAction) // so we don't have multiple blinks at once
        blinkAction = Actions.repeat(3, Actions.sequence(
                Actions.run { tileGroup.layerOverlay.hideHighlight()},
                Actions.delay(.3f),
                Actions.run { tileGroup.layerOverlay.showHighlight()},
                Actions.delay(.3f)
        ))
        addAction(blinkAction) // Don't set it on the group because it's an actionless group

        worldScreen.shouldUpdate = true
        return true
    }

    override fun zoom(zoomScale: Float) {
        super.zoom(zoomScale)
        clampCityButtonSize()
    }

    /** We don't want the city buttons becoming too large when zooming out */
    private fun clampCityButtonSize() {
        if (projection3D != null) return // scales them itself
        // use scaleX instead of zoomScale itself, because zoomScale might have been outside minZoom..maxZoom and thus not applied
        val clampedCityButtonZoom = 1 / scaleX
        if (clampedCityButtonZoom >= 1) {
            for (tileGroup in tileGroups.values) {
                tileGroup.layerCityButton.setButtonTransform(false) // save rendering time at normal zoom
            }
        } else if (clampedCityButtonZoom >= minZoom) {
            for (tileGroup in tileGroups.values) {
                // ONLY set those groups that have active city buttons as transformable!
                // This is massively framerate-improving!
                if (tileGroup.layerCityButton.hasButton())
                    tileGroup.layerCityButton.setButtonTransform(true)
                tileGroup.layerCityButton.setButtonScale(clampedCityButtonZoom)
            }
        }
    }

    fun removeUnitActionOverlay() {
        for (overlay in unitActionOverlays)
            overlay.remove()
        unitActionOverlays.clear()
    }

    override fun reloadMaxZoom() {
        projection3D?.let {
            val range = it.getScaleRange(stage?.height ?: worldScreen.stage.height)
            maxZoom = range.endInclusive
            // Seeing a wrapping map twice would leave one of the copies without units and cities
            val wrapLimit = if (continuousScrollingX) worldScreen.stage.width / maxX else 0f
            minZoom = max(range.start, wrapLimit).coerceAtMost(maxZoom)
            return zoom(sqrt(range.start * range.endInclusive))
        }

        val maxWorldZoomOut = UncivGame.Current.settings.maxWorldZoomOut
        val mapRadius = tileMap.mapParameters.mapSize.radius

        // Limit max zoom out by the map width
        val enableZoomLimit = (mapRadius < 21 && maxWorldZoomOut < 3f) || (mapRadius > 20 && maxWorldZoomOut < 4f)

        if (enableZoomLimit) {
            // For world-wrap we limit minimal possible zoom to content width + some extra offset
            // to hide one column of tiles so that the player doesn't see it teleporting from side to side
            val pad = if (continuousScrollingX) width / mapRadius * 0.7f else 0f
            minZoom = max(
                (width + pad) * scaleX / maxX,
                1f / maxWorldZoomOut
            )// add some extra padding offset

            // If the window becomes too wide and minZoom > maxZoom, we cannot zoom
            maxZoom = max(2f * minZoom, maxWorldZoomOut)
        }
        else
            super.reloadMaxZoom()
    }

    override fun toMapDirection(deltaX: Float, deltaY: Float) =
        projection3D?.toMapDirection(deltaX, deltaY) ?: super.toMapDirection(deltaX, deltaY)

    override fun beforeCursorZoom(cursorStagePos: Vector2, currentZoom: Float): Vector2? =
        projection3D?.unprojectGroundAt(cursorStagePos.x, cursorStagePos.y, currentZoom)

    override fun adjustScrollAfterCursorZoom(
        oldZoom: Float,
        newZoom: Float,
        cursorStagePos: Vector2,
        anchorBefore: Vector2?
    ) {
        val proj = projection3D
        if (proj != null) {
            if (anchorBefore == null) return
            val anchorAfter = proj.unprojectGroundAt(cursorStagePos.x, cursorStagePos.y, newZoom) ?: return
            val targetCam = proj.getCameraPosition().add(anchorBefore.x - anchorAfter.x, anchorBefore.y - anchorAfter.y)
            val newScroll = proj.getScrollPosition(targetCam)
            scrollTo(newScroll.x, newScroll.y, true)
            return
        }
        super.adjustScrollAfterCursorZoom(oldZoom, newZoom, cursorStagePos, anchorBefore)
    }

    override fun dragged(deltaX: Float, deltaY: Float, button: Int) {
        val projection3D = projection3D
        if (projection3D == null || button != Input.Buttons.MIDDLE) return super.dragged(deltaX, deltaY, button)
        projection3D.rotateBy(deltaX * ROTATION_PER_PIXEL * scaleX)
    }

    override fun restrictX(deltaX: Float): Float {
        var result = scrollX - deltaX
        if (worldScreen.selectedGameView.spectatorMode) return result

        val exploredRegion = worldScreen.selectedGameView.civView.getCiv().exploredRegion
        if (exploredRegion.shouldRecalculateCoords()) exploredRegion.calculateStageCoords(maxX, maxY)
        if (!exploredRegion.shouldRestrictX()) return result

        val leftX = exploredRegion.getLeftX()
        val rightX = exploredRegion.getRightX()

        if (deltaX < 0 && scrollX <= rightX && result > rightX)
            result = rightX
        else if (deltaX > 0 && scrollX >= leftX && result < leftX)
            result = leftX

        return result
    }

    override fun restrictY(deltaY: Float): Float {
        var result = scrollY + deltaY
        if (worldScreen.selectedGameView.spectatorMode) return result

        val exploredRegion = worldScreen.selectedGameView.civView.getCiv().exploredRegion
        if (exploredRegion.shouldRecalculateCoords()) exploredRegion.calculateStageCoords(maxX, maxY)

        val topY = exploredRegion.getTopY()
        val bottomY = exploredRegion.getBottomY()

        if (result < topY) result = topY
        else if (result > bottomY) result = bottomY

        return result
    }

    override fun draw(batch: Batch?, parentAlpha: Float) {
        projection3D?.drawLandscape(batch!!)
        super.draw(batch, parentAlpha)
    }

    // For debugging purposes
    override fun act(delta: Float) = super.act(delta)
    override fun clear() = super.clear()

    internal companion object {
        /** In radians, for dragging the 3D map */
        const val ROTATION_PER_PIXEL = 0.005f
    }
}
