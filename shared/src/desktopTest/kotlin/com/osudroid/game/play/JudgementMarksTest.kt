package com.osudroid.game.play

import TestResourceManager
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.beatmaps.parser.BeatmapParser
import com.osudroid.game.replay.HitObjectResult
import com.osudroid.game.rules.HitEvent
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.osudroid.scoring.ResultType
import com.osudroid.utils.BitSet
import com.reco1l.verktex.data.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JudgementMarksTest {

    private val objects: List<HitObject> by lazy {
        val file = TestResourceManager.getBeatmapFile("Kenji Ninuma - DISCOPRINCE (peppy) [Normal]")!!
        BeatmapParser(file.path).parse(true)!!.createDroidPlayableBeatmap().hitObjects.objects
    }

    private val marks by lazy { JudgementMarks(objects) }

    private val circle by lazy { objects.indexOfFirst { it !is Slider && it !is Spinner } }
    private val slider by lazy { objects.indexOfFirst { it is Slider && it.nestedHitObjects.size > 3 } }

    // Every object hit perfectly.
    private fun perfect() = Array(objects.size) { id ->
        HitObjectResult().apply {
            result = ResultType.HIT300.id
            val obj = objects[id]
            accuracy = if (obj is Spinner) 3 else 0
            if (obj is Slider) {
                tickSet = BitSet().apply { for (j in 0 until obj.nestedHitObjects.size - 1) set(j, true) }
            }
        }
    }

    private fun read(): Map<Float, JudgementMarks.Kind> {
        val read = LinkedHashMap<Float, JudgementMarks.Kind>()
        marks.read { time, kind -> read[time] = kind }
        return read
    }

    private fun time(id: Int) = objects[id].startTime.toFloat() / 1000

    private fun event(id: Int, result: JudgementResult, part: SliderPart? = null) =
        HitEvent(id, HitObjectType.Normal, result, part, 0f, Vec2.Zero, null, 1f)

    @Test
    fun `The replay judged without playing it marks its misses and its sliders whose parts were missed`() {
        val results = perfect()
        results[circle].result = ResultType.MISS.id
        // A tick missed: the combo broke.
        results[slider].tickSet!!.set(0, false)

        marks.setSimulated(results)

        assertTrue(marks.hasChanged)
        assertEquals(mapOf(time(circle) to JudgementMarks.Kind.Miss, time(slider) to JudgementMarks.Kind.ComboBreak), read())
        assertFalse(marks.hasChanged)
    }

    @Test
    fun `A slider whose tail alone was missed doesn't break the combo`() {
        val results = perfect()
        val ticks = results[slider].tickSet!!
        ticks.set((objects[slider] as Slider).nestedHitObjects.size - 2, false)

        marks.setSimulated(results)
        assertEquals(emptyMap<Float, JudgementMarks.Kind>(), read())
    }

    @Test
    fun `An object judged as it's played replaces what the simulation gave, the same when judged again`() {
        val results = perfect()
        results[circle].result = ResultType.MISS.id
        marks.setSimulated(results)

        // Played, the circle was hit, and the slider's head was missed.
        marks.onJudgement(event(circle, JudgementResult.Great))
        marks.onJudgement(event(slider, JudgementResult.Miss, SliderPart.Head))
        marks.onJudgement(event(slider, JudgementResult.Ok))
        assertEquals(mapOf(time(slider) to JudgementMarks.Kind.ComboBreak), read())

        // Judged again after a rewind, then missed entirely.
        marks.onJudgement(event(slider, JudgementResult.Miss, SliderPart.Head))
        marks.onJudgement(event(slider, JudgementResult.Miss))
        assertEquals(mapOf(time(slider) to JudgementMarks.Kind.Miss), read())

        // A later simulation doesn't change what was played.
        marks.setSimulated(results)
        assertEquals(mapOf(time(slider) to JudgementMarks.Kind.Miss), read())
    }
}
