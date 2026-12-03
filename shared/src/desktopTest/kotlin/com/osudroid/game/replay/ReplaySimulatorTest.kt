package com.osudroid.game.replay

import TestResourceManager
import com.osudroid.beatmaps.IBeatmap
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.beatmaps.parser.BeatmapParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.nsu.ccfit.zuev.osu.scoring.ResultType

class ReplaySimulatorTest {

    private val beatmap: IBeatmap by lazy {
        val file = TestResourceManager.getBeatmapFile("Kenji Ninuma - DISCOPRINCE (peppy) [Normal]")!!
        BeatmapParser(file.path).parse(true)!!.createDroidPlayableBeatmap()
    }

    private fun simulateAutoplay(reflectsInput: Boolean): Array<HitObjectResult> {
        val objects = beatmap.hitObjects.objects
        val replay = AutoplayGenerator(objects, reflectsInput).generate()
        return ReplaySimulator(beatmap, reflectsInput).simulate(replay)
    }

    private fun assertPerfect(results: Array<HitObjectResult>) {
        val objects = beatmap.hitObjects.objects
        assertEquals(objects.size, results.size)

        for (i in objects.indices) {
            val obj = objects[i]
            val result = results[i]

            assertEquals("Object $i (${obj::class.simpleName} at ${obj.startTime})", ResultType.HIT300.id, result.result)

            when (obj) {
                is Spinner -> assertEquals("Object $i", 3, result.accuracy % 4)
                is Slider -> {
                    assertEquals("Object $i", 0, result.accuracy.toInt())
                    for (j in 0 until obj.nestedHitObjects.size - 1) {
                        assertTrue("Object $i, part $j", result.tickSet!![j])
                    }
                }
                else -> assertEquals("Object $i", 0, result.accuracy.toInt())
            }
        }
    }

    @Test
    fun `Autoplay's frames hit every object perfectly`() {
        assertPerfect(simulateAutoplay(reflectsInput = false))
    }

    @Test
    fun `Autoplay's frames hit every object perfectly when the input is flipped`() {
        assertPerfect(simulateAutoplay(reflectsInput = true))
    }

    @Test
    fun `No frames miss every object`() {
        val results = ReplaySimulator(beatmap, reflectsInput = false).simulate(ru.nsu.ccfit.zuev.osu.scoring.Replay())
        assertTrue(results.all { it.result == ResultType.MISS.id || it.result == 0.toByte() })
    }
}
