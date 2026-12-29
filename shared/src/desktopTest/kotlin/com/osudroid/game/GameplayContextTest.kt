package com.osudroid.game

import com.osudroid.mods.implementations.ModAutoplay
import com.osudroid.mods.implementations.ModEasy
import com.osudroid.mods.implementations.ModHardRock
import com.osudroid.mods.implementations.ModNoFail
import com.osudroid.mods.implementations.ModPerfect
import com.osudroid.mods.implementations.ModScoreV2
import com.osudroid.mods.implementations.ModSuddenDeath
import com.osudroid.mods.ModHashMap
import com.osudroid.game.rules.HitJudging
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.osudroid.mods.hooks.IModHasFailCondition.FailBehavior
import com.osudroid.mods.Mod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameplayContextTest {

    private fun context(vararg mods: Mod) = GameplayContext(mods = ModHashMap().apply { mods.forEach { put(it) } })

    @Test
    fun `A slider is judged by the parts hit`() {
        assertEquals(JudgementResult.Great, HitJudging.judgeSlider(4, 4))
        assertEquals(JudgementResult.Ok, HitJudging.judgeSlider(2, 4))
        assertEquals(JudgementResult.Meh, HitJudging.judgeSlider(1, 4))
        assertEquals(JudgementResult.Miss, HitJudging.judgeSlider(0, 4))
    }

    @Test
    fun `Score V2 caps a slider by its head`() {
        val context = context(ModScoreV2())

        assertEquals(JudgementResult.Great, context.applyToSliderResult(JudgementResult.Great, JudgementResult.Great))
        assertEquals(JudgementResult.Ok, context.applyToSliderResult(JudgementResult.Great, JudgementResult.Ok))
        assertEquals(JudgementResult.Meh, context.applyToSliderResult(JudgementResult.Great, JudgementResult.Miss))
        assertEquals(JudgementResult.Meh, context.applyToSliderResult(JudgementResult.Ok, JudgementResult.Meh))
        assertEquals(JudgementResult.Miss, context.applyToSliderResult(JudgementResult.Miss, JudgementResult.Great))

        // Without it, the head doesn't count.
        assertEquals(JudgementResult.Great, context().applyToSliderResult(JudgementResult.Great, JudgementResult.Miss))
    }

    @Test
    fun `Sudden Death fails on any miss`() {
        val context = context(ModSuddenDeath())

        assertEquals(FailBehavior.Fail, context.failBehaviorOn(JudgementResult.Miss, null))
        assertEquals(FailBehavior.Fail, context.failBehaviorOn(JudgementResult.Miss, SliderPart.Tick))
        assertNull(context.failBehaviorOn(JudgementResult.Meh, null))
    }

    @Test
    fun `Perfect restarts on a whole object below a 300`() {
        val context = context(ModPerfect())

        assertEquals(FailBehavior.Restart, context.failBehaviorOn(JudgementResult.Ok, null))
        assertEquals(FailBehavior.Restart, context.failBehaviorOn(JudgementResult.Miss, null))
        assertNull(context.failBehaviorOn(JudgementResult.Great, null))
        // A missed part of a slider only breaks the combo.
        assertNull(context.failBehaviorOn(JudgementResult.Miss, SliderPart.Tick))
    }

    @Test
    fun `The mods give what they do`() {
        assertTrue(context().canFail)
        assertFalse(context(ModNoFail()).canFail)
        assertFalse(context(ModAutoplay()).canFail)

        assertEquals(0, context().lives)
        assertEquals(3, context(ModEasy()).lives)

        assertFalse(context().reflectsInput)
        assertTrue(context(ModHardRock()).reflectsInput)

        assertNull(context().replayCreator)
        assertNotNull(context(ModAutoplay()).replayCreator)
    }
}
