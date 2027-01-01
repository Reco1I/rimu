package com.osudroid.beatmaps.hitobjects

import com.reco1l.verktex.math.almostEquals
import com.reco1l.verktex.data.Vec2
import kotlin.math.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlin.jvm.JvmOverloads

/**
 * Helper methods to approximate a path by interpolating a sequence of control points.
 */
object PathApproximation {
    /**
     * The amount of pieces to calculate for each control point quadruplet.
     */
    const val CATMULL_DETAIL = 50

    private const val BEZIER_TOLERANCE = 0.25f
    private const val CIRCULAR_ARC_TOLERANCE = 0.1f

    // An arc that takes this many points is of a circle so large that it's nearly a line, as osu!lazer has it.
    private const val MAX_CIRCULAR_ARC_POINTS = 1000

    private const val BEZIER_TOLERANCE_THRESHOLD = BEZIER_TOLERANCE * BEZIER_TOLERANCE * 4

    /**
     * Creates a piecewise-linear approximation of a Bézier curve by adaptively repeatedly subdividing
     * the control points until their approximation error vanishes below a given threshold.
     *
     * @param controlPoints The control points of the curve.
     * @param scope The [CoroutineScope] to use for job cancellation.
     * @return The points representing the resulting piecewise-linear approximation.
     */
    @JvmOverloads
    fun approximateBezier(controlPoints: List<Vec2>, scope: CoroutineScope? = null): MutableList<Vec2> {
        val output = mutableListOf<Vec2>()
        val count = controlPoints.size - 1

        if (count < 0) {
            return output
        }

        // "toFlatten" contains all the curves which are not yet approximated well enough.
        // We use a stack to emulate recursion without the risk of running into a stack overflow.
        // (More specifically, we iteratively and adaptively refine our curve with a
        // depth-first search (https://en.wikipedia.org/wiki/Depth-first_search)
        // over the tree resulting from the subdivisions we make.)
        val toFlatten = ArrayDeque<Array<Vec2?>>()
        val freeBuffers = ArrayDeque<Array<Vec2?>>()

        scope?.ensureActive()

        toFlatten.addFirst(controlPoints.toTypedArray())
        val subdivisionBuffer1 = arrayOfNulls<Vec2>(count + 1)
        val subdivisionBuffer2 = arrayOfNulls<Vec2>(count * 2 + 1)

        while (toFlatten.isNotEmpty()) {
            scope?.ensureActive()

            val parent = toFlatten.removeFirst()

            if (bezierIsFlatEnough(parent, scope)) {
                // If the control points we currently operate on are sufficiently "flat", we use
                // an extension to De Casteljau's algorithm to obtain a piecewise-linear approximation
                // of the Bézier curve represented by our control points, consisting of the same amount
                // of points as there are control points.
                bezierApproximate(parent, output, subdivisionBuffer1, subdivisionBuffer2, count + 1, scope)
                freeBuffers.addFirst(parent)
                continue
            }

            // If we do not yet have a sufficiently "flat" (in other words, detailed) approximation we keep
            // subdividing the curve we are currently operating on.
            val rightChild = if (freeBuffers.isNotEmpty()) freeBuffers.removeFirst() else arrayOfNulls(count + 1)
            bezierSubdivide(parent, subdivisionBuffer2, rightChild, subdivisionBuffer1, count + 1, scope)

            // We re-use the buffer of the parent for one of the children, so that we save one allocation per iteration.
            for (i in 0..count) {
                scope?.ensureActive()
                parent[i] = subdivisionBuffer2[i]
            }

            toFlatten.addFirst(rightChild)
            toFlatten.addFirst(parent)
        }

        output.add(controlPoints[count])
        return output
    }

    /**
     * Creates a piecewise-linear approximation of a Cspline.
     *
     * @param controlPoints The control points.
     * @param scope The [CoroutineScope] to use for job cancellation.
     * @return The points representing the resulting piecewise-linear approximation.
     */
    @JvmOverloads
    fun approximateCatmull(controlPoints: List<Vec2>, scope: CoroutineScope? = null): MutableList<Vec2> {
        val segmentCount = (controlPoints.size - 1).coerceAtLeast(0)
        val result = ArrayList<Vec2>(segmentCount * CATMULL_DETAIL * 2)
        val inverseDetail = 1f / CATMULL_DETAIL

        for (i in 0 until controlPoints.size - 1) {
            scope?.ensureActive()

            val v1 = if (i > 0) controlPoints[i - 1] else controlPoints[i]
            val v2 = controlPoints[i]
            val v3 =
                if (i < controlPoints.size - 1) controlPoints[i + 1]
                else Vec2(2 * v2.x - v1.x, 2 * v2.y - v1.y)
            val v4 =
                if (i < controlPoints.size - 2) controlPoints[i + 2]
                else Vec2(2 * v3.x - v2.x, 2 * v3.y - v2.y)

            for (c in 0 until CATMULL_DETAIL) {
                scope?.ensureActive()

                result.add(catmullFindPoint(v1, v2, v3, v4, c * inverseDetail))
                result.add(catmullFindPoint(v1, v2, v3, v4, (c + 1) * inverseDetail))
            }
        }

        return result
    }

