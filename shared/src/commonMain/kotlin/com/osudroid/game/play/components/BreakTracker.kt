package com.osudroid.game.play.components

import com.osudroid.ui.game.overlays.BreakOverlay
import com.osudroid.beatmaps.timings.BreakPeriod

/**
 * Starts and ends the breaks of a play as it goes on, shown by [animator].
 *
 * @param onBreakStart Called as a break starts.
 * @param onBreakEnd Called as a break ends.
 */
class BreakTracker(
    private val breakPeriods: Array<BreakPeriod>,
    private val animator: BreakOverlay,
    private val onBreakStart: () -> Unit,
    private val onBreakEnd: () -> Unit
) {
    // The next break to start.
    private var index = 0

    /**
     * Starts the next break once [time], in seconds, reached it, or ends the one shown once it's over.
     */
    fun update(time: Float) {
        if (index < breakPeriods.size) {
            if (!animator.isBreak() && breakPeriods[index].startTime / 1000 <= time) {
                val period = breakPeriods[index++]

                // From the time into it, as after a rewind into the break.
                animator.init(period.duration / 1000, (time - period.startTime / 1000).coerceAtLeast(0f))
                onBreakStart()
            }
        }

        if (animator.isOver()) {
            onBreakEnd()
        }
    }

    /**
     * Moves to [timeMs], in milliseconds, as a seek does: the break it's in is shown from there.
     *
     * @return Whether [timeMs] is in a break.
     */
    fun seekTo(timeMs: Float): Boolean {
        index = 0

        while (index < breakPeriods.size && breakPeriods[index].endTime <= timeMs) {
            index++
        }

        animator.reset()

        if (index < breakPeriods.size) {
            val period = breakPeriods[index]

            if (period.startTime <= timeMs && timeMs < period.endTime) {
                val elapsedTime = ((timeMs - period.startTime) / 1000.0).toFloat()

                animator.init(period.duration / 1000f, elapsedTime)
                index++
                return true
            }
        }

        return false
    }

    /**
     * Goes back to [time], in seconds, as a rewind does: the break shown is taken out, and the break [time] is in, or
     * the next one, starts on the next [update].
     */
    fun rewindTo(time: Float) {
        index = 0
        while (index < breakPeriods.size && breakPeriods[index].endTime / 1000 <= time) {
            index++
        }

        if (animator.isBreak()) {
            animator.reset()
        }
    }

    /**
     * Goes back to the first break, as the attempt starts again.
     */
    fun reset() {
        index = 0
    }
}
