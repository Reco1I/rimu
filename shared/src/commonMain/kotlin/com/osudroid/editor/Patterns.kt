package com.osudroid.editor

import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.document.rounded
import com.osudroid.game.Playfield
import com.reco1l.verktex.data.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

/*
 * Changes of several objects together: turning, flipping and scaling them, playing them backwards, and making patterns.
 */

private val center = Vec2(Playfield.WIDTH / 2, Playfield.HEIGHT / 2)

// Changes where the objects are with [transform], from a position in the playfield to another. Spinners stay.
private inline fun BeatmapDocument.transformPositions(ids: Set<Int>, transform: (Vec2) -> Vec2): BeatmapDocument =
    updateHitObjects(ids) { hitObject ->
        when (val shape = hitObject.shape) {
            is EditorHitObject.Spinner -> hitObject

            is EditorHitObject.Circle -> hitObject.copy(position = transform(hitObject.position).rounded())

            is EditorHitObject.Slider -> {
                val head = transform(hitObject.position).rounded()
                hitObject.copy(position = head, shape = shape.copy(anchors = shape.anchors.map { transform(hitObject.position + it).rounded() - head }))
            }
        }
    }

/**
 * Flips the objects of [ids] around the playfield's centre, as osu!'s editor does: left to right when [horizontally], otherwise
 * upside down.
 */
fun BeatmapDocument.flip(ids: Set<Int>, horizontally: Boolean): BeatmapDocument = transformPositions(ids) {
    if (horizontally) Vec2(Playfield.WIDTH - it.x, it.y) else Vec2(it.x, Playfield.HEIGHT - it.y)
}

/**
 * The centre of the box around the objects of [ids] and their sliders' anchors, `null` for none.
 */
fun BeatmapDocument.centerOf(ids: Set<Int>): Vec2? = boundsOf(ids)?.let { (low, high) -> (low + high) / 2f }

private fun BeatmapDocument.boundsOf(ids: Set<Int>): Pair<Vec2, Vec2>? {
    val points = ids.mapNotNull { hitObject(it) }.filter { it.shape !is EditorHitObject.Spinner }.flatMap { hitObject ->
        val anchors = (hitObject.shape as? EditorHitObject.Slider)?.anchors.orEmpty()
        listOf(hitObject.position) + anchors.map { hitObject.position + it }
    }
    if (points.isEmpty()) {
        return null
    }
    return Vec2(points.minOf { it.x }, points.minOf { it.y }) to Vec2(points.maxOf { it.x }, points.maxOf { it.y })
}

/**
 * Turns the objects of [ids] around their centre by [degrees], clockwise. What would be out of the playfield brings them all
 * back into it, if they fit.
 */
fun BeatmapDocument.rotate(ids: Set<Int>, degrees: Float): BeatmapDocument {
    val around = centerOf(ids) ?: return this
    val radians = degrees * PI.toFloat() / 180
    val cos = cos(radians)
    val sin = sin(radians)

    return transformPositions(ids) {
        val offset = it - around
        Vec2(around.x + offset.x * cos - offset.y * sin, around.y + offset.x * sin + offset.y * cos)
    }.movedIntoPlayfield(ids)
}

/**
 * Moves the objects of [ids] [factor] times further apart, from their centre, no more than they fit in the playfield. Sliders
 * are larger too, lasting whole [divisor]ths of a beat.
 */
fun BeatmapDocument.scale(ids: Set<Int>, factor: Float, divisor: Int): BeatmapDocument {
    val (low, high) = boundsOf(ids) ?: return this
    val around = (low + high) / 2f

    val largest = min(
        if (high.x > low.x) Playfield.WIDTH / (high.x - low.x) else Float.POSITIVE_INFINITY,
        if (high.y > low.y) Playfield.HEIGHT / (high.y - low.y) else Float.POSITIVE_INFINITY
    )
    val applied = min(factor, max(1f, largest))

    return transformPositions(ids) { around + (it - around) * applied }
        .updateHitObjects(ids) { hitObject ->
            val slider = hitObject.shape as? EditorHitObject.Slider
            if (slider == null) hitObject else hitObject.copy(shape = slider.withAnchors(slider.anchors, this, hitObject.time, divisor))
        }
        .movedIntoPlayfield(ids)
}

