package com.osudroid.editor

import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.document.rounded
import com.osudroid.game.Playfield
import com.reco1l.verktex.data.Vec2
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/*
 * Distance snapping, as osu!'s editor: objects as far from the one before them as the time between them, at the speed of the
 * sliders there, times a spacing.
 */

/**
 * The object before [time] that the distance to one then is measured from, out of those not in [excluded]. `null` if there's
 * none, or it's a spinner, which ends anywhere.
 */
fun BeatmapDocument.objectBefore(time: Double, excluded: Set<Int> = emptySet()): EditorHitObject? =
    hitObjects.lastOrNull { it.time < time - 1 && it.id !in excluded }?.takeIf { it.shape !is EditorHitObject.Spinner }

/**
 * Where [hitObject] ends, a slider where its ball does.
 */
fun endPositionOf(hitObject: EditorHitObject): Vec2 {
    val slider = hitObject.shape as? EditorHitObject.Slider ?: return hitObject.position
    return if (slider.slides % 2 == 0) hitObject.position else hitObject.position + slider.toPath().positionAt(1.0)
}

/**
 * How far from the end of [previous] an object at [time] is with a spacing of 1, in osu!pixels.
 */
fun BeatmapDocument.distanceFrom(previous: EditorHitObject, time: Double): Double =
    sliderSpeedAt(previous.time) * (time - endTimeOf(previous))

/**
 * The spacing [hitObject] has from the one before it, `null` if there's nothing to measure it from.
 */
fun BeatmapDocument.spacingOf(hitObject: EditorHitObject): Double? {
    val previous = objectBefore(hitObject.time)
    if (previous == null || hitObject.shape is EditorHitObject.Spinner) {
        return null
    }
    val distance = distanceFrom(previous, hitObject.time)
    return if (distance < 1) null else endPositionOf(previous).distance(hitObject.position) / distance
}

/**
 * The circle around the object before [time] that one then is placed on, its centre and its radius, with [spacing]. `null`
 * when there's none that's of use: nothing before it, or so long before that it's larger than the playfield.
 */
fun BeatmapDocument.distanceRing(time: Double, spacing: Double, excluded: Set<Int> = emptySet()): Pair<Vec2, Float>? {
    val previous = objectBefore(time, excluded) ?: return null
    val radius = (distanceFrom(previous, time) * spacing).toFloat()

    return if (radius < 1f || radius > MAX_DISTANCE) null else endPositionOf(previous) to radius
}

/**
 * The point of the circle of [radius] around [center] that's in the direction of [position], turned as little as needed for
 * it to be in the playfield. `null` if none of it is.
 */
fun snapToRing(position: Vec2, center: Vec2, radius: Float): Vec2? {
    val angle = if (position == center) 0f else atan2(position.y - center.y, position.x - center.x)

    for (step in 0..RING_STEPS / 2) {
        for (direction in DIRECTIONS) {
            val turned = angle + direction * step * 2 * PI.toFloat() / RING_STEPS
            val point = Vec2(center.x + cos(turned) * radius, center.y + sin(turned) * radius).rounded()

            if (point.x in 0f..Playfield.WIDTH && point.y in 0f..Playfield.HEIGHT) {
                return point
            }
        }
    }
    return null
}

private val DIRECTIONS = floatArrayOf(1f, -1f)
private const val RING_STEPS = 120

// Across the playfield: what's further away isn't placed by its distance, as after a break.
private const val MAX_DISTANCE = 640f
