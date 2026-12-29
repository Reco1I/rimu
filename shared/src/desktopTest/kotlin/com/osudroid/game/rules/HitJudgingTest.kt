package com.osudroid.game.rules

import com.osudroid.beatmaps.hitwindows.DroidHitWindow
import org.junit.Assert.assertEquals
import org.junit.Test

class HitJudgingTest {

    // Great 50 ms, Ok 100 ms, Meh 200 ms.
    private val hitWindow = DroidHitWindow(10f)

    @Test
    fun `Hits are judged by the window they're in, early or late`() {
        for (sign in listOf(1f, -1f)) {
            assertEquals(JudgementResult.Great, HitJudging.judge(sign * 0f, hitWindow))
            assertEquals(JudgementResult.Great, HitJudging.judge(sign * 0.049f, hitWindow))
            assertEquals(JudgementResult.Ok, HitJudging.judge(sign * 0.051f, hitWindow))
            assertEquals(JudgementResult.Ok, HitJudging.judge(sign * 0.099f, hitWindow))
            assertEquals(JudgementResult.Meh, HitJudging.judge(sign * 0.101f, hitWindow))
            assertEquals(JudgementResult.Meh, HitJudging.judge(sign * 0.199f, hitWindow))
            assertEquals(JudgementResult.Miss, HitJudging.judge(sign * 0.201f, hitWindow))
        }
    }

    @Test
    fun `Results convert from scores`() {
        for (result in JudgementResult.entries) {
            assertEquals(result, JudgementResult.fromScore(result.score))
        }
    }
}
