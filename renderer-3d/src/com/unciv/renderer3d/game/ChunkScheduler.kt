package com.unciv.renderer3d.game

import com.unciv.renderer3d.terrain.ChunkData
import com.unciv.renderer3d.terrain.ChunkKey
import com.unciv.renderer3d.terrain.ChunkMesher
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor

/** Where [ChunkScheduler] delivers to */
interface ChunkTarget {
    fun clear(wrapColumns: Int)
    /** Replaces what was there for the same key */
    fun put(key: Any, parts: List<ChunkData>)
    fun remove(key: Any)
}

/**
 * Keeps the chunks of a [ChunkTarget] up to date with the latest [MapSnapshot].
 *
 * Meshes are built by [executor], everything else must happen on one thread. Chunks remain as they are until their replacement is ready.
 *
 * @param maxRunning Number of jobs to hand to the [executor] at once
 * @param onResult Called from the executor's threads whenever [update] has something to do
 */
class ChunkScheduler(
    private val target: ChunkTarget,
    private val executor: Executor,
    private val maxRunning: Int,
    private val onResult: () -> Unit = {}
) {
    private class Result(val key: Any, val hash: Long, val epoch: Int, val parts: List<ChunkData>, val error: Throwable?)

    private var snapshot = MapSnapshot.EMPTY
    /** By [ChunkKey] or [PARCHMENT], as are the following */
    private var wanted: Map<Any, Long> = emptyMap()
    private val built = HashMap<Any, Long>()
    private val running = HashMap<Any, Long>()
    /** To ignore what was started before [clear] */
    private var epoch = 0
    private val results = ConcurrentLinkedQueue<Result>()

    /** A mesher is expensive to create and can't be shared */
    private class Worker(val snapshot: MapSnapshot) {
        val mesher = ChunkMesher(snapshot)
        val hexes = mesher.chunks()
    }
    private val worker = ThreadLocal<Worker?>()

    val isBusy get() = running.isNotEmpty() || built != wanted

    /** Forgets everything, so nothing of the previous map stays visible */
    fun clear(wrapColumns: Int) {
        epoch++
        snapshot = MapSnapshot.EMPTY
        wanted = emptyMap()
        built.clear()
        running.clear()
        target.clear(wrapColumns)
    }

    /** @return Number of chunks that have to be rebuilt */
    fun setMap(map: MapSnapshot): Int {
        val hashes = ChunkHashes(map)
        snapshot = map
        wanted = HashMap<Any, Long>(hashes.chunks).apply { if (map.explored.isNotEmpty()) put(PARCHMENT, hashes.parchment) }
        for (key in built.keys - wanted.keys) {
            target.remove(key)
            built.remove(key)
        }
        return wanted.count { built[it.key] != it.value }
    }

    /**
     * Call once per frame.
     * @param budgetNanos Stop accepting results after this time. At least one is always processed.
     * @param distance Chunks where this is lowest get built first
     */
    fun update(budgetNanos: Long, distance: (ChunkKey) -> Float) {
        val start = System.nanoTime()
        do {
            val result = results.poll() ?: break
            if (result.epoch != epoch) continue
            running.remove(result.key)
            result.error?.let { throw IllegalStateException("Could not build ${result.key}", it) }
            // The map may have changed in the meantime
            if (wanted[result.key] != result.hash) continue
            target.put(result.key, result.parts)
            built[result.key] = result.hash
        } while (System.nanoTime() - start < budgetNanos)
        startJobs(distance)
    }

    private fun startJobs(distance: (ChunkKey) -> Float) {
        if (running.size >= maxRunning || built == wanted) return
        val pending = wanted.filter { (key, hash) -> built[key] != hash && key !in running }
        // On an empty map, parchment comes first. Later its replacement comes last,
        // as the old one covers the ground below newly explored tiles until they are ready.
        val isInitial = built.isEmpty()
        val ordered = pending.keys.filterIsInstance<ChunkKey>().sortedBy(distance)
        val candidates = when {
            PARCHMENT !in pending -> ordered
            isInitial -> listOf(PARCHMENT) + ordered
            ordered.isEmpty() && running.isEmpty() || PARCHMENT !in built -> ordered + PARCHMENT
            else -> ordered
        }
        for (key in candidates.take(maxRunning - running.size)) start(key, pending.getValue(key))
    }

    private fun start(key: Any, hash: Long) {
        running[key] = hash
        val snapshot = snapshot
        val epoch = epoch
        executor.execute {
            val result = try {
                Result(key, hash, epoch, build(snapshot, key), null)
            } catch (ex: Throwable) { // Including OutOfMemoryError, or we'd wait for this chunk forever
                Result(key, hash, epoch, emptyList(), ex)
            }
            results += result
            onResult()
        }
    }

    private fun build(snapshot: MapSnapshot, key: Any): List<ChunkData> {
        val worker = worker.get()?.takeIf { it.snapshot === snapshot } ?: Worker(snapshot).also { worker.set(it) }
        if (key === PARCHMENT) return worker.mesher.buildParchment()
        val hexes = worker.hexes[key] ?: return emptyList()
        return listOf(worker.mesher.build(hexes))
    }

    companion object {
        /** Key for the surroundings of the explored area */
        val PARCHMENT = object { override fun toString() = "parchment" }
    }
}
