package com.osudroid.editor

import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.document.HitSounds
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MappingToolsTest {

    // 120 BPM from 100 ms, then 150 BPM from 10100 ms. A slider goes 100 osu!pixels a beat.
    private val document = BeatmapDocument.decode(
        """
        osu file format v14

        [General]
        AudioFilename: audio.mp3
        PreviewTime: 100

        [Metadata]
        Title:Title
        Artist:Artist
        Creator:Creator
        Version:Normal

        [Difficulty]
        CircleSize:4
        ApproachRate:5
        SliderMultiplier:1

        [Events]
        0,0,"bg.jpg",0,0
        //Break Periods
        2,5300,7800

        [TimingPoints]
        100,500,4,1,0,100,1,0
        1100,-50,4,1,0,100,0,0
        10100,400,4,1,0,100,1,0

        [HitObjects]
        100,100,600,5,0,0:0:0:0:
        200,100,1100,2,2,L|300:100,2,100,2|0|8,0:0|0:0|0:0,0:0:0:0:
        256,192,2100,12,0,4100,0:0:0:0:
        300,300,10100,5,0,0:0:0:0:
        """.trimIndent()
    )

    private val timing = document.timingPoints.first()
    private val ids = document.hitObjects.map { it.id }

    private fun BeatmapDocument.times() = hitObjects.map { it.time }


    @Test
    fun `Objects follow the timing they're on`() {
        val changed = document.withTiming(timing.copy(time = 110.0).withBpm(240.0), movesObjects = true)

        // The ones of the next timing change stay.
        assertEquals(listOf(360.0, 610.0, 1110.0, 10100.0), changed.times())
        assertEquals(EditorHitObject.Spinner(2110.0), changed.hitObjects[2].shape)
        assertEquals(listOf(110.0, 610.0, 10100.0), changed.timingPoints.map { it.time })
        assertEquals(listOf(EditorBreak(2710.0, 3960.0)), changed.breaks)

        assertEquals(document.times(), document.withTiming(timing.copy(time = 110.0), movesObjects = false).times())
    }

    @Test
    fun `Changing the tempo and back leaves everything where it was`() {
        // Sixteenths and triplets at a tempo whose beats aren't whole milliseconds.
        val base = document.withTimingPoint(timing.withBpm(173.0)).withoutHitObjects(ids.toSet())
        val beat = 60000 / 173.0
        val filled = (0..200).fold(base) { d, i ->
            d.addHitObject(100 + i * beat / (if (i % 2 == 0) 4 else 3), Vec2(1f, 1f), EditorHitObject.Circle)
        }

        var changed = filled
        for (bpm in (1731..1790) + (1789 downTo 1730)) {
            changed = changed.withTiming(changed.timingPoint(timing.id)!!.withBpm(bpm / 10.0), movesObjects = true)
        }
        assertEquals(filled.times(), changed.times())
    }

    @Test
    fun `Only what's off the beat is snapped again`() {
        val moved = document.withHitObjects(listOf(document.hitObjects[0].copy(time = 607.0), document.hitObjects[2].copy(time = 2267.0)))
        assertFalse(moved.isSnapped(607.0))
        // A third of a beat.
        assertTrue(moved.isSnapped(2267.0))

        assertEquals(listOf(600.0, 1100.0, 2267.0, 10100.0), moved.resnapped(4).times())
        assertEquals(document, document.resnapped(4))
    }

    @Test
    fun `The tempo is worked out from taps`() {
        val tempo = TapTempo()
        val errors = listOf(6, -9, 4, 11, -7, 0, -12, 8, 3, -5)
        errors.forEachIndexed { i, error ->
            if (i < TapTempo.MIN_TAPS - 1) assertNull(tempo.beatLength)
            // One of them is missed.
            if (i != 6) tempo.tap(5000.0 + i * 60000 / 174.0 + error)
        }
        assertEquals(60000 / 174.0, tempo.beatLength!!, 1e-9)

        val point = timing.withTempo(tempo)
        val beats = (5000 - point.time) / point.beatLength
        assertEquals(Math.round(beats).toDouble(), beats, 0.03)
        assertEquals(timing.time, point.time, point.beatLength / 2 + 1)

        tempo.tap(60_000.0)
        assertEquals(1, tempo.count)
        assertNull(tempo.beatLength)
    }

    @Test
    fun `Breaks fit between objects`() {
        assertEquals(listOf(EditorBreak(5300.0, 7800.0)), document.breaks)
        assertNull(document.availableBreakAt(6000.0))

        val without = document.withBreaks(emptyList())
        assertEquals(EditorBreak(4300.0, 8900.0), without.availableBreakAt(6000.0))
        assertNull(without.availableBreakAt(700.0))
        assertNull(without.availableBreakAt(0.0))
        assertNull(without.availableBreakAt(20_000.0))

        val added = without.withBreaks(listOfNotNull(without.availableBreakAt(6000.0)))
        assertEquals(listOf("0,0,\"bg.jpg\",0,0", "//Break Periods", "2,4300,8900"), added.sections.first { it.name == "Events" }.lines.filter { it.isNotBlank() })
        assertEquals(added.breaks, BeatmapDocument.decode(added.encode()).breaks)
    }

    @Test
    fun `Objects are as far as the time between them`() {
        // The slider ends where it starts, a beat after the first object, and goes 200 osu!pixels a beat.
        assertEquals(1.0, document.spacingOf(document.hitObjects[1])!!, 1e-6)
        val (center, radius) = document.distanceRing(1850.0, 1.5)!!
        assertEquals(Vec2(200f, 100f), center)
        assertEquals(1.5 * 200 * (1850 - 1600) / 500.0, radius.toDouble(), 1e-3)

        // After a spinner there's nothing to measure from.
        assertNull(document.distanceRing(4600.0, 1.0))

        assertEquals(Vec2(300f, 100f), snapToRing(Vec2(900f, 100f), Vec2(200f, 100f), 100f))
        val turned = snapToRing(Vec2(0f, -50f), Vec2(50f, 20f), 100f)!!
        assertTrue(turned.x >= 0 && turned.y >= 0)
        assertEquals(100f, turned.distance(Vec2(50f, 20f)), 1f)
        assertNull(snapToRing(Vec2(0f, 0f), Vec2(256f, 192f), 600f))
    }

    @Test
    fun `Patterns turn and flip back to what they were`() {
        val selected = setOf(ids[0], ids[1], ids[2])
        val turned = (1..4).fold(document) { d, _ -> d.rotate(selected, 90f) }
        assertEquals(document.hitObjects, turned.hitObjects)
        assertEquals(document.hitObjects, document.flip(selected, true).flip(selected, true).hitObjects)

        val quarter = document.rotate(selected, 90f)
        assertEquals(Vec2(200f, 0f), quarter.hitObjects[0].position)
        // The spinner stays.
        assertEquals(document.hitObjects[2], quarter.hitObjects[2])

        val larger = document.scale(selected, 1.5f, 4)
        val slider = larger.hitObjects[1].shape as EditorHitObject.Slider
        assertEquals(150.0, slider.length, 1e-6)
        assertEquals(150f, larger.hitObjects[0].position.distance(larger.hitObjects[1].position), 1f)
    }

    @Test
    fun `Objects are played backwards between the same times`() {
        val selected = setOf(ids[0], ids[1])
        val reversed = document.reverse(selected)
        val slider = reversed.hitObjects[0]

        assertEquals(ids[1], slider.id)
        assertEquals(listOf(600.0, 1600.0), reversed.hitObjects.take(2).map { it.time })
        assertTrue(slider.isNewCombo)
        assertFalse(reversed.hitObjects[1].isNewCombo)
        assertEquals(listOf(8, 0, 2), (slider.shape as EditorHitObject.Slider).nodeSounds)

        val once = document.updateHitObjects(setOf(ids[1])) { it.copy(shape = (it.shape as EditorHitObject.Slider).withSlides(1, 0, it.sample)) }
        val tail = once.reverse(setOf(ids[1])).hitObject(ids[1])!!
        assertEquals(Vec2(300f, 100f), tail.position)
        assertEquals(listOf(Vec2(-100f, 0f)), (tail.shape as EditorHitObject.Slider).anchors)
    }

    @Test
    fun `Polygons and streams are on the beat`() {
        val (withPolygon, polygon) = document.addPolygon(Vec2(0f, 192f), 4600.0, 4, 2, 1.0)
        val circles = polygon.map { withPolygon.hitObject(it)!! }
        assertEquals(listOf(4600.0, 4850.0, 5100.0, 5350.0), circles.map { it.time })
        assertEquals(100f, circles[0].position.distance(circles[1].position), 1.5f)
        // Put in the playfield, as its middle was at the edge.
        assertEquals(0f, circles.minOf { it.position.x }, 1f)

        val (withStream, stream) = document.toStream(ids[1], 4)!!
        val notes = stream.map { withStream.hitObject(it)!! }
        assertEquals(listOf(1100.0, 1225.0, 1350.0, 1475.0, 1600.0), notes.map { it.time })
        assertEquals(listOf(200f, 250f, 300f, 250f, 200f), notes.map { it.position.x })
        assertEquals(listOf(HitSounds.WHISTLE, 0, 0, 0, HitSounds.CLAP), notes.map { it.sounds })
        assertNull(withStream.hitObject(ids[1]))
        assertNull(document.toStream(ids[0], 4))
    }

    @Test
    fun `The edges of a slider have sounds of their own`() {
        val changed = document.hitObjects[1].withNodeSound(1, HitSounds.FINISH, true)
        assertEquals(listOf(2, 4, 8), (changed.shape as EditorHitObject.Slider).nodeSounds)
        assertEquals(2, changed.sounds)
    }

    @Test
    fun `A part of a slider can be an arc`() {
        val anchors = listOf(Vec2(100f, 0f), Vec2(150f, 50f), Vec2(200f, 0f))
        val split = anchors.withCorner(0, true)
        assertEquals(listOf(anchors[0]) + anchors, split)
        assertEquals(anchors, split.withCorner(1, false))
        assertEquals(anchors, anchors.withCorner(2, true))

        assertFalse(split.canBeArc(0))
        assertTrue(split.canBeArc(2))
        val arc = split.withArc(2)
        val path = EditorHitObject.Slider(SliderPathType.Bezier, arc, 1, 0.0).let { it.toPath(it.curveLength()) }

        // A line, then half a circle, which goes up from its centre.
        assertEquals(100 + Math.PI * 50, path.cumulativeLength.last(), 1.0)
        for (point in path.calculatedPath.filter { it.x > 101 }) {
            assertEquals(50f, point.distance(Vec2(150f, 0f)), 1f)
        }
    }

    @Test
    fun `Combo colors are written as osu! does`() {
        assertEquals(emptyList<Color4>(), document.comboColors)
        val colors = listOf(Color4(255, 192, 0), Color4(0, 202, 0))
        val changed = document.withComboColors(colors)

        assertTrue("Combo1 : 255,192,0" in changed.encode())
        assertEquals(colors, BeatmapDocument.decode(changed.encode()).comboColors)
        assertEquals(colors, changed.toBeatmap("").colors.comboColors.map { it.color })
        assertEquals(colors.take(1), changed.withComboColors(colors.take(1)).comboColors)
    }

    @Test
    fun `Mistakes are found`() {
        assertEquals(emptyList<BeatmapIssue>(), document.check())

        val wrong = document
            .with("Metadata", "Title", "題名")
            .with("Metadata", "Creator", "")
            .with("General", "PreviewTime", "-1")
            .withHitObjects(
                listOf(
                    document.hitObjects[0].copy(time = 607.0),
                    document.hitObjects[1].copy(position = Vec2(500f, 100f)),
                    document.hitObjects[2].copy(time = 1350.0)
                )
            )
        assertEquals(
            listOf(
                BeatmapIssue(BeatmapIssue.Kind.NoPreviewTime),
                BeatmapIssue(BeatmapIssue.Kind.MissingMetadata),
                BeatmapIssue(BeatmapIssue.Kind.NotRomanized),
                BeatmapIssue(BeatmapIssue.Kind.UnsnappedStart, 607.0, ids[0]),
                BeatmapIssue(BeatmapIssue.Kind.OffScreen, 1100.0, ids[1]),
                BeatmapIssue(BeatmapIssue.Kind.Overlapping, 1350.0, ids[2])
            ),
            wrong.check()
        )
        assertNotNull(wrong.resnapped(4))
    }

    @Test
    fun `Bookmarks are kept in the file, in order`() {
        val marked = document.toggleBookmark(3000.4).toggleBookmark(1000.0)
        assertEquals(listOf(1000.0, 3000.0), BeatmapDocument.decode(marked.encode()).bookmarks)
        assertEquals(3000.0, marked.nextBookmark(1000.0, forward = true))
        assertEquals(1000.0, marked.nextBookmark(3000.0, forward = false))
        assertNull(marked.nextBookmark(3000.0, forward = true))
        assertEquals(listOf(1000.0), marked.toggleBookmark(3000.4).bookmarks)
    }

    @Test
    fun `Timestamps lead back to the objects they were copied from`() {
        val first = document.hitObjects.take(2)
        val timestamp = document.timestampOf(first.mapTo(HashSet()) { it.id }, 0.0)
        assertEquals(first.map { it.id }, document.objectsOf(Timestamp.parse(timestamp)!!).toList())

        assertEquals("01:02:345 - ", document.timestampOf(emptySet(), 62_345.0))
        assertEquals(Timestamp(62_345.0, listOf(1, 2)), Timestamp.parse("see 01:02:345 (1,2) - this"))
        assertEquals(Timestamp(5000.0), Timestamp.parse(" 5000 "))
        assertNull(Timestamp.parse("nowhere"))
    }

    @Test
    fun `The circle size a beatmap is made for is kept in the file`() {
        assertNull(document.usesStandardCircleSize)
        for (isStandard in listOf(true, false)) {
            assertEquals(isStandard, BeatmapDocument.decode(document.withStandardCircleSize(isStandard).encode()).usesStandardCircleSize)
        }
    }
}
