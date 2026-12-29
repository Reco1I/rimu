package com.osudroid.game.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreProcessorTest {

    private val score
        get() = processor.populateScore()

    private val processor = ScoreProcessor(beatmapNoteCount = 100, beatmapMaxCombo = 100)

    @Test
    fun `A combo of 300s ends in a geki`() {
        assertEquals(ShownJudgement.Great, processor.applyObject(JudgementResult.Great, false))
        assertEquals(ShownJudgement.GreatGeki, processor.applyObject(JudgementResult.Great, true))

        assertEquals(2, score.hit300)
        assertEquals(1, score.hit300k)
        assertEquals(2, processor.combo.value)
    }

    @Test
    fun `A combo with a 100 or a 50 ends in a katu`() {
        processor.applyObject(JudgementResult.Ok, false)
        assertEquals(ShownJudgement.GreatKatu, processor.applyObject(JudgementResult.Great, true))

        processor.applyObject(JudgementResult.Meh, false)
        assertEquals(ShownJudgement.OkKatu, processor.applyObject(JudgementResult.Ok, true))

        assertEquals(0, score.hit300k)
        assertEquals(1, score.hit100k)
    }

    @Test
    fun `A combo with a miss ends in neither`() {
        assertEquals(ShownJudgement.Miss, processor.applyObject(JudgementResult.Miss, false))
        assertEquals(ShownJudgement.Great, processor.applyObject(JudgementResult.Great, true))
        assertEquals(ShownJudgement.GreatGeki, processor.applyObject(JudgementResult.Great, true))

        assertEquals(1, score.misses)
        assertEquals(1, score.hit300k)
    }

    @Test
    fun `A miss ending its combo keeps its flags into the next combo, as the game always did`() {
        processor.applyObject(JudgementResult.Miss, true)
        assertTrue(processor.comboWasMissed)

        assertEquals(ShownJudgement.Great, processor.applyObject(JudgementResult.Great, true))
        assertFalse(processor.comboWasMissed)
    }

    @Test
    fun `A miss breaks the combo`() {
        repeat(5) { processor.applyObject(JudgementResult.Great, false) }
        processor.applyObject(JudgementResult.Miss, false)

        assertEquals(0, processor.combo.value)
        assertEquals(5, score.maxCombo)
    }

    @Test
    fun `Slider parts add to the combo and to their counts`() {
        assertEquals(ShownJudgement.SliderPoint, processor.applySliderPart(SliderPart.Head))
        assertEquals(ShownJudgement.SliderTick, processor.applySliderPart(SliderPart.Tick))
        assertEquals(ShownJudgement.SliderPoint, processor.applySliderPart(SliderPart.Repeat))
        assertEquals(ShownJudgement.GreatGeki, processor.applySliderTail(JudgementResult.Great, true, true))

        assertEquals(1, score.sliderHeadHits)
        assertEquals(1, score.sliderTickHits)
        assertEquals(1, score.sliderRepeatHits)
        assertEquals(1, score.sliderEndHits)
        assertEquals(4, processor.combo.value)
    }

    @Test
    fun `An untracked slider end judges the slider without adding to the combo`() {
        processor.applySliderPart(SliderPart.Head)
        processor.applySliderTail(JudgementResult.Ok, false, false)

        assertEquals(0, score.sliderEndHits)
        assertEquals(1, score.hit100)
        assertEquals(1, processor.combo.value)
    }

    @Test
    fun `A missed slider part only breaks the combo`() {
        processor.applySliderPart(SliderPart.Head)
        processor.applySliderPartMiss()

        assertEquals(0, processor.combo.value)
        assertEquals(0, score.misses)
    }

    @Test
    fun `Spinner bonus spins add score and nothing else`() {
        processor.applySpinnerBonus()

        assertEquals(1000L, score.rawScore)
        assertEquals(0, processor.combo.value)
        assertEquals(0, score.notesHit)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `The tail of a slider is judged as the slider`() {
        processor.applySliderPart(SliderPart.Tail)
    }
}
