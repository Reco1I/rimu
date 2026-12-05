package com.osudroid.utils

import com.osudroid.GameMode
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.SliderPath
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.beatmaps.sections.BeatmapControlPoints
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.reco1l.verktex.data.Vec2
import org.junit.Assert
import org.junit.Test

class HitObjectGenerationUtilsTest {
    @Test
    fun `Test horizontal reflection`() {
        createSlider().apply {
            HitObjectGenerationUtils.reflectHorizontallyAlongPlayfield(this)

            Assert.assertEquals(Vec2(412f, 100f), position)
            Assert.assertEquals(Vec2(212f, 100f), endPosition)
            Assert.assertEquals(Vec2(312f, 100f), nestedHitObjects[1].position)
        }
    }

    @Test
    fun `Test vertical reflection`() {
        createSlider().apply {
            HitObjectGenerationUtils.reflectVerticallyAlongPlayfield(this)

            Assert.assertEquals(Vec2(100f, 284f), position)
            Assert.assertEquals(Vec2(300f, 284f), endPosition)
            Assert.assertEquals(Vec2(200f, 284f), nestedHitObjects[1].position)
        }
    }

    @Test
    fun `Test flip slider in place horizontally`() {
        val slider = createSlider()

        HitObjectGenerationUtils.flipSliderInPlaceHorizontally(slider)

        slider.apply {
            Assert.assertEquals(Vec2(100f, 100f), position)
            Assert.assertEquals(Vec2(100f, 100f), head.position)
            Assert.assertEquals(Vec2(0f, 100f), nestedHitObjects[1].position)
            Assert.assertEquals(Vec2(-100f, 100f), endPosition)
            Assert.assertEquals(Vec2(-100f, 100f), tail.position)
            Assert.assertEquals(Vec2(-200f, 0f), path.controlPoints[1])
        }
    }

    private fun createSlider() = Slider(
        0.0, Vec2(100f, 100f), 0, SliderPath(
            SliderPathType.Linear, listOf(Vec2(0f), Vec2(200f, 0f)), 200.0
        ), true, 0, mutableListOf()
    ).apply { applyDefaults(BeatmapControlPoints(), BeatmapDifficulty(), GameMode.Droid) }
}