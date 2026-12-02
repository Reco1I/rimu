package com.osudroid.game.rules

import com.osudroid.beatmaps.DroidHitWindow
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.math.Vector2
import com.osudroid.scoring.Statistic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ScoreProcessorResultsTest {

    private val statistic = Statistic().apply {
        beatmapNoteCount = 100
        beatmapMaxCombo = 100
    }

    private val hitWindow = DroidHitWindow(5f)

    private val processor = ScoreProcessor(statistic, hitWindow)

    private fun event(result: JudgementResult, part: SliderPart? = null) =
        HitEvent(0, HitObjectType.Normal, result, part, 0f, Vector2(0f, 0f), null, 32f)

    @Test
    fun `Results are applied, then told to the listeners`() {
        val told = mutableListOf<HitEvent>()
        processor.onNewJudgement { told += it; assertEquals(1, statistic.combo) }

        val hit = event(JudgementResult.Great)
        assertEquals("hit300", processor.applyResult(hit, endCombo = false))

        assertEquals(1, told.size)
        assertSame(hit, told[0])
    }

    @Test
    fun `The end of a slider is judged as a slider tail`() {
        processor.applyResult(event(JudgementResult.Great), endCombo = false, incrementCombo = true, sliderTail = true)

        assertEquals(1, statistic.sliderEndHits)
    }

    @Test
    fun `A part of a slider shows its points when hit and nothing when missed`() {
        val told = mutableListOf<HitEvent>()
        processor.onNewJudgement { told += it }

        assertEquals("sliderpoint30", processor.applySliderPartResult(event(JudgementResult.Great, SliderPart.Head)))
        assertNull(processor.applySliderPartResult(event(JudgementResult.Miss, SliderPart.Tick)))

        assertEquals(2, told.size)
        assertEquals(0, statistic.combo)
    }

    @Test
    fun `Hit offsets within the meh window are kept, every one told`() {
        val told = mutableListOf<Double>()
        processor.onHitOffset { _, offset -> told += offset }

        val outside = hitWindow.mehWindow / 1000 + 0.01

        processor.applyHitOffset(HitObjectType.Normal, 0.01)
        processor.applyHitOffset(HitObjectType.Normal, -outside)
        processor.applyHitOffset(HitObjectType.Spinner, 0.0)

        // Only the first: the second is outside the window and a spinner's isn't kept.
        assertEquals(10.0, statistic.averageHitOffset, 1e-9)
        assertEquals(0.0, statistic.negativeHitError, 1e-9)
        assertEquals(listOf(0.01, -outside, 0.0), told)
    }
}
