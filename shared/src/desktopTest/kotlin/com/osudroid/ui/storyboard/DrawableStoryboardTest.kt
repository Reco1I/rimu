package com.osudroid.ui.storyboard

import com.osudroid.storyboard.Storyboard
import com.osudroid.storyboard.StoryboardParser
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.time.FramedClock
import com.reco1l.verktex.time.ManualClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawableStoryboardTest {

    private lateinit var drawable: DrawableStoryboard
    private val time = ManualClock()
    private val frames = FramedClock(time, false)

    private fun load(events: String) {
        val storyboard = StoryboardParser.parse(null, "[Events]\n" + events.trimIndent())
        drawable = DrawableStoryboard(storyboard) { null }
        drawable.timing.source = time
    }

    // Seeks to [ms] milliseconds.
    private fun seek(ms: Double) {
        time.time = (ms / 1000).toFloat()
        frames.processFrame()
        drawable.update(frames)
    }

    private fun layer(name: String) = drawable.layers.first { it.layer.name == name }

    private fun shown(name: String = Storyboard.FOREGROUND) = layer(name).shownSprites

    @Test
    fun testShowsSpritesWhileTheyLive() {
        load("""
            Sprite,Foreground,Centre,"a.png",320,240
             F,0,1000,2000,0,1
        """)

        seek(500.0)
        assertTrue(shown().isEmpty())

        seek(1500.0)
        val sprite = shown().single()
        assertEquals(0.5f, sprite.alpha, 1e-4f)
        assertEquals(Anchor.Center, sprite.origin)
        assertEquals(320f, sprite.translationX.resolve(0f), 1e-4f)

        seek(2500.0)
        assertTrue(shown().isEmpty())

        // Back in time, shown again in the state of the time.
        seek(1250.0)
        assertEquals(0.25f, shown().single().alpha, 1e-4f)
    }

    @Test
    fun testMovesScalesAndColours() {
        load("""
            Sprite,Foreground,TopLeft,"a.png",0,0
             M,0,0,1000,0,0,100,200
             S,0,0,1000,1,3
             V,0,0,1000,1,1,2,0.5
             R,0,0,1000,0,1.5707964
             C,0,0,1000,255,255,255,0,0,0
        """)

        seek(500.0)
        val sprite = shown().single()
        assertEquals(50f, sprite.translationX.resolve(0f), 1e-3f)
        assertEquals(100f, sprite.translationY.resolve(0f), 1e-3f)
        // S times V: 2 * 1.5 and 2 * 0.75.
        assertEquals(3f, sprite.scaleX, 1e-3f)
        assertEquals(1.5f, sprite.scaleY, 1e-3f)
        assertEquals(45f, sprite.rotationZ, 1e-3f)
        assertTrue(sprite.color.red < 1f)
    }

    @Test
    fun testFlipsAndBlendingSwitch() {
        load("""
            Sprite,Foreground,Centre,"a.png",0,0
             F,0,0,5000,1
             P,0,1000,2000,H
             P,0,3000,3800,A
             V,0,3900,4000,1,1,-1,1
        """)

        seek(500.0)
        val sprite = shown().single()
        assertFalse(sprite.flippedHorizontal)
        assertEquals(BlendMode.Alpha, sprite.blendMode)

        seek(1500.0)
        assertTrue(sprite.flippedHorizontal)

        seek(2500.0)
        assertFalse(sprite.flippedHorizontal)

        seek(3500.0)
        assertEquals(BlendMode.Additive, sprite.blendMode)

        // A negative vector scale mirrors it too, with a positive scale.
        seek(4500.0)
        assertTrue(sprite.flippedHorizontal)
        assertEquals(1f, sprite.scaleX, 1e-4f)

        seek(1500.0)
        assertTrue(sprite.flippedHorizontal)
        assertEquals(BlendMode.Alpha, sprite.blendMode)
    }

    @Test
    fun testAlphaAboveOneWraps() {
        load("""
            Sprite,Foreground,Centre,"a.png",0,0
             F,0,0,1000,1.25
        """)

        seek(500.0)
        assertEquals(0.25f, shown().single().alpha, 1e-4f)
    }

    @Test
    fun testLoopsPlayEveryIteration() {
        load("""
            Sprite,Foreground,Centre,"a.png",0,0
             L,1000,3
              MX,0,0,1000,0,100
              MX,0,1000,2000,100,0
        """)

        seek(1500.0)
        assertEquals(50f, shown().single().translationX.resolve(0f), 1e-3f)

        // Third iteration, starting at 5000: going back down.
        seek(6500.0)
        assertEquals(50f, shown().single().translationX.resolve(0f), 1e-3f)

        seek(5250.0)
        assertEquals(25f, shown().single().translationX.resolve(0f), 1e-3f)

        // Ends with the loop's last iteration.
        seek(7500.0)
        assertTrue(shown().isEmpty())

        seek(3500.0)
        assertEquals(50f, shown().single().translationX.resolve(0f), 1e-3f)
    }

    @Test
    fun testDrawsInTheStoryboardsOrder() {
        load("""
            Sprite,Foreground,Centre,"first.png",0,0
             F,0,2000,3000,1
            Sprite,Foreground,Centre,"second.png",0,0
             F,0,1000,3000,1
            Sprite,Foreground,Centre,"third.png",0,0
             F,0,1500,3000,1
        """)

        seek(2500.0)
        assertEquals(listOf("first.png", "second.png", "third.png"), shown().map { it.element!!.path })
    }

    @Test
    fun testPassAndFailLayers() {
        load("""
            Sprite,Pass,Centre,"pass.png",0,0
             F,0,0,1000,1
            Sprite,Fail,Centre,"fail.png",0,0
             F,0,0,1000,1
        """)

        assertTrue(layer(Storyboard.PASS).isVisible)
        assertFalse(layer(Storyboard.FAIL).isVisible)

        drawable.isPassing = false

        assertFalse(layer(Storyboard.PASS).isVisible)
        assertTrue(layer(Storyboard.FAIL).isVisible)
    }

    @Test
    fun testAnimationFramesFollowTheClock() {
        val animation = DrawableStoryboardAnimation()
        val element = StoryboardParser.parse(null, """
            [Events]
            Animation,Foreground,Centre,"a.png",0,0,3,100,LoopOnce
             F,0,0,1000,1
        """.trimIndent()).getLayer(Storyboard.FOREGROUND).elements.single() as com.osudroid.storyboard.StoryboardAnimation
        animation.apply(element, listOf(null, null, null))

        assertEquals(0, animation.frameIndexAt(-50.0))
        assertEquals(1, animation.frameIndexAt(150.0))
        assertEquals(2, animation.frameIndexAt(1000.0))
    }

    @Test
    fun testSpritesAreNeverLimitedByTheirLayer() {
        // A sprite larger than the storyboard, as bars moving in from outside of it.
        val sprite = DrawableStoryboardSprite()
        sprite.setSize(2400f, 1600f)

        val size = sprite.measure(LayoutConstraints(0f, 640f, 0f, 480f))
        assertEquals(2400f, size.x, 1e-4f)
        assertEquals(1600f, size.y, 1e-4f)
    }
}
