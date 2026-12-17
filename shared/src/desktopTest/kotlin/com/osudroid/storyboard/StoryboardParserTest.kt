package com.osudroid.storyboard

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.math.Easing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryboardParserTest {

    private val osb = """
        [General]
        UseSkinSprites: 1
        WidescreenStoryboard: 1

        [Variables]
        ${'$'}x=320
        ${'$'}xy=320,240

        [Events]
        //Storyboard Layer 0 (Background)
        Sprite,Background,Centre,"sb\bg.jpg",${'$'}xy
         F,0,1000,2000,0,1
         M,1,1000,,100,200,300,400
         MX,2,0,500,10
         S,3,0,1000,0.5,1
         V,4,0,1000,1,2,3,4
         R,0,0,1000,0,3.1415927
         C,0,0,1000,255,0,0,0,255,0
         P,0,0,0,A
         P,0,1000,2000,H
         L,5000,4
          F,0,0,500,1,0
          F,0,500,1000,0,1
         F,0,9000,9500,1,0
         T,HitSoundClap,0,10000,2
          S,0,0,100,1,1.2
        Animation,Foreground,BottomRight,"sb/anim.png",${'$'}x,0,3,100,LoopOnce
         F,0,0,100,1
        Sample,1500,3,"sb/hit.wav",60
        Sprite,UnknownLayer,Centre,"broken.png",0,0
        Sprite,Pass,TopLeft,"pass.png",0,0
         F,0,0,1000,1
        Sprite,4,9,"overlay.png",1,2
         F,0,0,1000,1
    """.trimIndent()

    @Test
    fun testReadsGeneral() {
        val storyboard = StoryboardParser.parse(null, osb)

        assertTrue(storyboard.useSkinSprites)
        assertTrue(storyboard.isWidescreen)
    }

    @Test
    fun testReadsSpritesWithVariables() {
        val storyboard = StoryboardParser.parse(null, osb)
        val sprite = storyboard.getLayer(Storyboard.BACKGROUND).elements.single() as StoryboardSprite

        assertEquals("sb\\bg.jpg", sprite.path)
        assertEquals(Anchor.Center, sprite.origin)
        assertEquals(Vec2(320f, 240f), sprite.initialPosition)
        assertEquals(StoryboardElementSource.Shared, sprite.source)
    }

    @Test
    fun testReadsCommands() {
        val sprite = StoryboardParser.parse(null, osb).getLayer(Storyboard.BACKGROUND).elements.single() as StoryboardSprite
        val commands = sprite.commands

        val fade = commands[StoryboardProperty.Alpha].first()
        assertEquals(1000.0, fade.startTime, 0.0)
        assertEquals(2000.0, fade.endTime, 0.0)
        assertEquals(1f, fade.endValue)

        // An empty end time is the start time, and a move is both coordinates.
        val x = commands[StoryboardProperty.X]
        assertEquals(2, x.size)
        assertEquals(10f, x[0].startValue)
        assertEquals(10f, x[0].endValue)
        assertSame(Easing.InQuad, x[0].easing)
        assertEquals(1000.0, x[1].endTime, 0.0)
        assertEquals(300f, x[1].endValue)
        assertSame(Easing.OutQuad, x[1].easing)
        assertEquals(400f, commands[StoryboardProperty.Y].single().endValue)

        assertSame(Easing.InQuad, commands[StoryboardProperty.Scale].single().easing)
        assertEquals(Vec2(3f, 4f), commands[StoryboardProperty.VectorScale].single().endValue)
        assertEquals(180f, commands[StoryboardProperty.Rotation].single().endValue as Float, 1e-3f)
        assertEquals(Color3(0f, 1f, 0f), commands[StoryboardProperty.Colour].single().endValue)

        // A switch without duration stays on, one with a duration goes back off at its end.
        val additive = commands[StoryboardProperty.Blending].single()
        assertEquals(true, additive.startValue)
        assertEquals(true, additive.endValue)
        val flip = commands[StoryboardProperty.FlipH].single()
        assertEquals(false, flip.endValue)
    }

    @Test
    fun testReadsLoopsAndLeavesThem() {
        val sprite = StoryboardParser.parse(null, osb).getLayer(Storyboard.BACKGROUND).elements.single() as StoryboardSprite
        val loop = sprite.loopingGroups.single()

        // The loop count is how many times it plays.
        assertEquals(4, loop.totalIterations)
        assertEquals(5000.0, loop.startTime, 0.0)
        assertEquals(6000.0, loop.endTime, 0.0)
        assertSame(loop, loop[StoryboardProperty.Alpha][0].loop)

        // The command after the loop, at the first level, is the sprite's.
        assertEquals(9000.0, sprite.commands[StoryboardProperty.Alpha].last().startTime, 0.0)
    }

    @Test
    fun testReadsTriggers() {
        val sprite = StoryboardParser.parse(null, osb).getLayer(Storyboard.BACKGROUND).elements.single() as StoryboardSprite
        val trigger = sprite.triggerGroups.single()

        assertEquals("HitSoundClap", trigger.triggerName)
        assertEquals(-2, trigger.groupNumber)
        assertTrue(trigger.isActiveAt(5000.0))
        assertFalse(trigger.isActiveAt(10001.0))
        assertEquals(1, trigger[StoryboardProperty.Scale].size)
    }

    @Test
    fun testReadsAnimationsSamplesAndLayers() {
        val storyboard = StoryboardParser.parse(null, osb)

        val animation = storyboard.getLayer(Storyboard.FOREGROUND).elements.filterIsInstance<StoryboardAnimation>().single()
        assertEquals(3, animation.frameCount)
        assertEquals(100.0, animation.frameDelay, 0.0)
        assertEquals(AnimationLoopType.LoopOnce, animation.loopType)
        assertEquals(Anchor.BottomRight, animation.origin)
        assertEquals("sb/anim2.png", animation.framePath(2))

        val hit = storyboard.getLayer(Storyboard.FOREGROUND).elements.filterIsInstance<StoryboardSample>().single()
        assertEquals(1500.0, hit.startTime, 0.0)
        assertEquals(60, hit.volume)

        // Layers by number, and an origin by number.
        val overlay = storyboard.getLayer(Storyboard.OVERLAY).elements.single() as StoryboardSprite
        assertEquals(Anchor.BottomRight, overlay.origin)
        assertEquals(1, storyboard.getLayer(Storyboard.PASS).elements.size)
    }

    @Test
    fun testSkipsLinesItCantRead() {
        val storyboard = StoryboardParser.parse(null, osb)

        // The sprite of an unknown layer is skipped, as are its commands, and what follows is still read.
        assertTrue(storyboard.allLayers.flatMap { it.elements }.none { it.path == "broken.png" })
        assertEquals(1, storyboard.getLayer(Storyboard.PASS).elements.size)
    }

    @Test
    fun testOldFormatsScaleTheFrameDelay() {
        val osu = """
            osu file format v5

            [Events]
            Animation,Foreground,Centre,"a.png",0,0,2,100
             F,0,0,100,1
        """.trimIndent()

        val animation = StoryboardParser.parse(osu, null).getLayer(Storyboard.FOREGROUND).elements.single() as StoryboardAnimation

        assertEquals(StoryboardElementSource.Beatmap, animation.source)
        assertEquals(kotlin.math.round(1.5) * 1.186 * (1000 / 60.0), animation.frameDelay, 1e-9)
        assertEquals(AnimationLoopType.LoopForever, animation.loopType)
    }

    @Test
    fun testCustomLayersGoInFront() {
        val storyboard = Storyboard()
        val custom = storyboard.getLayer("Custom")

        assertTrue(custom.depth < storyboard.getLayer(Storyboard.FOREGROUND).depth)
        assertTrue(custom.depth > storyboard.getLayer(Storyboard.OVERLAY).depth)
        assertEquals(Storyboard.OVERLAY, storyboard.layersInDrawOrder.last().name)
        assertEquals(Storyboard.VIDEO, storyboard.layersInDrawOrder.first().name)
    }

    @Test
    fun testReplacesBackground() {
        val storyboard = StoryboardParser.parse(null, osb)

        assertTrue(storyboard.replacesBackground("SB/BG.jpg"))
        assertFalse(storyboard.replacesBackground("other.jpg"))
        assertFalse(storyboard.replacesBackground(null))
        assertNull(StoryboardParser.parse("osu file format v14", null).earliestEventTime)
    }
}
