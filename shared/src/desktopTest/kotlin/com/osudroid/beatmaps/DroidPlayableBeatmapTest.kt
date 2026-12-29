package com.osudroid.beatmaps

import com.osudroid.mods.implementations.ModCustomSpeed
import com.osudroid.mods.implementations.ModDifficultyAdjust
import com.osudroid.mods.implementations.ModHardRock
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.mods.implementations.ModReallyEasy
import com.osudroid.GameMode
import com.reco1l.verktex.data.Vec2
import org.junit.Assert
import org.junit.Test

class DroidPlayableBeatmapTest : PlayableBeatmapTest() {
    @Test
    fun `Test creation without mods`() {
        createBasePlayableBeatmap(GameMode.Droid).createDroidPlayableBeatmap().apply {
            Assert.assertEquals(14, formatVersion)
            Assert.assertEquals(3, hitObjects.objects.size)

            hitObjects.objects[0].apply {
                Assert.assertEquals(1000.0, startTime, 0.0)
                Assert.assertEquals(Vec2(256f, 192f), position)
                Assert.assertEquals(0.98029613f, difficultyScale, 1e-2f)
                Assert.assertEquals(0.98029613f, gameplayScale, 1e-2f)
                Assert.assertEquals(1200.0, timePreempt, 0.0)
            }

            hitObjects.objects[1].apply {
                Assert.assertEquals(2000.0, startTime, 0.0)
                Assert.assertEquals(Vec2(320f, 192f), position)
                Assert.assertEquals(0.98029613f, difficultyScale, 1e-2f)
                Assert.assertEquals(0.98029613f, gameplayScale, 1e-2f)
                Assert.assertEquals(1200.0, timePreempt, 0.0)
            }

            hitObjects.objects[2].apply {
                Assert.assertEquals(3000.0, startTime, 0.0)
                Assert.assertEquals(Vec2(384f, 192f), position)
                Assert.assertEquals(0.98029613f, difficultyScale, 1e-2f)
                Assert.assertEquals(0.98029613f, gameplayScale, 1e-2f)
                Assert.assertEquals(1200.0, timePreempt, 0.0)
            }
        }
    }

    @Test
    fun `Test creation with Hard Rock`() {
        createBasePlayableBeatmap(GameMode.Droid).createDroidPlayableBeatmap(listOf(ModHardRock())).apply {
            val firstObject = hitObjects.objects[0]

            Assert.assertEquals(192f, firstObject.position.y, 0f)
            Assert.assertEquals(0.8752531f, firstObject.difficultyScale, 1e-2f)
            Assert.assertEquals(0.8752531f, firstObject.gameplayScale, 1e-2f)
            Assert.assertEquals(900.0, firstObject.timePreempt, 0.0)
        }
    }

    @Test
    fun `Test creation with Hidden`() {
        createBasePlayableBeatmap(GameMode.Droid).createDroidPlayableBeatmap(listOf(ModHidden())).apply {
            val firstObject = hitObjects.objects[0]

            Assert.assertEquals(1200.0, firstObject.timePreempt, 1e-2)
            Assert.assertEquals(480.0, firstObject.timeFadeIn, 1e-2)
        }
    }

    @Test
    fun `Test creation with Custom Speed`() {
        createBasePlayableBeatmap(GameMode.Droid).createDroidPlayableBeatmap(listOf(ModCustomSpeed(2f))).apply {
            val firstObject = hitObjects.objects[0]

            Assert.assertEquals(1000.0, firstObject.startTime, 1e-2)
            Assert.assertEquals(1200.0, firstObject.timePreempt, 1e-2)
        }
    }

    @Test
    fun `Test creation with Really Easy`() {
        createBasePlayableBeatmap(GameMode.Droid).createDroidPlayableBeatmap(
            listOf(
                ModReallyEasy(),
                ModCustomSpeed(1.25f)
            )
        ).apply {
            val firstObject = hitObjects.objects[0]

            Assert.assertEquals(1000.0, firstObject.startTime, 1e-2)
            Assert.assertEquals(1.1553679f, firstObject.difficultyScale, 1e-2f)
            Assert.assertEquals(1.1553679f, firstObject.gameplayScale, 1e-2f)
            Assert.assertEquals(1290.0, firstObject.timePreempt, 1e-2)
        }
    }

    @Test
    fun `Test creation with Difficulty Adjust no override`() {
        createBasePlayableBeatmap(GameMode.Droid).createDroidPlayableBeatmap(
            listOf(
                ModReallyEasy(),
                ModCustomSpeed(1.25f),
                ModDifficultyAdjust()
            )
        ).apply {
            val firstObject = hitObjects.objects[0]

            Assert.assertEquals(1000.0, firstObject.startTime, 1e-2)
            Assert.assertEquals(1.1553679f, firstObject.difficultyScale, 1e-2f)
            Assert.assertEquals(1.1553679f, firstObject.gameplayScale, 1e-2f)
            Assert.assertEquals(1290.0, firstObject.timePreempt, 1e-2)
        }
    }

    @Test
    fun `Test creation with Difficulty Adjust override`() {
        createBasePlayableBeatmap(GameMode.Droid).createDroidPlayableBeatmap(
            listOf(
                ModReallyEasy(),
                ModCustomSpeed(1.25f),
                ModHardRock(),
                ModDifficultyAdjust(4f)
            )
        ).apply {
            val firstObject = hitObjects.objects[0]

            Assert.assertEquals(1000.0, firstObject.startTime, 1e-2)
            Assert.assertEquals(1.0503248f, firstObject.difficultyScale, 1e-2f)
            Assert.assertEquals(1.0503248f, firstObject.gameplayScale, 1e-2f)
            Assert.assertEquals(1012.0, firstObject.timePreempt, 1e-2)
        }
    }

    @Test
    fun `Test hit window`() {
        createBasePlayableBeatmap(GameMode.Droid).createDroidPlayableBeatmap().apply {
            Assert.assertEquals(75.0, hitWindow.greatWindow, 0.0)
            Assert.assertEquals(150.0, hitWindow.okWindow, 0.0)
            Assert.assertEquals(250.0, hitWindow.mehWindow, 0.0)
        }
    }
}