package com.osudroid.ui.storyboard

import com.osudroid.beatmaps.constants.SampleBank
import com.osudroid.beatmaps.hitobjects.BankHitSampleInfo
import com.osudroid.storyboard.Storyboard
import com.osudroid.storyboard.StoryboardParser
import com.osudroid.ui.storyboard.StoryboardTriggerController.HitSampleTrigger
import com.reco1l.verktex.time.FramedClock
import com.reco1l.verktex.time.ManualClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryboardTriggerControllerTest {

    private fun sample(name: String, bank: SampleBank, customSampleBank: Int = 0) =
        BankHitSampleInfo(name, bank, customSampleBank)

    @Test
    fun testParsesHitSoundTriggers() {
        assertNull(HitSampleTrigger.parse("Passing"))

        val any = HitSampleTrigger.parse("HitSound")!!
        assertNull(any.normalBank)
        assertNull(any.additionName)

        // A single bank before an addition is the addition's.
        val softClap = HitSampleTrigger.parse("HitSoundSoftClap")!!
        assertEquals(SampleBank.Soft, softClap.additionBank)
        assertNull(softClap.normalBank)
        assertEquals(BankHitSampleInfo.HIT_CLAP, softClap.additionName)

        val both = HitSampleTrigger.parse("HitSoundDrumNormalWhistle2")!!
        assertEquals(SampleBank.Drum, both.normalBank)
        assertEquals(SampleBank.Normal, both.additionBank)
        assertEquals("2", both.suffix)

        assertEquals(SampleBank.Soft, HitSampleTrigger.parse("hitsoundsoft")!!.normalBank)
        assertNull(HitSampleTrigger.parse("HitSoundAll")!!.normalBank)
    }

    @Test
    fun testMatchesHitSamples() {
        val normal = sample(BankHitSampleInfo.HIT_NORMAL, SampleBank.Soft)
        val clap = sample(BankHitSampleInfo.HIT_CLAP, SampleBank.Drum)

        assertTrue(HitSampleTrigger.parse("HitSound")!!.matches(listOf(normal)))
        assertTrue(HitSampleTrigger.parse("HitSoundClap")!!.matches(listOf(normal, clap)))
        assertFalse(HitSampleTrigger.parse("HitSoundClap")!!.matches(listOf(normal)))
        assertTrue(HitSampleTrigger.parse("HitSoundSoft")!!.matches(listOf(normal, clap)))
        assertFalse(HitSampleTrigger.parse("HitSoundNormal")!!.matches(listOf(normal)))
        assertTrue(HitSampleTrigger.parse("HitSoundDrumClap")!!.matches(listOf(normal, clap)))
        assertFalse(HitSampleTrigger.parse("HitSoundSoftClap")!!.matches(listOf(normal, clap)))

        // The suffix is the custom sample bank, from the second.
        val custom = sample(BankHitSampleInfo.HIT_NORMAL, SampleBank.Normal, customSampleBank = 2)
        assertTrue(HitSampleTrigger.parse("HitSound2")!!.matches(listOf(custom)))
        assertFalse(HitSampleTrigger.parse("HitSound3")!!.matches(listOf(custom)))
        assertFalse(HitSampleTrigger.parse("HitSound2")!!.matches(listOf(normal)))
    }

    @Test
    fun testTriggersPlayTheirCommandsFromWhenTheyFire() {
        val storyboard = StoryboardParser.parse(null, """
            [Events]
            Sprite,Foreground,Centre,"a.png",0,0
             F,0,0,10000,1
             S,0,0,0,1
             T,HitObjectHit,1000,5000
              S,0,0,500,2,1
             T,Failing
              F,0,0,0,0.5
        """.trimIndent())
        val drawable = DrawableStoryboard(storyboard) { null }
        val time = ManualClock()
        val frames = FramedClock(time, false)
        drawable.timing.source = time

        fun seek(ms: Double) {
            time.time = (ms / 1000).toFloat()
            frames.processFrame()
            drawable.update(frames)
        }

        fun sprite() = drawable.layers.first { it.layer.name == Storyboard.FOREGROUND }.shownSprites.single()

        // Before its window, nothing.
        seek(500.0)
        drawable.triggers.onHitObjectHit()
        seek(600.0)
        assertEquals(1f, sprite().scaleX, 1e-4f)

        seek(2000.0)
        drawable.triggers.onHitObjectHit()
        seek(2250.0)
        assertEquals(1.5f, sprite().scaleX, 1e-4f)
        seek(3000.0)
        assertEquals(1f, sprite().scaleX, 1e-4f)

        drawable.isPassing = false
        seek(3100.0)
        assertEquals(0.5f, sprite().alpha, 1e-4f)
        assertFalse(drawable.isPassing)

        // Starting over drops what the triggers played.
        drawable.reapply()
        seek(3200.0)
        assertEquals(1f, sprite().alpha, 1e-4f)
        assertTrue(drawable.isPassing)
    }
}