// Moves the objects together for none to be out of the playfield, if that's possible.
private fun BeatmapDocument.movedIntoPlayfield(ids: Set<Int>): BeatmapDocument {
    val (low, high) = boundsOf(ids) ?: return this

    fun shift(low: Float, high: Float, size: Float) = when {
        high - low > size -> (size - low - high) / 2
        low < 0 -> -low
        high > size -> size - high
        else -> 0f
    }

    val shift = Vec2(shift(low.x, high.x, Playfield.WIDTH), shift(low.y, high.y, Playfield.HEIGHT)).rounded()
    return if (shift == Vec2.Zero) this
    else updateHitObjects(ids) { if (it.shape is EditorHitObject.Spinner) it else it.copy(position = it.position + shift) }
}

/**
 * Plays the objects of [ids] backwards, between the same times: the last first, and sliders from their tail.
 */
fun BeatmapDocument.reverse(ids: Set<Int>): BeatmapDocument {
    val objects = hitObjects.filter { it.id in ids }
    if (objects.isEmpty()) {
        return this
    }
    val start = objects.first().time
    val end = objects.maxOf { endTimeOf(it) }

    val reversed = objects.mapIndexed { i, hitObject ->
        val time = round(start + end - endTimeOf(hitObject))

        // A combo starts with what ended it.
        val isLast = i == objects.lastIndex
        val startsCombo = if (isLast) objects.first().isNewCombo else objects[i + 1].isNewCombo

        val changed = when (val shape = hitObject.shape) {
            is EditorHitObject.Circle -> hitObject.copy(time = time)
            is EditorHitObject.Spinner -> hitObject.copy(time = time, shape = EditorHitObject.Spinner(time + shape.endTime - hitObject.time))
            is EditorHitObject.Slider -> reverseSlider(hitObject, shape).copy(time = time)
        }
        changed.copy(isNewCombo = startsCombo, comboOffset = if (startsCombo) changed.comboOffset else 0)
    }
    return withHitObjects(reversed)
}

private fun reverseSlider(hitObject: EditorHitObject, slider: EditorHitObject.Slider): EditorHitObject {
    val nodes = slider.slides + 1
    val sounds = if (slider.nodeSounds.isEmpty()) slider.nodeSounds else List(nodes) { slider.nodeSounds.getOrElse(it) { hitObject.sounds } }.reversed()
    val banks = if (slider.nodeBanks.isEmpty()) slider.nodeBanks else List(nodes) { slider.nodeBanks.getOrElse(it) { hitObject.sample.banks } }.reversed()
    val withNodes = slider.copy(nodeSounds = sounds, nodeBanks = banks)

    // Through its curve and back, it's the same backwards.
    if (slider.slides % 2 == 0 || slider.anchors.isEmpty()) {
        return hitObject.copy(shape = withNodes)
    }

    // The ball may stop before the last anchor, where it'd start from.
    val path = slider.toPath()
    val tail = path.positionAt(1.0).rounded()
    val points = when (slider.pathType) {
        SliderPathType.PerfectCurve -> if (slider.anchors.size == 2) listOf(Vec2.Zero, path.positionAt(0.5).rounded(), tail) else listOf(Vec2.Zero) + slider.anchors
        SliderPathType.Linear -> if (slider.anchors.size == 1) listOf(Vec2.Zero, tail) else listOf(Vec2.Zero) + slider.anchors
        else -> listOf(Vec2.Zero) + slider.anchors
    }
    val last = points.last()

    return hitObject.copy(
        position = hitObject.position + last,
        shape = withNodes.copy(anchors = points.reversed().drop(1).map { it - last })
    )
}

