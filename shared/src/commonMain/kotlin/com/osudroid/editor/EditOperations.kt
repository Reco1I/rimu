package com.osudroid.editor

import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.game.Playfield
import com.reco1l.verktex.data.Vec2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/*
 * What the editor does to a beatmap: each gives the document changed, for BeatmapEditor.edit.
 */

/**
 * Changes each of the objects of [ids] with [change].
 */
inline fun BeatmapDocument.updateHitObjects(ids: Set<Int>, change: (EditorHitObject) -> EditorHitObject): BeatmapDocument =
    withHitObjects(ids.mapNotNull { hitObject(it) }.map(change))

/**
 * Moves the objects of [ids] by [delta], or as far as they all stay in the playfield. Spinners are always in its
 * centre.
 */
fun BeatmapDocument.moveInPlayfield(ids: Set<Int>, delta: Vec2): BeatmapDocument {
    val moved = ids.mapNotNull { hitObject(it) }.filter { it.shape !is EditorHitObject.Spinner }
    if (moved.isEmpty()) {
        return this
    }

    fun clamp(delta: Float, positions: List<Float>, size: Float): Float {
        // Objects that are already out of the playfield can be moved back, but not further away.
        val low = min(0f, -positions.min())
        val high = max(0f, size - positions.max())
        return delta.coerceIn(low, high)
    }

    val clamped = Vec2(
        clamp(delta.x, moved.map { it.position.x }, Playfield.WIDTH),
        clamp(delta.y, moved.map { it.position.y }, Playfield.HEIGHT)
    )
    return withHitObjects(moved.map { it.copy(position = it.position + clamped) })
}

/**
 * Moves the objects of [ids] by [delta] milliseconds, none before the start of the song.
 */
fun BeatmapDocument.moveInTime(ids: Set<Int>, delta: Double): BeatmapDocument {
    val first = ids.mapNotNull { hitObject(it) }.minOfOrNull { it.time } ?: return this
    val clamped = max(delta, -first)

    return updateHitObjects(ids) { it.movedInTime(clamped) }
}

/**
 * Adds an object at [position] and [time], in whole milliseconds.
 */
fun BeatmapDocument.addHitObject(time: Double, position: Vec2, shape: EditorHitObject.Shape, isNewCombo: Boolean = false): BeatmapDocument =
    withHitObjects(listOf(EditorHitObject(nextId, round(time), position, shape, isNewCombo)))

/**
 * Adds a slider from [head] through [points], in the playfield, its curve through three points a circle's arc.
 */
fun BeatmapDocument.addSlider(time: Double, head: Vec2, points: List<Vec2>, divisor: Int, pathType: SliderPathType, isNewCombo: Boolean = false): BeatmapDocument {
    val slider = EditorHitObject.Slider(pathType, emptyList(), slides = 1, length = 0.0)
        .withAnchors(points.map { it - head }, this, time, divisor)

    return addHitObject(time, head, slider, isNewCombo)
}

/**
 * Adds a spinner from [time] to [endTime].
 */
fun BeatmapDocument.addSpinner(time: Double, endTime: Double): BeatmapDocument =
    addHitObject(time, Vec2(Playfield.WIDTH / 2f, Playfield.HEIGHT / 2f), EditorHitObject.Spinner(round(endTime)), isNewCombo = true)

/**
 * This document with its breaks only where there are no objects: those with objects in them now are cut to the
 * longest part left, or taken out when it's too short. The breaks are the beatmap's otherwise, the game doesn't make
 * any.
 */
fun BeatmapDocument.withBreaksBetweenObjects(): BeatmapDocument {
    val index = sections.indexOfFirst { it.name == DocumentSection.EVENTS }
    if (index < 0) {
        return this
    }
    val events = sections[index]

    val lines = events.lines.mapNotNull { line ->
        val fields = line.split(',')
        if (fields.size < 3 || fields[0].trim() != "2" && fields[0].trim() != "Break") {
            return@mapNotNull line
        }
        // Old beatmaps' times are shifted, those of the objects aren't.
        val start = fields[1].trim().toDoubleOrNull()?.plus(timeOffset) ?: return@mapNotNull line
        val end = fields[2].trim().toDoubleOrNull()?.plus(timeOffset) ?: return@mapNotNull line

        val inside = hitObjects.filter { it.time < end && endTimeOf(it) > start }
        if (inside.isEmpty()) {
            return@mapNotNull line
        }

        // The parts of the break before, between and after the objects.
        var from = start
        var longest = start to start
        for (hitObject in inside) {
            if (hitObject.time - from > longest.second - longest.first) {
                longest = from to hitObject.time
            }
            from = max(from, endTimeOf(hitObject))
        }
        if (end - from > longest.second - longest.first) {
            longest = from to end
        }

        if (longest.second - longest.first < MIN_BREAK_DURATION) null
        else "${fields[0]},${round(longest.first - timeOffset).toLong()},${round(longest.second - timeOffset).toLong()}"
    }

    return if (lines == events.lines) this
    else copy(sections = sections.toMutableList().also { it[index] = events.copy(lines = lines) })
}

// The shortest break of osu!'s editor, in milliseconds.
private const val MIN_BREAK_DURATION = 650.0

/**
 * Hit objects copied, with their times relative to the first one's.
 */
class HitObjectClipboard private constructor(private val hitObjects: List<EditorHitObject>) {

    val size
        get() = hitObjects.size

    /**
     * Adds the objects to [document], the first of them at [time], keeping the time between them.
     *
     * @return The document with them and their ids.
     */
    fun paste(document: BeatmapDocument, time: Double): Pair<BeatmapDocument, Set<Int>> {
        val pasted = hitObjects.mapIndexed { i, hitObject ->
            hitObject.movedInTime(round(time)).copy(id = document.nextId + i)
        }
        return document.withHitObjects(pasted) to pasted.mapTo(LinkedHashSet()) { it.id }
    }

    companion object {

        /**
         * Copies the objects of [ids], `null` if there are none.
         */
        fun copy(document: BeatmapDocument, ids: Set<Int>): HitObjectClipboard? {
            val copied = document.hitObjects.filter { it.id in ids }
            val first = copied.firstOrNull() ?: return null

            return HitObjectClipboard(copied.map { it.movedInTime(-first.time) })
        }
    }
}
