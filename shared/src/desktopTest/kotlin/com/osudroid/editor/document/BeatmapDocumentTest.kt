package com.osudroid.editor.document

import TestResourceManager
import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.hitobjects.BankHitSampleInfo
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.HitSampleInfo
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.beatmaps.parser.BeatmapParser
import com.reco1l.verktex.data.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatmapDocumentTest {

    private val beatmaps = listOf(
        "Kenji Ninuma - DISCOPRINCE (peppy) [Normal]",
        "YOASOBI - Love Letter (ohm002) [Please accept my overflowing emotions.]",
        "stacking-edge-case-one",
        "stacking-edge-case-two",
        "nan-control-points",
        "out-of-range-difficulty"
    )

    private fun file(name: String) = TestResourceManager.getBeatmapFile(name)!!

    private fun document(name: String) = BeatmapDocument.decode(file(name).readText())

    @Test
    fun `A beatmap written back plays the same`() {
        for (name in beatmaps) {
            val file = file(name)
            assertSameBeatmap(name, BeatmapParser(file.path).parse(true), document(name).toBeatmap(file.path))
        }
    }

    @Test
    fun `What the editor doesn't know is kept`() {
        for (name in beatmaps) {
            val original = file(name).readText().lines().map { it.trimEnd() }
            val written = document(name).encode().lines().map { it.trimEnd() }

            // All the lines but those of the objects and the timing points, which are written as osu! does now.
            fun List<String>.others(): List<String> {
                var section = ""
                return filter {
                    if (it.startsWith("[")) section = it
                    section != "[HitObjects]" && section != "[TimingPoints]"
                }
            }

            assertEquals(name, original.others(), written.others())
        }
    }

    @Test
    fun `Writing is stable`() {
        for (name in beatmaps) {
            val written = document(name).encode()
            assertEquals(name, written, BeatmapDocument.decode(written).encode())
        }
    }

    @Test
    fun `The document and the beatmap agree on when objects end`() {
        for (name in beatmaps) {
            val document = document(name)
            val objects = document.toBeatmap(file(name).path).hitObjects.objects

            assertEquals(name, document.hitObjects.size, objects.size)
            document.hitObjects.forEachIndexed { i, hitObject ->
                assertEquals("$name: $i", objects[i].startTime, hitObject.time, 0.0)
                assertEquals("$name: $i", objects[i].endTime, document.endTimeOf(hitObject), 0.01)
            }
        }
    }

    @Test
    fun `Properties are replaced where they are`() {
        val document = BeatmapDocument.decode(
            """
            osu file format v14

            [General]
            AudioFilename: song.mp3

            [Metadata]
            Title:Song: the title
            TitleUnicode:Other

            [HitObjects]
            """.trimIndent()
        )

        assertEquals("Song: the title", document["Metadata", "Title"])
        assertNull(document["Metadata", "Artist"])

        val lines = document
            .with("General", "AudioFilename", "other.mp3")
            .with("Metadata", "Title", "A\nB")
            .with("Metadata", "Artist", "Someone")
            .with("Editor", "GridSize", "4")
            .encode().lines()

        assertTrue("AudioFilename: other.mp3" in lines)
        assertEquals(lines.indexOf("Title:A B") + 1, lines.indexOf("TitleUnicode:Other"))
        assertEquals(lines.indexOf("TitleUnicode:Other") + 1, lines.indexOf("Artist:Someone"))
        assertTrue(lines.indexOf("GridSize: 4") < lines.indexOf("[HitObjects]"))
    }

    @Test
    fun `Lines the game can't read are kept`() {
        val document = BeatmapDocument.decode(
            "osu file format v14\n\n[TimingPoints]\n//comment\n0,500,4,2,0,50,1,0\nbroken\n\n[HitObjects]\n1,2\n256,192,1000,1,0,0:0:0:0:\n"
        )

        assertEquals(1, document.timingPoints.size)
        assertEquals(1, document.hitObjects.size)

        val lines = document.encode().lines()
        assertTrue(listOf("//comment", "broken", "1,2").all { it in lines })
    }

    @Test
    fun `Objects are written as osu! does`() {
        val lines = listOf(
            "256,192,1000,5,0,0:0:0:0:",
            "100,100,2000,38,2,P|150:150|200:100,2,140.5,2|0|8,1:2|0:0|3:0,0:0:0:0:",
            "256,192,3000,12,4,5000,2:3:1:70:hit.wav"
        )
        val document = BeatmapDocument.decode("osu file format v14\n\n[HitObjects]\n" + lines.joinToString("\n"))

        assertEquals(lines, document.encode().lines().takeLast(3))

        val slider = document.hitObjects[1]
        assertEquals(2, slider.comboOffset)
        assertEquals(listOf(Vec2(50f, 50f), Vec2(100f, 0f)), (slider.shape as EditorHitObject.Slider).anchors)
        assertEquals(SliderPathType.PerfectCurve, slider.shape.pathType)
    }

    @Test
    fun `Repeats keep the hit sounds of the head and the tail`() {
        val slider = EditorHitObject.Slider(SliderPathType.Linear, listOf(Vec2(100f, 0f)), 1, 100.0, listOf(2, 8), listOf("1:0", "2:0"))

        val repeated = slider.withSlides(3, 4, HitSample())
        assertEquals(listOf(2, 4, 4, 8), repeated.nodeSounds)
        assertEquals(listOf("1:0", "0:0", "0:0", "2:0"), repeated.nodeBanks)
        assertEquals(slider, repeated.withSlides(1, 4, HitSample()))
    }

    @Test
    fun `Objects and timing points stay sorted`() {
        val document = BeatmapDocument.decode("osu file format v14\n\n[TimingPoints]\n0,500\n1000,-50,4,1,0,50,0,0\n\n[HitObjects]\n0,0,500,1,0\n0,0,1500,1,0")

        val changed = document.withHitObjects(
            listOf(document.hitObjects[0].movedInTime(2000.0), EditorHitObject(document.nextId, 1000.0, Vec2.Zero))
        )
        assertEquals(listOf(1000.0, 1500.0, 2500.0), changed.hitObjects.map { it.time })
        assertNotNull(changed.hitObject(document.nextId))
        assertEquals(document.nextId + 1, changed.nextId)

        // The slider velocity set at the time of a timing change counts over it.
        val timed = document.withTimingPoint(EditorTimingPoint(document.nextId, 1000.0, 400.0, isTimingChange = true))
        assertEquals(listOf(500.0, 400.0, -50.0), timed.timingPoints.map { it.beatLength })
        assertEquals(400.0, timed.beatLengthAt(1000.0), 0.0)
        assertEquals(2.0, timed.timingPointAt(1000.0)!!.sliderVelocity, 0.0)
        assertEquals(500.0, timed.beatLengthAt(-100.0), 0.0)
    }


    private fun assertSameBeatmap(name: String, expected: Beatmap, actual: Beatmap) {
        assertEquals(name, expected.hitObjects.objects.size, actual.hitObjects.objects.size)

        for (i in expected.hitObjects.objects.indices) {
            assertEquals("$name: object $i", describe(expected.hitObjects.objects[i]), describe(actual.hitObjects.objects[i]))
        }

        assertEquals(name, expected.controlPoints.timing.controlPoints.map { it.time to it.msPerBeat }, actual.controlPoints.timing.controlPoints.map { it.time to it.msPerBeat })
        assertEquals(name, expected.controlPoints.difficulty.controlPoints.map { it.time to it.speedMultiplier }, actual.controlPoints.difficulty.controlPoints.map { it.time to it.speedMultiplier })
        assertEquals(name, expected.controlPoints.effect.controlPoints.map { it.time to it.isKiai }, actual.controlPoints.effect.controlPoints.map { it.time to it.isKiai })
        assertEquals(name, expected.controlPoints.sample.controlPoints.map { listOf(it.time, it.sampleBank, it.sampleVolume, it.customSampleBank) }, actual.controlPoints.sample.controlPoints.map { listOf(it.time, it.sampleBank, it.sampleVolume, it.customSampleBank) })
        assertEquals(name, expected.metadata.title, actual.metadata.title)
        assertEquals(name, expected.events.breaks.size, actual.events.breaks.size)
    }

    private fun describe(sample: HitSampleInfo) =
        listOf(sample::class, sample.lookupNames, sample.volume, sample.useBeatmapSample, (sample as? BankHitSampleInfo)?.isLayered)

    private fun describe(hitObject: HitObject) = listOf(
        hitObject::class, hitObject.startTime, hitObject.endTime, hitObject.position, hitObject.isNewCombo, hitObject.comboOffset,
        hitObject.samples.map(::describe),
        (hitObject as? Slider)?.let { slider ->
            listOf(slider.path.pathType, slider.path.controlPoints, slider.path.expectedDistance, slider.nodeSamples.map { node -> node.map(::describe) })
        }
    )

    @Test
    fun `The background is replaced in place, or added`() {
        val events = "osu file format v14\n\n[Events]\n//Background and Video events\n0,0,\"a.jpg\",5,6\nVideo,0,\"v.mp4\"\n\n[HitObjects]\n"
        val document = BeatmapDocument.decode(events)
        assertEquals("a.jpg", document.backgroundFilename)
        assertEquals(events.replace("a.jpg", "b.png").replace("\n", "\r\n").substringBefore("[HitObjects]"),
            document.withBackground("b.png").encode().substringBefore("[TimingPoints]"))

        val without = BeatmapDocument.decode("osu file format v14\n\n[General]\nMode: 0\n\n[HitObjects]\n")
        assertEquals(null, without.backgroundFilename)
        assertEquals("c.png", without.withBackground("c.png").backgroundFilename)
        assertEquals("c.png", without.withBackground("c.png").toBeatmap("a.osu").events.backgroundFilename)

        val created = BeatmapDocument.create("T", "A", "C", "V", "s.mp3").withBackground("d.png")
        assertEquals("d.png", created.toBeatmap("a.osu").events.backgroundFilename)
        assertEquals("s.mp3", created.toBeatmap("a.osu").general.audioFilename)
    }
}
