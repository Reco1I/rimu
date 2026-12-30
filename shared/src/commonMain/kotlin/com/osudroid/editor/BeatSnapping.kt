package com.osudroid.editor

import com.osudroid.beatmaps.sections.BeatmapControlPoints
import com.osudroid.editor.document.BeatmapDocument
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round

/**
 * The divisions of a beat that times can be snapped to.
 */
val BEAT_DIVISORS: IntArray
    get() = BeatmapControlPoints.PREDEFINED_DIVISORS

// Times are kept in whole milliseconds, as osu! writes them, so one may be this far from the exact snap it's at.
private const val ROUNDING_TOLERANCE = 1.0

/**
 * The time closest to [time] on a [divisor]th of a beat, in whole milliseconds. That of the next timing change when
 * it's closer: beats start over there.
 */
fun BeatmapDocument.snapTime(time: Double, divisor: Int): Double {
    val start = timingChangeAt(time)?.time ?: 0.0
    val step = beatLengthAt(time) / divisor
    val snapped = start + round((time - start) / step) * step

    val next = timingChangeAfter(time)?.time
    if (next != null && (snapped > next || abs(next - time) < abs(snapped - time))) {
        return round(next)
    }
    return round(snapped)
}

/**
 * The first time on a [divisor]th of a beat after [time], or the last one before it when not [forward].
 */
fun BeatmapDocument.stepTime(time: Double, divisor: Int, forward: Boolean): Double {
    if (forward) {
        val start = timingChangeAt(time)?.time ?: 0.0
        val step = beatLengthAt(time) / divisor
        val stepped = start + (floor((time + ROUNDING_TOLERANCE - start) / step) + 1) * step

        val next = timingChangeAfter(time + ROUNDING_TOLERANCE)?.time
        return round(if (next != null && next < stepped) next else stepped)
    }

    // The beats before a timing change are of the one before it.
    val before = time - ROUNDING_TOLERANCE
    val start = timingChangeAt(before)?.time ?: 0.0
    val step = beatLengthAt(before) / divisor

    return round(start + (ceil((before - start) / step) - 1) * step)
}

/**
 * Calls [action] with each [divisor]th of a beat between [from] and [to], and which one it is counting from the start
 * of its timing change: a beat starts at the multiples of the divisor.
 */
inline fun BeatmapDocument.forEachSnap(from: Double, to: Double, divisor: Int, action: (time: Double, index: Int, meter: Int) -> Unit) {
    var time = from

    while (time <= to) {
        val change = timingChangeAt(time)
        val start = change?.time ?: 0.0
        val step = beatLengthAt(time) / divisor
        val end = minOf(to, timingChangeAfter(time)?.time ?: Double.POSITIVE_INFINITY)

        var index = ceil((time - start) / step - 1e-6).toInt()
        while (true) {
            val snap = start + index * step
            // The next timing change has a snap of its own at its start.
            if (snap > end || snap == end && end < to) {
                break
            }
            action(snap, index, change?.meter ?: 4)
            index++
        }

        if (end >= to) {
            break
        }
        time = end
    }
}
