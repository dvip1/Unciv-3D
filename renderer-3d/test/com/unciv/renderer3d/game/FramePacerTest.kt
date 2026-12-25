package com.unciv.renderer3d.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Future

class FramePacerTest {
    private class Timer(val due: Long, val action: () -> Unit) { val future = CompletableFuture<Unit>() }

    /** Simulated time in nanoseconds */
    private var now = 0L
    private val timers = ArrayList<Timer>()
    private var isRequested = false
    private val pacer = FramePacer({ nanos, action -> Timer(now + nanos, action).also { timers += it }.future as Future<*> }) { isRequested = true }

    /** Runs a main loop like that of libGDX, returning the number of frames
     *  @param wantsMore Called in every frame
     *  @param pause How long it sleeps after not drawing */
    private fun run(seconds: Int, frameTime: Long, pause: Long = 16_666_667, input: (Long) -> Boolean = { false }, wantsMore: () -> Boolean): Int {
        val end = now + seconds * 1_000_000_000L
        var frames = 0
        isRequested = true
        while (now < end) {
            for (timer in timers.toList()) if (timer.future.isCancelled) timers -= timer else if (timer.due <= now) { timers -= timer; timer.action() }
            if (input(now)) isRequested = true
            if (!isRequested) { now += pause; continue }
            isRequested = false
            frames++
            now += frameTime
            if (wantsMore()) pacer.next(frameTime) else pacer.stop()
        }
        return frames
    }

    @Test
    fun `about 30 frames per second, however fast these are`() {
        for (milliseconds in 1L..20L) {
            val rate = run(10, milliseconds * 1_000_000) { true } / 10f
            assertTrue("$rate frames per second when each takes $milliseconds ms", rate in 20f..34f)
        }
    }

    @Test
    fun `a fast main loop does not make for more frames`() {
        val rate = run(10, 1_000_000, pause = 1_000_000) { true } / 10f
        assertTrue("$rate frames per second", rate in 28f..35f)
    }

    @Test
    fun `frames for other reasons come at once and add no others`() {
        assertEquals(1000, run(10, 10_000_000, input = { true }) { true })
        assertTrue("Only one is ever waiting: ${timers.size}", timers.count { !it.future.isCancelled } <= 1)
    }

    @Test
    fun `nothing after stopping`() {
        assertEquals(1, run(10, 5_000_000) { false })
        run(1, 5_000_000) { true }
        pacer.stop()
        isRequested = false
        now += 1_000_000_000
        assertTrue(timers.all { it.future.isCancelled })
    }
}
