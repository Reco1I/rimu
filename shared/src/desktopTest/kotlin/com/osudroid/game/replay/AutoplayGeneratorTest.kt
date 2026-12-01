package com.osudroid.game.replay

import TestResourceManager
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.beatmaps.parser.BeatmapParser
import com.osudroid.game.Playfield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.nsu.ccfit.zuev.osu.scoring.ResultType
import ru.nsu.ccfit.zuev.osu.scoring.TouchType

class AutoplayGeneratorTest {

    private val objects: List<HitObject> by lazy {
        val file = TestResourceManager.getBeatmapFile("Kenji Ninuma - DISCOPRINCE (peppy) [Normal]")!!
        BeatmapParser(file.path).parse(true)!!.createDroidPlayableBeatmap().hitObjects.objects
    }

    @Test
    fun `Every object is a perfect hit`() {
        val objectData = AutoplayGenerator(objects, reflectsInput = false).generate().objectData!!

        assertEquals(objects.size, objectData.size)

        for (i in objects.indices) {
            val obj = objects[i]
            val data = objectData[i]!!

            assertEquals(ResultType.HIT300.id, data.result)

            when (obj) {
                // The spins of five a second, and the result of a 300 in the last two bits.
                is Spinner -> {
                    assertEquals(3, data.accuracy % 4)
                    assertEquals((5 * obj.duration / 1000).toInt(), data.accuracy / 4)
                }

                is Slider -> {
                    assertEquals(0, data.accuracy.toInt())
                    for (j in 0 until obj.nestedHitObjects.size - 1) {
                        assertTrue(data.tickSet!![j])
                    }
                }

                else -> assertEquals(0, data.accuracy.toInt())
            }
        }
    }

    @Test
    fun `The cursor presses each object at its start, where it is`() {
        val moves = AutoplayGenerator(objects, reflectsInput = false).generate().cursorMoves.single()
        val presses = (0 until moves.size).map { moves.movements[it] }.filter { it.touchType == TouchType.DOWN }

        assertEquals(objects.size, presses.size)

        for (i in objects.indices) {
            val obj = objects[i]
            val press = presses[i]

            assertEquals(obj.startTime.toInt(), press.time)

            if (obj !is Spinner) {
                assertEquals(obj.gameplayStackedPosition.x, press.x, 0.001f)
                assertEquals(obj.gameplayStackedPosition.y, press.y, 0.001f)
            }
        }
    }

    @Test
    fun `The movements are in order, and released after each press`() {
        val moves = AutoplayGenerator(objects, reflectsInput = false).generate().cursorMoves.single()
        var isPressed = false

        for (i in 0 until moves.size) {
            val movement = moves.movements[i]

            if (i > 0) {
                assertTrue(movement.time >= moves.movements[i - 1].time)
            }

            when (movement.touchType) {
                TouchType.DOWN -> {
                    assertTrue("Pressed twice at ${movement.time}", !isPressed)
                    isPressed = true
                }

                TouchType.UP -> isPressed = false
                else -> Unit
            }
        }

        assertTrue(!isPressed)
    }

    @Test
    fun `Positions are recorded unflipped when the input is flipped`() {
        val moves = AutoplayGenerator(objects, reflectsInput = true).generate().cursorMoves.single()
        val firstPress = (0 until moves.size).map { moves.movements[it] }.first { it.touchType == TouchType.DOWN }

        assertEquals(Playfield.HEIGHT - objects.first().gameplayStackedPosition.y, firstPress.y, 0.001f)
    }

    @Test
    fun `The aim path alone has no results`() {
        val replay = AutoplayGenerator(objects, reflectsInput = false).generateMovements()

        assertNull(replay.objectData)
        assertNotNull(replay.cursorMoves.singleOrNull())
        assertTrue(replay.isGenerated)
    }
}
