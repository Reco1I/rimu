package com.osudroid.game.replay

import TestResourceManager
import com.osudroid.beatmaps.IBeatmap
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.beatmaps.parser.BeatmapParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.osudroid.game.rules.JudgementResult
import com.osudroid.replay.Replay
import com.osudroid.replay.TouchType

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

            assertEquals("Object $i (${obj::class.simpleName} at ${obj.startTime})", JudgementResult.Great, result.result)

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

    // A beatmap whose objects are close enough to each other to try the hit policy.
    private val denseBeatmap: IBeatmap by lazy {
        val file = TestResourceManager.getBeatmapFile("YOASOBI - Love Letter (ohm002) [Please accept my overflowing emotions.]")!!
        BeatmapParser(file.path).parse(true)!!.createDroidPlayableBeatmap()
    }

    // Two circles one after the other, far enough apart that a press on one isn't on the other.
    private fun consecutiveCircles(): Pair<Int, Int> {
        val objects = denseBeatmap.hitObjects.objects
        for (i in 0 until objects.size - 1) {
            val a = objects[i]
            val b = objects[i + 1]
            if (a is Slider || a is Spinner || b is Slider || b is Spinner) continue

            val dx = a.gameplayStackedPosition.x - b.gameplayStackedPosition.x
            val dy = a.gameplayStackedPosition.y - b.gameplayStackedPosition.y
            if (dx * dx + dy * dy > 4 * a.gameplayRadius * a.gameplayRadius && b.startTime - a.startTime < 400) {
                return i to i + 1
            }
        }
        throw AssertionError("No two consecutive circles in the beatmap")
    }

    // A replay of a press on each object, at the time given.
    private fun presses(vararg presses: Pair<Int, Double>): Replay {
        val objects = denseBeatmap.hitObjects.objects
        val moves = Replay.MoveArray(presses.size * 2)
        for ((id, time) in presses.sortedBy { it.second }) {
            val position = objects[id].gameplayStackedPosition
            moves.add(time.toInt(), position.x, position.y, TouchType.DOWN)
            moves.add(time.toInt() + 1, position.x, position.y, TouchType.UP)
        }
        return Replay(false).apply { cursorMoves.add(moves) }
    }

    private fun simulate(replay: Replay) = ReplaySimulator(denseBeatmap, reflectsInput = false).simulate(replay)

    @Test
    fun `A circle is locked before the one before it starts`() {
        val (first, second) = consecutiveCircles()
        val objects = denseBeatmap.hitObjects.objects

        val results = simulate(presses(second to objects[first].startTime - 20))

        assertEquals(JudgementResult.Miss, results[first].result)
        assertEquals(JudgementResult.Miss, results[second].result)
    }

    @Test
    fun `Hitting a circle once the one before it started misses that one`() {
        val (first, second) = consecutiveCircles()
        val objects = denseBeatmap.hitObjects.objects
        val time = objects[first].startTime

        val results = simulate(presses(second to time))

        assertEquals(JudgementResult.Miss, results[first].result)
        assertEquals((time - objects[second].startTime).toInt(), results[second].accuracy.toInt())
    }

    @Test
    fun `Circles hit in order are both hit`() {
        val (first, second) = consecutiveCircles()
        val objects = denseBeatmap.hitObjects.objects

        val results = simulate(presses(first to objects[first].startTime, second to objects[second].startTime))

        assertEquals(JudgementResult.Great, results[first].result)
        assertEquals(JudgementResult.Great, results[second].result)
    }

    @Test
    fun `No frames miss every object`() {
        val results = ReplaySimulator(beatmap, reflectsInput = false).simulate(com.osudroid.replay.Replay())
        assertTrue(results.all { it.result == JudgementResult.Miss || it.result == null })
    }
}
