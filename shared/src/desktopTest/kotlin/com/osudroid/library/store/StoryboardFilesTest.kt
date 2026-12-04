package com.osudroid.library.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryboardFilesTest {

    @Test
    fun testFindsTheFilesOfEvents() {
        val osu = """
            osu file format v14

            [Events]
            //Background and Video events
            0,0,"bg.jpg",0,0
            Video,500,"Video.mp4"
            //Break Periods
            2,1000,2000
            //Storyboard Layer 0 (Background)
            Sprite,Background,Centre,"SB\sprite.png",320,240
             F,0,0,1000,0,1
            Sample,1000,0,"sb/Sample.wav",100
        """.trimIndent()

        val files = StoryboardFiles.scan(listOf(osu))

        assertEquals(setOf("bg.jpg", "video.mp4", "sb/sprite.png", "sb/sample.wav"), files.paths)
        assertTrue(files.isComplete)
    }

    @Test
    fun testAnimationsKeepEachFrame() {
        val osb = """
            [Events]
            Animation,Foreground,Centre,"sb/star.png",320,240,3,100,LoopForever
        """.trimIndent()

        assertEquals(setOf("sb/star.png", "sb/star0.png", "sb/star1.png", "sb/star2.png"), StoryboardFiles.scan(listOf(osb)).paths)
    }

    @Test
    fun testVariablesOfTheStoryboardAreSubstituted() {
        val osb = """
            [Variables]
            ${'$'}folder=sb/light
            ${'$'}f=x

            [Events]
            Sprite,Foreground,Centre,"${'$'}folder/glow.png",320,240
        """.trimIndent()

        val osu = """
            [Events]
            Sprite,Foreground,Centre,"${'$'}folder/other.png",320,240
        """.trimIndent()

        assertEquals(setOf("sb/light/glow.png", "sb/light/other.png"), StoryboardFiles.scan(listOf(osb, osu)).paths)
    }

    @Test
    fun testEventsNotUnderstoodMakeTheScanIncomplete() {
        val osb = """
            [Events]
            Sprite,Foreground,Centre,"${'$'}undefined/glow.png",320,240
            Animation,Foreground,Centre,"sb/a.png",320,240
        """.trimIndent()

        assertFalse(StoryboardFiles.scan(listOf(osb)).isComplete)
    }
}
