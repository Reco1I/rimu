package com.osudroid.editor

import TestResourceManager
import com.osudroid.beatmaps.parser.BeatmapParser
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.DatabaseManager
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.library.LibraryManager
import com.osudroid.library.store.FileStore
import com.osudroid.library.store.ImportSource
import com.osudroid.library.store.LibraryFiles
import com.osudroid.library.store.StoreImporter
import com.reco1l.verktex.data.Vec2
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BeatmapFilesTest {

    private lateinit var folder: File

    private val osu = TestResourceManager.getBeatmapFile("Kenji Ninuma - DISCOPRINCE (peppy) [Normal]")!!.readText()

    @Before
    fun setUp() {
        folder = Files.createTempDirectory("beatmap-files").toFile()
        DatabaseManager.openInMemory()
        LibraryFiles.store = FileStore(File(folder, "files").toOkioPath())
        runBlocking { LibraryManager.loadFromDatabase() }
    }

    @After
    fun tearDown() {
        DatabaseManager.database.close()
        folder.deleteRecursively()
    }

    // Imports the set, as its archive would be, with a background of the given contents.
    private fun import(background: String = "background"): BeatmapInfo = runBlocking {
        val set = File(folder, "set").apply { deleteRecursively(); mkdirs() }
        File(set, "normal.osu").writeText(osu)
        File(set, "20.mp3").writeText("audio")
        File(set, "katamari2.jpg").writeText(background)

        StoreImporter.importBeatmapSet(ImportSource.folder(set.toOkioPath()), "set")
        LibraryManager.findBeatmap("set", "normal.osu")!!
    }

    private fun beatmaps() = LibraryManager.getLibrary().single().beatmaps

    @Test
    fun `A copy is another difficulty of the set, which later saves overwrite`() = runBlocking {
        val original = import()
        val document = BeatmapFiles.load(original)
        assertFalse(document.isMadeByEditor)

        assertTrue(BeatmapFiles.hasDifficulty(original, "normal"))
        val name = BeatmapFiles.suggestedName(original, "Normal")
        assertEquals("Normal (edit)", name)

        val copyDocument = document.asCopy(name)
        val copy = BeatmapFiles.saveCopy(copyDocument, original)

        assertEquals("Kenji Ninuma - DISCO★PRINCE (peppy) [Normal (edit)].osu", copy.filename)
        assertEquals(setOf(original, copy), beatmaps().toSet())
        assertEquals("audio", File(copy.audioPath).readText())
        assertTrue(BeatmapFiles.load(copy).isMadeByEditor)
        assertEquals("Normal (edit 2)", BeatmapFiles.suggestedName(original, "Normal"))

        val saved = BeatmapFiles.save(copyDocument.addHitObject(100_000.0, Vec2.Zero, EditorHitObject.Circle), copy)

        assertNotEquals(copy.md5, saved.md5)
        assertEquals(copy.totalHitObjectCount + 1, saved.totalHitObjectCount)
        assertEquals(setOf(original, saved), beatmaps().toSet())
        assertEquals(osu, File(original.path).readText())

        // The database has it too, and its files.
        LibraryManager.loadFromDatabase()
        LibraryFiles.load()
        assertEquals(setOf(original, saved), beatmaps().toSet())
        assertEquals(saved.md5, BeatmapParser(saved.path).parse(false).md5)
    }

    @Test
    fun `Copies outlive an update of their set`() = runBlocking {
        val original = import()
        val copy = BeatmapFiles.saveCopy(BeatmapFiles.load(original).asCopy("Mine"), original)

        import(background = "another background")

        assertEquals(setOf("normal.osu", copy.filename), beatmaps().map { it.filename }.toSet())
        assertEquals("another background", File(original.backgroundPath!!).readText())
        assertTrue(BeatmapFiles.load(copy).isMadeByEditor)

        // The library's file, saved over, is what the set has.
        BeatmapFiles.save(BeatmapFiles.load(original).moveInTime(setOf(1), 0.0), original)
        assertEquals(2, beatmaps().size)
    }

    @Test
    fun `Deleting a difficulty leaves the rest of its set, and deleting the last one deletes the set`() = runBlocking {
        val original = import()
        val copy = BeatmapFiles.saveCopy(BeatmapFiles.load(original).asCopy("Mine"), original)
        val originalFile = File(original.path)

        LibraryManager.deleteBeatmap(original)

        assertEquals(listOf(copy), beatmaps())
        assertEquals("", original.path)
        assertFalse(originalFile.exists())
        assertEquals("audio", File(copy.audioPath).readText())
        assertTrue(BeatmapFiles.load(copy).isMadeByEditor)

        // The database and its files too.
        LibraryManager.loadFromDatabase()
        LibraryFiles.load()
        assertEquals(listOf(copy), beatmaps())
        assertEquals("", original.path)

        // Importing the set again brings it back.
        import()
        assertEquals(setOf("normal.osu", copy.filename), beatmaps().map { it.filename }.toSet())

        val audio = File(copy.audioPath)
        beatmaps().toList().forEach { LibraryManager.deleteBeatmap(it) }
        assertTrue(LibraryManager.getLibrary().isEmpty())
        assertFalse(audio.exists())
    }

    @Test
    fun `Breaks are cut around the objects placed in them`() {
        fun breaks(vararg times: Double): List<String> {
            var document = BeatmapDocument.decode("osu file format v14\n\n[Events]\n0,0,\"bg.jpg\"\n2,1000,5000\n\n[TimingPoints]\n0,500\n\n[HitObjects]\n0,0,500,1,0\n")
            for (time in times) {
                document = document.addHitObject(time, Vec2.Zero, EditorHitObject.Circle)
            }
            return document.withBreaksBetweenObjects().sections.first { it.name == "Events" }.lines.filter { it.isNotBlank() }.drop(1)
        }

        assertEquals(listOf("2,1000,5000"), breaks())
        assertEquals(listOf("2,1000,4000"), breaks(4000.0))
        assertEquals(listOf("2,2000,5000"), breaks(1500.0, 2000.0))
        assertEquals(emptyList<String>(), breaks(1500.0, 2000.0, 2500.0, 3000.0, 3500.0, 4000.0, 4500.0))
    }

    @Test
    fun `A test starts from the time given`() {
        val document = BeatmapDocument.decode(osu)
        val time = document.hitObjects[10].time

        assertEquals(document.hitObjects.size - 10, document.toTestBeatmap("a.osu", time)!!.hitObjects.objects.size)
        assertEquals(document.hitObjects.size, document.toTestBeatmap("a.osu", 1e9)!!.hitObjects.objects.size)
        assertEquals(null, document.copy(hitObjects = emptyList()).toTestBeatmap("a.osu", 0.0))
    }
}
