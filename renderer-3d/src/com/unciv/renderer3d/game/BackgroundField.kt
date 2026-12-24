package com.unciv.renderer3d.game

import com.unciv.renderer3d.terrain.TerrainField
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor

/**
 * Creates the [TerrainField] of the latest [MapSnapshot] in the background.
 *
 * With several threads, an older one can be finished after a newer one, so results are matched to what they were made from.
 *
 * @param onResult Called from the executor's threads whenever [poll] may have something new
 */
class BackgroundField(private val executor: Executor, private val onResult: () -> Unit = {}) {
    private class Result(val snapshot: MapSnapshot, val field: TerrainField)
    private val results = ConcurrentLinkedQueue<Result>()

    fun request(snapshot: MapSnapshot) = executor.execute {
        results += Result(snapshot, TerrainField(snapshot))
        onResult()
    }

    /** @return the field for exactly this [snapshot] if it has been finished since the last call. Drops all others. */
    fun poll(snapshot: MapSnapshot): TerrainField? {
        var found: TerrainField? = null
        while (true) {
            val result = results.poll() ?: return found
            if (result.snapshot === snapshot) found = result.field
        }
    }
}
