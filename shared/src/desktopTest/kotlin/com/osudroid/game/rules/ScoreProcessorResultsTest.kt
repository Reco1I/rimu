package com.osudroid.game.rules

import com.osudroid.beatmaps.hitwindows.DroidHitWindow
import com.osudroid.beatmaps.constants.HitObjectType
import com.reco1l.verktex.data.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ScoreProcessorResultsTest {

    private val hitWindow = DroidHitWindow(5f)

    private val score
        get() = processor.populateScore()

    private val processor = ScoreProcessor(beatmapNoteCount = 100, beatmapMaxCombo = 100, hitWindow = hitWindow)

    private fun event(result: JudgementResult, part: SliderPart? = null) =
        HitEvent(0, HitObjectType.Normal, result, part, 0f, Vec2(0f, 0f), null, 32f)

    @Test
    fun `Results are applied, then kept in the hit events`() {
        val told = mutableListOf<HitEvent>()
        processor.hitEvents.bindCollectionChanged { told += it.added; assertEquals(1, processor.combo.value) }

        val hit = event(JudgementResult.Great)
        assertEquals(ShownJudgement.Great, processor.applyResult(hit, endCombo = false))

        assertEquals(1, told.size)
        assertSame(hit, told[0])
    }

    @Test
    fun `The end of a slider is judged as a slider tail`() {
        processor.applyResult(event(JudgementResult.Great), endCombo = false, incrementCombo = true, sliderTail = true)

        assertEquals(1, score.sliderEndHits)
    }

    @Test
    fun `A part of a slider shows its points when hit and nothing when missed`() {
        val told = mutableListOf<HitEvent>()
        processor.hitEvents.bindCollectionChanged { told += it.added }

        assertEquals(ShownJudgement.SliderPoint, processor.applySliderPartResult(event(JudgementResult.Great, SliderPart.Head)))
        assertNull(processor.applySliderPartResult(event(JudgementResult.Miss, SliderPart.Tick)))

        assertEquals(2, told.size)
        assertEquals(0, processor.combo.value)
    }

    @Test
    fun `Hit offsets within the meh window count for the timing, every one kept`() {
        val told = mutableListOf<Float>()
        processor.hitOffsets.bindCollectionChanged { change -> told += change.added.map { it.offset } }

        val outside = hitWindow.mehWindow / 1000 + 0.01

        processor.applyHitOffset(HitObjectType.Normal, 0.01)
        processor.applyHitOffset(HitObjectType.Normal, -outside)
        processor.applyHitOffset(HitObjectType.Spinner, 0.0)

        // Only the first: the second is outside the window and a spinner's isn't kept.
        assertEquals(10.0, score.averageHitOffset, 1e-9)
        assertEquals(0.0, score.negativeHitError, 1e-9)
        assertEquals(listOf(0.01f, (-outside).toFloat(), 0f), told)
    }
}
