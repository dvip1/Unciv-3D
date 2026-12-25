package com.unciv.renderer3d.game

import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Asks for frames at a moderate rate while nothing but idle movement needs them. Goes by time, so it does not matter how fast the display is,
 * nor how many other frames there are: each one puts off the next that is asked for.
 *
 * Without [next] there won't be any more, so it stops by itself when the map is not drawn because of another screen.
 *
 * @param schedule Runs something once, after a number of nanoseconds
 */
class FramePacer(private val schedule: (Long, () -> Unit) -> Future<*>, private val requestFrame: () -> Unit) {
    private var pending: Future<*>? = null

    /** To be called in every frame that is to be followed by another one
     *  @param elapsed Nanoseconds since the start of this frame */
    fun next(elapsed: Long) {
        stop()
        pending = schedule((INTERVAL - elapsed).coerceAtLeast(MIN_PAUSE), requestFrame)
    }

    fun stop() {
        pending?.cancel(false)
        pending = null
    }

    companion object {
        /** Somewhat less than 1/30 s, as the main loop only looks for requests every 1/60 s */
        val INTERVAL = TimeUnit.MILLISECONDS.toNanos(30)
        /** Leaves slow machines time for other things */
        val MIN_PAUSE = TimeUnit.MILLISECONDS.toNanos(8)
    }
}
