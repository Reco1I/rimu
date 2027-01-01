package com.osudroid.editor

import com.osudroid.beatmaps.hitobjects.SliderPath
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.document.rounded
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.math.almostEquals
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/**
 * The curve of this slider, relative to its head, [length] osu!pixels long, as the game draws it (see
 * [com.osudroid.beatmaps.parser.sections.BeatmapHitObjectsParser]).
 */
fun EditorHitObject.Slider.toPath(length: Double = this.length): SliderPath {
    val points = ArrayList<Vec2>(anchors.size + 1)
    points += Vec2.Zero
    points += anchors

    if (pathType == SliderPathType.Catmull && points.size >= 2 && points[0] == points[1]) {
        points.removeAt(0)
    }

    val type = when {
        pathType != SliderPathType.PerfectCurve -> pathType
        points.size != 3 -> SliderPathType.Bezier
        areCollinear(points[0], points[1], points[2]) -> SliderPathType.Linear
        else -> pathType
    }
    return SliderPath(type, points, length)
}

private fun areCollinear(a: Vec2, b: Vec2, c: Vec2) =
    ((b.y - a.y) * (c.x - a.x) - (b.x - a.x) * (c.y - a.y)).almostEquals(0f)

/**
 * The length of the whole curve through the anchors, however long the slider is.
 */
fun EditorHitObject.Slider.curveLength(): Double {
    // A path is cut or extended to the length asked, along its last segment. Asked for far more than it has, all but
    // that segment is as the anchors make it, and it ends at the last anchor.
    val path = toPath(LENGTH_PAST_ANY_CURVE)
    val points = path.calculatedPath
    if (points.size < 2) {
        return 0.0
    }

    // With its last two anchors equal, a path isn't extended.
    if (path.cumulativeLength.last() < LENGTH_PAST_ANY_CURVE) {
        return path.cumulativeLength.last()
    }
    return path.cumulativeLength[points.size - 2] + points[points.size - 2].distance(anchors.last())
}

private const val LENGTH_PAST_ANY_CURVE = 1e6

/**
 * The curve types a slider with [anchors] after its head can have: a perfect curve goes through three points.
 */
fun availablePathTypes(anchors: Int): List<SliderPathType> =
    if (anchors == 2) listOf(SliderPathType.Linear, SliderPathType.PerfectCurve, SliderPathType.Bezier)
    else listOf(SliderPathType.Linear, SliderPathType.Bezier)

/**
 * This slider through other [anchors], as long as its curve but ending on a [divisor]th of a beat, for it starting at
 * [time] in [document]. A perfect curve that no longer has three points becomes a bezier one.
 */
fun EditorHitObject.Slider.withAnchors(
    anchors: List<Vec2>,
    document: BeatmapDocument,
    time: Double,
    divisor: Int,
    pathType: SliderPathType = this.pathType
): EditorHitObject.Slider {
    val type = if (pathType == SliderPathType.PerfectCurve && anchors.size != 2) SliderPathType.Bezier else pathType
    val slider = copy(anchors = anchors, pathType = type)

    return slider.copy(length = document.snapLength(slider.curveLength(), time, divisor))
}

/**
 * These anchors with the one at [index] a corner, where the curve is split, or not one anymore: it's there twice. The last
 * one can't be.
 */
fun List<Vec2>.withCorner(index: Int, isCorner: Boolean): List<Vec2> {
    if (index !in 0..<lastIndex || isCorner == isCorner(index)) {
        return this
    }
    if (isCorner) {
        return take(index + 1) + this[index] + drop(index + 1)
    }
    val duplicate = if (this[index + 1] == this[index]) index + 1 else index - 1
    return filterIndexed { i, _ -> i != duplicate }
}

/**
 * Whether the curve is split at the anchor at [index].
 */
fun List<Vec2>.isCorner(index: Int): Boolean = getOrNull(index)?.let { it == getOrNull(index - 1) || it == getOrNull(index + 1) } == true

