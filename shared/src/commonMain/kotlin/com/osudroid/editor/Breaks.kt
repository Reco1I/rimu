package com.osudroid.editor

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import kotlin.math.round

/**
 * A break of a beatmap, from [start] to [end] in milliseconds.
 */
data class EditorBreak(val start: Double, val end: Double) {
    val duration
        get() = end - start
}

// The shortest break of osu!'s editor, in milliseconds.
internal const val MIN_BREAK_DURATION = 650.0

// How long after an object a break starts, in milliseconds, as osu!'s editor leaves.
private const val TIME_BEFORE_BREAK = 200.0

private fun isBreak(line: String) = line.startsWith("2,") || line.startsWith("Break,")

// Reads the breaks of the file, in the order they start.
internal fun BeatmapDocument.readBreaks(): List<EditorBreak> {
    val events = sections.firstOrNull { it.name == DocumentSection.EVENTS } ?: return emptyList()
    return events.lines.filter(::isBreak).mapNotNull { line ->
        val fields = line.split(',')
        val start = fields.getOrNull(1)?.trim()?.toDoubleOrNull() ?: return@mapNotNull null
        val end = fields.getOrNull(2)?.trim()?.toDoubleOrNull() ?: return@mapNotNull null
        EditorBreak(start + timeOffset, end + timeOffset)
    }.sortedBy { it.start }
}

/**
 * This document with [breaks] instead of the ones it has.
 */
fun BeatmapDocument.withBreaks(breaks: List<EditorBreak>): BeatmapDocument {
    if (breaks == this.breaks) {
        return this
    }
    val lines = breaks.sortedBy { it.start }.map { "2,${round(it.start - timeOffset).toLong()},${round(it.end - timeOffset).toLong()}" }

    val index = sections.indexOfFirst { it.name == DocumentSection.EVENTS }
    if (index < 0) {
        return withNewSection(DocumentSection(DocumentSection.EVENTS, lines + ""))
    }

    val events = sections[index]
    // Where the first was, otherwise under osu!'s own comment for them.
    val first = events.lines.indexOfFirst(::isBreak)
    val kept = events.lines.filterNot(::isBreak).toMutableList()
    val at = when {
        first >= 0 -> first
        else -> kept.indexOfFirst { it.startsWith("//Break") }.takeIf { it >= 0 }?.plus(1) ?: (kept.indexOfLast { it.isNotBlank() } + 1)
    }
    kept.addAll(at, lines)

    return copy(sections = sections.toMutableList().also { it[index] = events.copy(lines = kept) })
}

/**
 * The break that's at [time], `null` for none.
 */
fun BeatmapDocument.breakAt(time: Double): EditorBreak? = breaks.firstOrNull { time >= it.start && time <= it.end }

/**
 * The longest break there can be at [time]: from a moment after the object before it until the next one starts to show. `null`
 * if there isn't room for it, or there's one already.
 */
fun BeatmapDocument.availableBreakAt(time: Double): EditorBreak? {
    // Before the first object and after the last there's nothing to rest from.
    val next = hitObjects.indexOfFirst { it.time > time }
    if (next <= 0) {
        return null
    }

    val preempt = BeatmapDifficulty.difficultyRange(approachRate, HitObject.PREEMPT_MAX, HitObject.PREEMPT_MID, HitObject.PREEMPT_MIN)
    val available = EditorBreak(
        start = round(endTimeOf(hitObjects[next - 1]) + TIME_BEFORE_BREAK),
        end = round(hitObjects[next].time - preempt)
    )
    return available.takeIf { it.duration >= MIN_BREAK_DURATION && breaks.none { other -> other.start < it.end && other.end > it.start } }
}

private val BeatmapDocument.approachRate: Double
    get() = (this[DocumentSection.DIFFICULTY, "ApproachRate"] ?: this[DocumentSection.DIFFICULTY, "OverallDifficulty"])?.toDoubleOrNull()?.coerceIn(0.0, 10.0) ?: 5.0
