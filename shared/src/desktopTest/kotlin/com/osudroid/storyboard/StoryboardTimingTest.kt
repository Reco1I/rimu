package com.osudroid.storyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class StoryboardTimingTest {

    private fun sprite(vararg commands: String): StoryboardSprite {
        val text = "[Events]\nSprite,Foreground,Centre,\"a.png\",0,0\n" + commands.joinToString("\n") { " $it" }
        return StoryboardParser.parse(null, text).getLayer(Storyboard.FOREGROUND).elements.single() as StoryboardSprite
    }

    @Test
    fun testStartsWithItsFirstCommand() {
        val sprite = sprite("M,0,500,1000,0,0,10,10", "F,0,1000,2000,1,0")

        assertEquals(500.0, sprite.startTime, 0.0)
        assertEquals(2000.0, sprite.endTime, 0.0)
    }

    @Test
    fun testInvisibleFadesDontStartIt() {
        // Faded from 0 to 0 long before it shows: it starts once an alpha command shows it.
        val sprite = sprite("F,0,0,0,0", "M,0,0,10000,0,0,10,10", "F,0,4000,5000,0,1")

        assertEquals(4000.0, sprite.startTime, 0.0)
        assertEquals(0.0, sprite.earliestTransformTime, 0.0)
    }

    @Test
    fun testLoopsShowEveryIteration() {
        val sprite = sprite("L,1000,3", "  F,0,0,500,1,0", "  F,0,500,1000,0,1")

        assertEquals(1000.0, sprite.startTime, 0.0)
        // osu!stable ends a loop after its first iteration, but it's shown through every one.
        assertEquals(2000.0, sprite.endTime, 0.0)
        assertEquals(4000.0, sprite.endTimeForDisplay, 0.0)
    }

    @Test
    fun testEventTimes() {
        val text = """
            [Events]
            Sprite,Foreground,Centre,"a.png",0,0
             F,0,1000,2000,1,0
            Sprite,Foreground,Centre,"b.png",0,0
            Sample,500,0,"s.wav",100
            Sprite,Background,Centre,"c.png",0,0
             F,0,1500,8000,1,0
        """.trimIndent()

        val storyboard = StoryboardParser.parse(null, text)

        // The sprite without commands isn't counted.
        assertEquals(500.0, storyboard.earliestEventTime!!, 0.0)
        assertEquals(8000.0, storyboard.latestEventTime!!, 0.0)
    }
}