// The part of the curve, between two corners or its ends, that the anchor at index is inside of: the indices of its ends, -1
// for the head. Null for an anchor that's one of them.
private fun List<Vec2>.partAround(index: Int): Pair<Int, Int>? {
    if (index !in 0..<lastIndex || isCorner(index)) {
        return null
    }
    val start = (index downTo 0).firstOrNull { isCorner(it) } ?: -1
    val end = (index..lastIndex).firstOrNull { isCorner(it) } ?: lastIndex
    return start to end
}

/**
 * Whether the part of the curve the anchor at [index] is in can be a circle's arc: it's the only one between its ends, which
 * aren't in line with it.
 */
fun List<Vec2>.canBeArc(index: Int): Boolean {
    val (start, end) = partAround(index) ?: return false
    return end - start == 2 && !areCollinear(getOrElse(start) { Vec2.Zero }, this[index], this[end])
}

/**
 * These anchors with the part of the curve around the one at [index] along the circle through it and its ends ([canBeArc]),
 * made of bezier curves: osu!stable has a single type of curve a slider, so this is how one has arcs among its other parts.
 */
fun List<Vec2>.withArc(index: Int): List<Vec2> {
    if (!canBeArc(index)) {
        return this
    }
    val (start, end) = partAround(index)!!
    val from = getOrElse(start) { Vec2.Zero }
    return take(start + 1) + arcAnchors(from, this[index], this[end]) + drop(end + 1)
}

// The anchors after from of the bezier curves along the circle through the three points, a corner between each two.
private fun arcAnchors(from: Vec2, through: Vec2, to: Vec2): List<Vec2> {
    val d = 2 * (from.x * (through.y - to.y) + through.x * (to.y - from.y) + to.x * (from.y - through.y))
    val a = from.dot(from)
    val b = through.dot(through)
    val c = to.dot(to)
    val center = Vec2(
        (a * (through.y - to.y) + b * (to.y - from.y) + c * (from.y - through.y)) / d,
        (a * (to.x - through.x) + b * (from.x - to.x) + c * (through.x - from.x)) / d
    )

    fun angleOf(point: Vec2) = atan2(point.y - center.y, point.x - center.x)
    val radius = center.distance(from)
    val startAngle = angleOf(from)
    val fullTurn = 2 * PI.toFloat()
    val toThrough = (angleOf(through) - startAngle).mod(fullTurn)
    val toEnd = (angleOf(to) - startAngle).mod(fullTurn)
    // The way around that goes through the second point.
    val sweep = if (toThrough < toEnd) toEnd else toEnd - fullTurn

    val curves = max(1, ceil(abs(sweep) / (PI.toFloat() / 2) - 1e-3f).toInt())
    val turn = sweep / curves
    val handle = 4f / 3f * tan(turn / 4) * radius

    val anchors = ArrayList<Vec2>()
    for (i in 0 until curves) {
        val angle = startAngle + turn * i
        val next = angle + turn
        anchors += center + Vec2(cos(angle) * radius - sin(angle) * handle, sin(angle) * radius + cos(angle) * handle)
        anchors += center + Vec2(cos(next) * radius + sin(next) * handle, sin(next) * radius - cos(next) * handle)

        if (i == curves - 1) {
            anchors += to
        } else {
            val end = (center + Vec2(cos(next) * radius, sin(next) * radius)).rounded()
            anchors += end
            anchors += end
        }
    }
    return anchors.map { it.rounded() }
}

/**
 * The longest length up to [length] for a slider starting at [time] to last a multiple of a [divisor]th of a beat,
 * at least one.
 */
fun BeatmapDocument.snapLength(length: Double, time: Double, divisor: Int): Double {
    val step = snapLengthStep(time, divisor)

    // A length already snapped isn't always an exact multiple.
    return max(1.0, floor(length / step + 1e-3)) * step
}

/**
 * How far a slider starting at [time] goes in a [divisor]th of a beat.
 */
fun BeatmapDocument.snapLengthStep(time: Double, divisor: Int): Double = sliderSpeedAt(time) * beatLengthAt(time) / divisor