    /**
     * Creates a piecewise-linear approximation of a circular arc curve.
     *
     * @param controlPoints The control points.
     * @param scope The [CoroutineScope] to use for job cancellation.
     * @return The points representing the resulting piecewise-linear approximation.
     */
    @JvmOverloads
    fun approximateCircularArc(controlPoints: List<Vec2>, scope: CoroutineScope? = null): MutableList<Vec2> {
        if (controlPoints.size != 3) {
            return approximateBezier(controlPoints, scope)
        }

        val a = controlPoints[0]
        val b = controlPoints[1]
        val c = controlPoints[2]

        // If we have a degenerate triangle where a side-length is almost zero, then give up and fall
        // back to a more numerically stable method.
        if (((b.y - a.y) * (c.x - a.x) - (b.x - a.x) * (c.y - a.y)).almostEquals(0f)) {
            return approximateBezier(controlPoints, scope)
        }

        // See: https://en.wikipedia.org/wiki/Circumscribed_circle#Cartesian_coordinates_2
        val d = 2 * (a.x * (b.y - a.y) + b.x * (c.y - a.y) + c.x * (a.y - b.y))
        val aSq = a.lengthSquared
        val bSq = b.lengthSquared
        val cSq = c.lengthSquared

        val centerX = (aSq * (b.y - c.y) + bSq * (c.y - a.y) + cSq * (a.y - b.y)) / d
        val centerY = (aSq * (c.x - b.x) + bSq * (a.x - c.x) + cSq * (b.x - a.x)) / d

        val radius = hypot(a.x - centerX, a.y - centerY)
        val thetaStart = atan2((a.y - centerY).toDouble(), (a.x - centerX).toDouble())
        var thetaEnd = atan2((c.y - centerY).toDouble(), (c.x - centerX).toDouble())

        while (thetaEnd < thetaStart) {
            scope?.ensureActive()
            thetaEnd += 2 * PI
        }

        var direction = 1.0
        var thetaRange = thetaEnd - thetaStart

        // Decide in which direction to draw the circle, depending on which side of
        // AC B lies.
        val orthoX = c.y - a.y
        val orthoY = -(c.x - a.x)

        if (orthoX * (b.x - a.x) + orthoY * (b.y - a.y) < 0) {
            direction = -direction
            thetaRange = 2 * PI - thetaRange
        }

        // We select the amount of points for the approximation by requiring the discrete curvature
        // to be smaller than the provided tolerance. The exact angle required to meet the tolerance
        // is: 2 * acos(1 - TOLERANCE / radius)
        // The special case is required for extremely short sliders where the radius is smaller than
        // the tolerance. This is a pathological rather than a realistic case.
        val exactPoints =
            if (2 * radius <= CIRCULAR_ARC_TOLERANCE) 2.0
            else ceil(thetaRange / (2 * acos(1 - CIRCULAR_ARC_TOLERANCE / radius)))

        // Almost collinear points: the angle between two points rounds to zero, and the amount of points to infinity
        // (or NaN), which can't be allocated. Negated so that NaN is caught too.
        if (!(exactPoints < MAX_CIRCULAR_ARC_POINTS)) {
            return approximateBezier(controlPoints, scope)
        }

        val amountPoints = max(2, exactPoints.toInt())

        val output = ArrayList<Vec2>(amountPoints)

        for (i in 0 until amountPoints) {
            scope?.ensureActive()

            val fraction = i.toDouble() / (amountPoints - 1)
            val theta = thetaStart + direction * fraction * thetaRange

            output.add(
                Vec2(
                    centerX + cos(theta).toFloat() * radius,
                    centerY + sin(theta).toFloat() * radius
                )
            )
        }

        return output
    }

    /**
     * Creates a piecewise-linear approximation of a linear curve.
     * Basically, returns the input.
     *
     * @param controlPoints The control points.
     */
    fun approximateLinear(controlPoints: List<Vec2>) = controlPoints

    /**
     * Checks if a Bézier curve is flat enough to be approximated.
     *
     * Make sure the 2nd order derivative (approximated using finite elements) is within tolerable bounds.
     *
     * NOTE: The 2nd order derivative of a 2D curve represents its curvature, so intuitively this function
     * checks (as the name suggests) whether our approximation is *locally* "flat". More curvy parts
     * need to have a denser approximation to be more "flat".
     *
     * @param controlPoints The control points.
     * @param scope The [CoroutineScope] to use for job cancellation.
     */
    private fun bezierIsFlatEnough(controlPoints: Array<Vec2?>, scope: CoroutineScope?) =
        controlPoints.let {
            for (i in 1 until it.size - 1) {
                scope?.ensureActive()

                val prev = it[i - 1]!!
                val current = it[i]!!
                val next = it[i + 1]!!
                val dx = prev.x - current.x * 2 + next.x
                val dy = prev.y - current.y * 2 + next.y
                val lengthSquared = dx * dx + dy * dy

                if (lengthSquared > BEZIER_TOLERANCE_THRESHOLD) {
                    return@let false
                }
            }

            true
        }

