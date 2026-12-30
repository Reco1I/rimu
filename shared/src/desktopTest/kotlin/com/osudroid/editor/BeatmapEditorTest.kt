package com.osudroid.editor

import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.reco1l.verktex.data.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatmapEditorTest {

    // 120 BPM from 100 ms, then 150 BPM from 2350 ms, half a beat after the last one before it.
    private val document = BeatmapDocument.decode(
        """
        osu file format v14

        [Difficulty]
        SliderMultiplier:1

        [TimingPoints]
        100,500,4,1,0,100,1,0
        2350,400,3,1,0,100,1,0

        [HitObjects]
        100,100,600,1,0,0:0:0:0:
        200,300,1100,1,0,0:0:0:0:
        256,192,1600,12,0,2100,0:0:0:0:
        """.trimIndent()
    )

    private val ids = document.hitObjects.map { it.id }

    @Test
    fun `Times snap to the beats of their timing change`() {
        assertEquals(600.0, document.snapTime(640.0, 1), 0.0)
        assertEquals(725.0, document.snapTime(700.0, 4), 0.0)
        assertEquals(-400.0, document.snapTime(-390.0, 1), 0.0)
        assertEquals(2350.0, document.snapTime(2320.0, 1), 0.0)
        assertEquals(2750.0, document.snapTime(2700.0, 1), 0.0)
    }

    @Test
    fun `Stepping goes through every snap both ways`() {
        for (divisor in BEAT_DIVISORS) {
            val times = generateSequence(100.0) { document.stepTime(it, divisor, forward = true) }.takeWhile { it <= 3550 }.toList()
            val back = generateSequence(times.last()) { document.stepTime(it, divisor, forward = false) }.take(times.size).toList()

            assertEquals("1/$divisor", times, back.reversed())
            assertTrue("1/$divisor", 2350.0 in times)
            assertEquals("1/$divisor", times.toSet().size, times.size)
        }
    }

    @Test
    fun `Snaps are given once, counted from their timing change`() {
        val snaps = ArrayList<Pair<Double, Int>>()
        document.forEachSnap(1000.0, 2800.0, 1) { time, index, _ -> snaps += time to index }

        assertEquals(listOf(1100.0 to 2, 1600.0 to 3, 2100.0 to 4, 2350.0 to 0, 2750.0 to 1), snaps)
    }

    @Test
    fun `The grid keeps objects in the playfield`() {
        val grid = PlacementGrid(16)
        assertEquals(Vec2(112f, 96f), grid.snap(Vec2(109f, 100f)))
        assertEquals(Vec2(512f, 384f), grid.snap(Vec2(900f, 900f)))
        assertEquals(Vec2(0f, 0f), grid.snap(Vec2(-20f, 3f)))
    }

    @Test
    fun `Objects move together within the playfield`() {
        val moved = document.moveInPlayfield(ids.toSet(), Vec2(-150f, 200f))

        // As far as the leftmost and the lowest go, the spinner staying.
        assertEquals(listOf(Vec2(0f, 184f), Vec2(100f, 384f), Vec2(256f, 192f)), moved.hitObjects.map { it.position })
    }

    @Test
    fun `Objects move in time with their ends`() {
        val moved = document.moveInTime(setOf(ids[0], ids[2]), -1000.0)

        assertEquals(listOf(0.0, 1000.0, 1100.0), moved.hitObjects.map { it.time })
        assertEquals(1500.0, moved.endTimeOf(moved.hitObject(ids[2])!!), 0.0)
    }

    @Test
    fun `A slider lasts whole snaps of its curve`() {
        // 100 osu!pixels a beat: 230 are two beats and a quarter.
        val changed = document.addSlider(3150.0, Vec2(100f, 100f), listOf(Vec2(200f, 100f), Vec2(200f, 230f)), 4, SliderPathType.Linear)
        val hitObject = changed.hitObjects.last()
        val slider = hitObject.shape as EditorHitObject.Slider

        assertEquals(230.0, slider.curveLength(), 0.01)
        assertEquals(225.0, slider.length, 0.01)
        assertEquals(3150 + 900.0, changed.endTimeOf(hitObject), 0.01)

        // The game agrees.
        val played = changed.toBeatmap("test.osu").hitObjects.objects.last()
        assertEquals(changed.endTimeOf(hitObject), played.endTime, 0.01)
    }

    @Test
    fun `The length of a curve is that up to its last anchor`() {
        fun length(type: SliderPathType, vararg anchors: Vec2) = EditorHitObject.Slider(type, anchors.toList(), 1, 0.0).curveLength()

        assertEquals(100.0, length(SliderPathType.Linear, Vec2(100f, 0f)), 0.01)
        // Half a circle of radius 50.
        assertEquals(Math.PI * 50, length(SliderPathType.PerfectCurve, Vec2(50f, 50f), Vec2(100f, 0f)), 0.5)
        // In a line, a perfect curve is one.
        assertEquals(100.0, length(SliderPathType.PerfectCurve, Vec2(50f, 0f), Vec2(100f, 0f)), 0.01)
        assertEquals(100.0, length(SliderPathType.Bezier, Vec2(50f, 0f), Vec2(100f, 0f)), 0.01)
        assertEquals(100.0, length(SliderPathType.Linear, Vec2(100f, 0f), Vec2(100f, 0f)), 0.01)
        assertEquals(0.0, length(SliderPathType.Linear), 0.0)
    }

    @Test
    fun `A perfect curve that loses its three points is a bezier one`() {
        val slider = EditorHitObject.Slider(SliderPathType.PerfectCurve, listOf(Vec2(50f, 50f), Vec2(100f, 0f)), 1, 100.0)

        assertEquals(SliderPathType.PerfectCurve, slider.withAnchors(listOf(Vec2(50f, 20f), Vec2(100f, 0f)), document, 100.0, 4).pathType)
        assertEquals(SliderPathType.Bezier, slider.withAnchors(slider.anchors + Vec2(150f, 0f), document, 100.0, 4).pathType)
    }

    @Test
    fun `Changes are undone and redone with their selection`() {
        val editor = BeatmapEditor(document)
        assertFalse(editor.canUndo || editor.hasChanges)

        editor.select(setOf(ids[0], ids[1], 999))
        assertEquals(setOf(ids[0], ids[1]), editor.selection)

        editor.deleteSelected()
        assertEquals(1, editor.document.hitObjects.size)
        assertTrue(editor.selection.isEmpty() && editor.hasChanges)

        editor.undo()
        assertEquals(document, editor.document)
        assertEquals(setOf(ids[0], ids[1]), editor.selection)
        assertFalse(editor.hasChanges)

        editor.redo()
        assertEquals(1, editor.document.hitObjects.size)

        editor.undo()
        editor.edit { addHitObject(3000.0, Vec2.Zero, EditorHitObject.Circle) }
        assertFalse(editor.canRedo)
    }

    @Test
    fun `A gesture is undone as a whole`() {
        val editor = BeatmapEditor(document)

        editor.beginGesture()
        for (x in 1..10) {
            editor.edit { editor.gestureDocument.moveInPlayfield(setOf(ids[0]), Vec2(x.toFloat(), 0f)) }
        }
        editor.endGesture()

        assertEquals(110f, editor.document.hitObject(ids[0])!!.position.x, 0f)
        editor.undo()
        assertEquals(document, editor.document)
        assertFalse(editor.canUndo)

        // One that changes nothing, or that's cancelled, isn't in the history.
        editor.beginGesture()
        editor.endGesture()
        editor.beginGesture()
        editor.edit { moveInTime(setOf(ids[0]), 100.0) }
        editor.cancelGesture()

        assertSame(document, editor.document)
        assertFalse(editor.canUndo)
    }

    @Test
    fun `Pasting keeps the time between objects`() {
        val editor = BeatmapEditor(document)
        editor.paste(3000.0)
        assertSame(document, editor.document)

        editor.select(ids.drop(1).toSet())
        editor.copySelected()
        editor.paste(3000.0)

        assertEquals(listOf(3000.0, 3500.0), editor.document.hitObjects.takeLast(2).map { it.time })
        assertEquals(4000.0, editor.document.endTimeOf(editor.document.hitObjects.last()), 0.0)
        assertEquals(editor.document.hitObjects.takeLast(2).map { it.id }.toSet(), editor.selection)
        assertTrue(editor.selection.none { it in ids })
    }

    @Test
    fun `A timing point deleted isn't selected`() {
        val editor = BeatmapEditor(document)
        val id = document.timingPoints[1].id

        editor.timingPoint.value = id
        editor.edit { withoutTimingPoints(setOf(id)) }
        assertNull(editor.timingPoint.value)

        editor.undo()
        assertEquals(id, editor.timingPoint.value)
    }
}
