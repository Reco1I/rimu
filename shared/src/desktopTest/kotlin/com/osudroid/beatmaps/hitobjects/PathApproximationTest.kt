package com.osudroid.beatmaps.hitobjects

import com.reco1l.verktex.data.Vec2
import org.junit.Assert
import org.junit.Test

class PathApproximationTest {
    @Test
    fun `Test linear approximation`() {
        val controlPoints = listOf(Vec2(0f), Vec2(100f, 0f), Vec2(200f, 0f))

        Assert.assertArrayEquals(
            PathApproximation.approximateLinear(controlPoints).toTypedArray(),
            controlPoints.toTypedArray()
        )
    }

    @Test
    fun `Test catmull approximation`() {
        val controlPoints = listOf(Vec2(0f), Vec2(-29f, -90f), Vec2(96f, -224f))
        val approximatedControlPoints = PathApproximation.approximateCatmull(controlPoints)

        for (controlPoint in controlPoints) {
            Assert.assertTrue(controlPoint in approximatedControlPoints)
        }

        testControlPointsValidity(approximatedControlPoints)
    }

    @Test
    fun `Test perfect curve approximation with small side triangle`() {
        val controlPoints = listOf(Vec2(0f), Vec2(1e-5f, 0f), Vec2(0f, 1e-5f))
        val approximatedControlPoints = PathApproximation.approximateCircularArc(controlPoints)

        testControlPointsValidity(approximatedControlPoints)
    }

    @Test
    fun `Test perfect curve approximation radius smaller than tolerance`() {
        val controlPoints = listOf(Vec2(0f), Vec2(0.05f, 0f), Vec2(0f, 0.05f))
        val approximatedControlPoints = PathApproximation.approximateCircularArc(controlPoints)

        testControlPointsValidity(approximatedControlPoints)
    }

    @Test
    fun `Test regular perfect curve approximation`() {
        val controlPoints = listOf(Vec2(0f), Vec2(-25f, 25f), Vec2(58f, 39f))
        val approximatedControlPoints = PathApproximation.approximateCircularArc(controlPoints)

        testControlPointsValidity(approximatedControlPoints)
    }

    @Test
    fun `Test bezier curve approximation`() {
        val controlPoints = listOf(Vec2(0f), Vec2(-125f, 44f), Vec2(-88f), Vec2(-234f, -6f))
        val approximatedControlPoints = PathApproximation.approximateBezier(controlPoints)

        testControlPointsValidity(approximatedControlPoints)
    }

    private fun testControlPointsValidity(controlPoints: Iterable<Vec2>) {
        for (controlPoint in controlPoints) {
            Assert.assertFalse(controlPoint.x.isNaN())
            Assert.assertFalse(controlPoint.y.isNaN())

            Assert.assertTrue(controlPoint.x.isFinite())
            Assert.assertTrue(controlPoint.y.isFinite())
        }
    }
}