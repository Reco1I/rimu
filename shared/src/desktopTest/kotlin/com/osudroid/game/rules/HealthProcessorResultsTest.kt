package com.osudroid.game.rules

import com.osudroid.mods.hooks.IModHasFailCondition.FailBehavior
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthProcessorResultsTest {

    @Test
    fun `A judgement meeting a fail condition fails the play as the condition says`() {
        val processor = HealthProcessor(5f)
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
        val processor = HealthProcessor(5f)
        var failed = false
        processor.onFailed = { failed = true }

        processor.applyResult(JudgementResult.Miss, null)

        assertEquals(false, failed)
    }

    @Test
    fun `A spin gives its health`() {
        val processor = HealthProcessor(5f)
        processor.changeHealth(-0.5f)

        processor.applySpinnerHealth(0.25f)

        assertEquals(0.75f, processor.health.value, 1e-6f)
    }
}
