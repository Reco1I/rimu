package com.osudroid.game.rules

import com.osudroid.mods.IModHasFailCondition.FailBehavior
import com.osudroid.scoring.Statistic
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthProcessorResultsTest {

    private val statistic = Statistic()

    @Test
    fun `A judgement meeting a fail condition fails the play as the condition says`() {
        val processor = HealthProcessor(statistic, 5f)
        val failed = mutableListOf<FailBehavior>()

        processor.failConditions = { result, part -> if (result == JudgementResult.Miss && part == null) FailBehavior.Restart else null }
        processor.onFailed = { failed += it }

        processor.applyResult(JudgementResult.Great, null)
        processor.applyResult(JudgementResult.Miss, SliderPart.Tick)
        processor.applyResult(JudgementResult.Miss, null)

        assertEquals(listOf(FailBehavior.Restart), failed)
    }

    @Test
    fun `Without fail conditions nothing fails`() {
        val processor = HealthProcessor(statistic, 5f)
        var failed = false
        processor.onFailed = { failed = true }

        processor.applyResult(JudgementResult.Miss, null)

        assertEquals(false, failed)
    }

    @Test
    fun `A spin gives its health`() {
        val processor = HealthProcessor(statistic, 5f)
        statistic.changeHp(-0.5f)

        processor.applySpinnerHealth(0.25f)

        assertEquals(0.75f, statistic.hp, 1e-6f)
    }
}
