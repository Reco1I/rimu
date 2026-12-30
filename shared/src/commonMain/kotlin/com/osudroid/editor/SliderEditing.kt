package com.osudroid.editor

import com.osudroid.beatmaps.hitobjects.SliderPath
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.math.almostEquals
import kotlin.math.floor
import kotlin.math.max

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
