package com.osudroid.game.play.components

import com.reco1l.verktex.data.Vec2
import org.junit.Assert.assertEquals
import org.junit.Test

class GameplayBackgroundTest {

    private fun assertSize(width: Float, height: Float, actual: Vec2) {
        assertEquals(width, actual.x, 0.01f)
        assertEquals(height, actual.y, 0.01f)
    }

    @Test
    fun testVideosAreFitInTheHeightOfTheWindow() {
        // In a wider window, the sides are left to the background.
        assertSize(1280f, 720f, GameplayBackground.videoSize(1920f, 1080f, 1600f, 720f, isWidescreen = true))
        assertSize(1280f, 720f, GameplayBackground.videoSize(1920f, 1080f, 1280f, 720f, isWidescreen = true))

        // In a narrower one, they're cropped.
        assertSize(960f, 720f, GameplayBackground.videoSize(1920f, 1080f, 960f, 720f, isWidescreen = true))
    }

    @Test
    fun testVideosFillTheBoxOfTheStoryboard() {
        // A 4:3 video fills the 16:9 box, cropped, but under a 4:3 storyboard it's shown whole.
        assertSize(1280f, 720f, GameplayBackground.videoSize(640f, 480f, 1600f, 720f, isWidescreen = true))
        assertSize(960f, 720f, GameplayBackground.videoSize(640f, 480f, 1600f, 720f, isWidescreen = false))

        // A 16:9 video isn't limited to the width of a 4:3 storyboard.
        assertSize(1280f, 720f, GameplayBackground.videoSize(1920f, 1080f, 1600f, 720f, isWidescreen = false))
    }
}