    /**
     * Approximates a Bézier curve.
     *
     * This uses [De Casteljau's algorithm](https://en.wikipedia.org/wiki/De_Casteljau%27s_algorithm) to obtain an optimal
     * piecewise-linear approximation of the Bézier curve with the same amount of points as there are control points.
     *
     * @param controlPoints The control points describing the Bézier curve to be approximated.
     * @param output The points representing the resulting piecewise-linear approximation.
     * @param subdivisionBuffer1 The first buffer containing the current subdivision state.
     * @param subdivisionBuffer2 The second buffer containing the current subdivision state.
     * @param count The number of control points in the original array.
     * @param scope The [CoroutineScope] to use for job cancellation.
     */
    private fun bezierApproximate(
        controlPoints: Array<Vec2?>, output: MutableList<Vec2>,
        subdivisionBuffer1: Array<Vec2?>, subdivisionBuffer2: Array<Vec2?>,
        count: Int, scope: CoroutineScope?
    ) {
        bezierSubdivide(controlPoints, subdivisionBuffer2, subdivisionBuffer1, subdivisionBuffer1, count, scope)

        if (count > 1) {
            scope?.ensureActive()
            subdivisionBuffer1.copyInto(subdivisionBuffer2, count, 1, 1 + count - 1)
        }

        output.add(controlPoints[0]!!)

        for (i in 1 until count - 1) {
            scope?.ensureActive()

            val index = 2 * i
            val prev = subdivisionBuffer2[index - 1]!!
            val current = subdivisionBuffer2[index]!!
            val next = subdivisionBuffer2[index + 1]!!

            val p = Vec2(
                0.25f * (prev.x + current.x * 2 + next.x),
                0.25f * (prev.y + current.y * 2 + next.y)
            )

            output.add(p)
        }
    }

    /**
     * Subdivides `n` control points representing a Bézier curve into 2 sets of `n`
     * control points, each describing a Bézier curve equivalent to a half of the original curve.
     * Effectively this splits the original curve into 2 curves which result in the original curve
     * when pieced back together.
     *
     * @param controlPoints The anchor points of the slider.
     * @param l Parts of the slider for approximation.
     * @param r Parts of the slider for approximation.
     * @param subdivisionBuffer Parts of the slider for approximation.
     * @param count The amount of anchor points in the slider.
     * @param scope The [CoroutineScope] to use for job cancellation.
     */
    private fun bezierSubdivide(
        controlPoints: Array<Vec2?>, l: Array<Vec2?>, r: Array<Vec2?>,
        subdivisionBuffer: Array<Vec2?>, count: Int, scope: CoroutineScope?
    ) {
        for (i in 0 until count) {
            scope?.ensureActive()
            subdivisionBuffer[i] = controlPoints[i]
        }

        for (i in 0 until count) {
            scope?.ensureActive()
            l[i] = subdivisionBuffer[0]
            r[count - i - 1] = subdivisionBuffer[count - i - 1]

            for (j in 0 until count - i - 1) {
                scope?.ensureActive()
                val left = subdivisionBuffer[j]!!
                val right = subdivisionBuffer[j + 1]!!

                subdivisionBuffer[j] = Vec2(
                    (left.x + right.x) * 0.5f,
                    (left.y + right.y) * 0.5f
                )
            }
        }
    }

    /**
     * Finds a point on the spline at the position of a parameter.
     *
     * @param vec1 The first [Vec2].
     * @param vec2 The second [Vec2].
     * @param vec3 The third [Vec2].
     * @param vec4 The fourth [Vec2].
     * @param t The parameter at which to find the point on the spline, in the range `[0, 1]`.
     */
    private fun catmullFindPoint(
        vec1: Vec2, vec2: Vec2,
        vec3: Vec2, vec4: Vec2, t: Float
    ): Vec2 {
        val t2 = t * t
        val t3 = t2 * t

        return Vec2(
            0.5f *
                    (2 * vec2.x + (-vec1.x + vec3.x) * t + (2 * vec1.x - 5 * vec2.x + 4 * vec3.x - vec4.x) * t2 + (-vec1.x + 3 * vec2.x - 3 * vec3.x + vec4.x) * t3),
            0.5f *
                    (2 * vec2.y + (-vec1.y + vec3.y) * t + (2 * vec1.y - 5 * vec2.y + 4 * vec3.y - vec4.y) * t2 + (-vec1.y + 3 * vec2.y - 3 * vec3.y + vec4.y) * t3)
        )
    }
}
