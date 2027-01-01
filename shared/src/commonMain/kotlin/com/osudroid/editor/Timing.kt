package com.osudroid.editor

import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.document.EditorTimingPoint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

/*
 * Changing the timing of a beatmap, with the objects on it, and putting them back on the beats.
 */

// Times are in whole milliseconds, so what's on a beat may be this far from it.
private const val SNAP_TOLERANCE = 1.0

/**
 * This document with the timing change [point] in place of the one with its id. With [movesObjects], what's on its beats
 * stays on them: the objects, the breaks and the other timing points until the next timing change, and those before the
 * first one, whose beats are counted from it.
 */
fun BeatmapDocument.withTiming(point: EditorTimingPoint, movesObjects: Boolean): BeatmapDocument {
    val previous = timingPoint(point.id)
    if (!movesObjects || previous == null || !previous.isTimingChange || previous.beatLength <= 0 || point.beatLength <= 0) {
        return withTimingPoint(point)
    }
    if (previous.time == point.time && previous.beatLength == point.beatLength) {
        return withTimingPoint(point)
    }

    val start = if (timingPoints.first { it.isTimingChange }.id == point.id) Double.NEGATIVE_INFINITY else previous.time - SNAP_TOLERANCE
    val end = timingChangeAfter(previous.time)?.time?.minus(SNAP_TOLERANCE) ?: Double.POSITIVE_INFINITY

    fun move(time: Double): Double {
        if (time < start || time >= end) {
            return time
        }
        // From the exact part of the beat it's on, for changes one after another not to add up what's rounded.
        val beats = beatsOf(time, previous)
        return round(point.time + beats * point.beatLength)
    }

    val moved = hitObjects.map { hitObject ->
        val shape = hitObject.shape
        hitObject.copy(
            time = move(hitObject.time),
            shape = if (shape is EditorHitObject.Spinner && hitObject.time in start..<end) EditorHitObject.Spinner(round(point.time + beatsOf(shape.endTime, previous) * point.beatLength)) else shape
        )
    }
    val points = timingPoints.map {
        when {
            it.id == point.id -> point
            it.isTimingChange -> it
            // As it was with the change itself, which may not be in whole milliseconds.
            it.time == previous.time -> it.copy(time = point.time)
            else -> it.copy(time = move(it.time))
        }
    }

    return copy(hitObjects = moved.sortedBy { it.time }, timingPoints = points.sortedBy { it.time })
        .withBreaks(breaks.map { it.copy(start = move(it.start), end = move(it.end)) })
}

// How many beats after [change] a time is, exactly the part of a beat it's on if it's on one.
private fun beatsOf(time: Double, change: EditorTimingPoint): Double {
    val beats = (time - change.time) / change.beatLength

    for (divisor in BEAT_DIVISORS) {
        val snapped = round(beats * divisor) / divisor
        if (abs(snapped - beats) * change.beatLength <= SNAP_TOLERANCE) {
            return snapped
        }
    }
    return beats
}

/**
 * Whether [time] is on a part of a beat that the editor can snap to.
 */
fun BeatmapDocument.isSnapped(time: Double): Boolean = BEAT_DIVISORS.any { abs(snapTime(time, it) - time) <= SNAP_TOLERANCE }

/**
 * This document with everything that isn't on a part of a beat moved to the closest [divisor]th of one: the objects, the ends
 * of sliders and spinners, and the points that change the slider velocity. What's on any part of a beat stays.
 */
fun BeatmapDocument.resnapped(divisor: Int): BeatmapDocument {
    fun snap(time: Double) = if (isSnapped(time)) time else snapTime(time, divisor)

    val points = timingPoints.map { if (it.isTimingChange) it else it.copy(time = snap(it.time)) }
    val withPoints = if (points == timingPoints) this else copy(timingPoints = points.sortedBy { it.time })

    val objects = hitObjects.map { hitObject ->
        val time = snap(hitObject.time)

        val shape = when (val shape = hitObject.shape) {
            is EditorHitObject.Circle -> shape
            is EditorHitObject.Spinner -> EditorHitObject.Spinner(max(stepTime(time, divisor, forward = true), snap(shape.endTime)))
            is EditorHitObject.Slider -> {
                val slide = (endTimeOf(hitObject) - hitObject.time) / shape.slides
                if (isSnapped(hitObject.time + slide)) {
                    shape
                } else {
                    val step = withPoints.snapLengthStep(time, divisor)
                    shape.copy(length = max(1.0, round(shape.length / step)) * step)
                }
            }
        }
        if (time == hitObject.time && shape == hitObject.shape) hitObject else hitObject.copy(time = time, shape = shape)
    }

    return if (objects == withPoints.hitObjects) withPoints else withPoints.copy(hitObjects = objects.sortedBy { it.time })
}

/**
 * Works out the timing of a song from the player's taps, one on each beat.
 */
class TapTempo {

    private val taps = ArrayList<Double>()

    val count: Int
        get() = taps.size

    /**
     * The length of a beat in milliseconds, `null` until there are [MIN_TAPS] taps.
     */
    var beatLength: Double? = null
        private set

    /**
     * The time of a beat, in milliseconds, which takes every tap into account.
     */
    var beatTime = 0.0
        private set

    /**
     * Adds a tap at [time], in milliseconds of the song. One long after the last, or before it, starts over.
     */
    fun tap(time: Double) {
        val last = taps.lastOrNull()
        if (last != null && (time <= last || time - last > MAX_INTERVAL)) {
            reset()
        }
        taps += time
        calculate()
    }

    fun reset() {
        taps.clear()
        beatLength = null
    }

    // The line closest to all the taps: a single one that's late changes little.
    private fun calculate() {
        if (taps.size < MIN_TAPS) {
            return
        }

        // A beat that wasn't tapped is still counted.
        val intervals = taps.zipWithNext { a, b -> b - a }.sorted()
        val typical = intervals[intervals.size / 2]
        var beat = 0
        val beats = listOf(0) + taps.zipWithNext { a, b ->
            beat += max(1, round((b - a) / typical).toInt())
            beat
        }

        val meanBeat = beats.average()
        val meanTime = taps.average()
        val slope = beats.indices.sumOf { (beats[it] - meanBeat) * (taps[it] - meanTime) } / beats.sumOf { (it - meanBeat) * (it - meanBeat) }

        // Most songs have a whole number of beats a minute, and the more taps, the less they can be wrong.
        val bpm = 60000 / slope
        val tolerance = if (taps.size < CONFIDENT_TAPS) 0.5 else 0.25
        val length = 60000 / (if (abs(bpm - round(bpm)) <= tolerance) round(bpm) else round(bpm * 100) / 100)

        beatLength = length
        beatTime = meanTime - meanBeat * length
    }

    companion object {

        /**
         * The fewest taps a tempo is worked out from.
         */
        const val MIN_TAPS = 4

        private const val CONFIDENT_TAPS = 24

        // Between two taps, in milliseconds: 30 BPM.
        private const val MAX_INTERVAL = 2000.0
    }
}

/**
 * This timing change with the tempo of [tempo], its time the closest to where it was that's on the beats tapped.
 */
fun EditorTimingPoint.withTempo(tempo: TapTempo): EditorTimingPoint {
    val beatLength = tempo.beatLength ?: return this
    val beats = round((time - tempo.beatTime) / beatLength)

    return copy(time = round(tempo.beatTime + beats * beatLength), beatLength = beatLength)
}