/**
 * Where the [count] corners of a regular polygon around [position] are, moved as little as needed for it to be in the
 * playfield. Its sides are as long as [spacing] gives for a [divisor]th of a beat at [time] ([distanceFrom]), as far as it fits.
 */
fun BeatmapDocument.polygonCorners(position: Vec2, time: Double, count: Int, divisor: Int, spacing: Double): List<Vec2> {
    val side = sliderSpeedAt(time) * beatLengthAt(time) / divisor * spacing
    val radius = (side / (2 * sin(PI / count))).coerceIn(MIN_POLYGON_RADIUS, MAX_POLYGON_RADIUS).toFloat()
    val x = position.x.coerceIn(radius, Playfield.WIDTH - radius)
    val y = position.y.coerceIn(radius, Playfield.HEIGHT - radius)

    return List(count) { i ->
        val angle = (-PI / 2 + 2 * PI * i / count).toFloat()
        Vec2(x + radius * cos(angle), y + radius * sin(angle)).rounded()
    }
}

/**
 * Adds [count] circles from [time], a [divisor]th of a beat apart, on the corners of a polygon ([polygonCorners]).
 *
 * @return The document with them and their ids.
 */
fun BeatmapDocument.addPolygon(position: Vec2, time: Double, count: Int, divisor: Int, spacing: Double): Pair<BeatmapDocument, Set<Int>> {
    val step = beatLengthAt(time) / divisor
    val circles = polygonCorners(position, time, count, divisor, spacing).mapIndexed { i, corner ->
        EditorHitObject(id = nextId + i, time = round(time + i * step), position = corner, isNewCombo = i == 0)
    }

    // In place of what starts then, as placing an object does.
    val replaced = hitObjects.filter { old -> circles.any { abs(it.time - old.time) < 1 } }.mapTo(HashSet()) { it.id }
    return withoutHitObjects(replaced).withHitObjects(circles) to circles.mapTo(LinkedHashSet()) { it.id }
}

private const val MIN_POLYGON_RADIUS = 20.0
private const val MAX_POLYGON_RADIUS = 180.0

/**
 * Turns the slider [id] into circles along it, one each [divisor]th of a beat, with the hit sounds of its edges.
 *
 * @return The document with them and their ids, `null` if it isn't a slider.
 */
fun BeatmapDocument.toStream(id: Int, divisor: Int): Pair<BeatmapDocument, Set<Int>>? {
    val hitObject = hitObject(id) ?: return null
    val slider = hitObject.shape as? EditorHitObject.Slider ?: return null

    val path = slider.toPath()
    val step = beatLengthAt(hitObject.time) / divisor
    val slide = (endTimeOf(hitObject) - hitObject.time) / slider.slides
    if (slide <= 0) {
        return null
    }

    val count = round(slide * slider.slides / step).toInt() + 1
    val circles = List(count) { i ->
        val slides = i * step / slide
        // Whole slides end at an edge, which has sounds of its own.
        val node = round(slides).toInt()
        val isNode = abs(slides - node) * slide <= 1 && node <= slider.slides
        val progress = (slides % 2).let { if (it > 1) 2 - it else it }.coerceIn(0.0, 1.0)

        EditorHitObject(
            id = nextId + i,
            time = round(hitObject.time + i * step),
            position = (hitObject.position + path.positionAt(progress)).rounded(),
            isNewCombo = i == 0 && hitObject.isNewCombo,
            comboOffset = if (i == 0) hitObject.comboOffset else 0,
            sounds = if (isNode) hitObject.nodeSoundsAt(node) else 0,
            sample = if (isNode) hitObject.nodeSampleAt(node) else hitObject.sample
        )
    }
    return withoutHitObjects(setOf(id)).withHitObjects(circles) to circles.mapTo(LinkedHashSet()) { it.id }
}
