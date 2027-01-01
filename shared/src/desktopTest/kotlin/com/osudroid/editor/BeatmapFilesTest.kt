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

    // A file as the picker gives it, in the cache.
    private fun picked(name: String, contents: String) =
        File(File(folder, "picked").apply { mkdirs() }, name).apply { writeText(contents) }.toOkioPath()

    private fun setFiles(directory: String) = LibraryFiles.beatmapSetFiles(directory).keys

    @Test
    fun `A new beatmap is stored with its set and its files as it's saved`() = runBlocking {
        val created = BeatmapDocument.create("Title?", "Artist", "Me", "Normal", "")
        val unsaved = BeatmapFiles.createBeatmap(created)
        val audio = picked("so,ng.mp3", "audio")
        val document = created
            .withAudio(BeatmapFiles.addDraft(unsaved.setDirectory, audio))
            .withBackground(BeatmapFiles.addDraft(unsaved.setDirectory, picked("bg.jpg", "background")))

        assertEquals("Artist - Title", unsaved.setDirectory)
        assertEquals("song.mp3", document.audioFilename)
        assertTrue(LibraryManager.getLibrary().isEmpty())
        // What's edited finds them before it's saved.
        assertEquals("audio", File(unsaved.copy(audioFilename = document.audioFilename).audioPath).readText())

        // Without any object yet.
        val saved = BeatmapFiles.saveNew(document, unsaved)
        BeatmapFiles.discardDrafts(unsaved.setDirectory)

        assertEquals("Artist - Title (Me) [Normal].osu", saved.filename)
        assertEquals(listOf(saved), beatmaps())
        assertEquals("audio", File(saved.audioPath).readText())
        assertEquals("background", File(saved.backgroundPath!!).readText())
        assertEquals(120f, saved.mostCommonBPM)
        assertFalse(audio.toFile().exists())
        assertTrue(BeatmapFiles.load(saved).isMadeByEditor)

        LibraryManager.loadFromDatabase()
        LibraryFiles.load()
        assertEquals(listOf(saved), beatmaps())

        // Another one of the same name is another set.
        assertEquals("Artist - Title 2", BeatmapFiles.createBeatmap(created).setDirectory)
    }

    @Test
    fun `A new difficulty keeps the files and the timing of the one it's made from`() = runBlocking {
        val original = import()
        val source = BeatmapFiles.load(original)
        val document = source.asNewDifficulty("Hard")

        assertTrue(document.hitObjects.isEmpty())
        assertEquals(source.timingPoints.filter { it.isTimingChange }, document.timingPoints)
        assertEquals(source.audioFilename, document.audioFilename)
        assertEquals(source.backgroundFilename, document.backgroundFilename)

        val unsaved = BeatmapFiles.createDifficulty(document, original)
        assertEquals(1, beatmaps().size)

        val saved = BeatmapFiles.saveNew(document.addHitObject(1000.0, Vec2.Zero, EditorHitObject.Circle), unsaved)
        assertEquals(setOf(original, saved), beatmaps().toSet())
        assertEquals("Hard", saved.version)
        assertEquals(1, saved.totalHitObjectCount)
    }

    @Test
    fun `A file replaced leaves the set once no difficulty uses it`() = runBlocking {
        val original = import()
        val copy = BeatmapFiles.saveCopy(BeatmapFiles.load(original).asCopy("Mine"), original)

        // Of the name the set's has.
        suspend fun replace(beatmap: BeatmapInfo, name: String): BeatmapInfo {
            val document = BeatmapFiles.load(beatmap)
            val saved = BeatmapFiles.save(document.withBackground(BeatmapFiles.addDraft("set", picked(name, "mine"))), beatmap)
            BeatmapFiles.discardDrafts("set")
            StoreImporter.removeUnusedFiles("set", listOf(document.backgroundFilename!!))
            return saved
        }

        val changed = replace(copy, "katamari2.jpg")
        assertEquals("katamari2 2.jpg", changed.backgroundFilename)
        assertEquals("mine", File(changed.backgroundPath!!).readText())
        assertEquals("background", File(original.backgroundPath!!).readText())

        // An update of the set keeps it, as the difficulty that uses it.
        import(background = "updated")
        assertEquals("mine", File(changed.backgroundPath!!).readText())

        val last = replace(LibraryManager.findBeatmap("set", "normal.osu")!!, "other.png")
        assertEquals("mine", File(last.backgroundPath!!).readText())
        assertFalse("katamari2.jpg" in setFiles("set"))
        assertTrue("katamari2 2.jpg" in setFiles("set"))

        // The database too.
        LibraryFiles.load()
        assertFalse("katamari2.jpg" in setFiles("set"))
    }

    @Test
    fun `An exported set is imported as it was`() = runBlocking {
        val original = import()
        val copy = BeatmapFiles.saveCopy(BeatmapFiles.load(original).asCopy("Mine"), original)
        val downloads = File(folder, "downloads").toOkioPath()

        val archive = BeatmapFiles.export(copy, downloads)
        assertTrue(archive.name.endsWith(".osz"))
        // The one there isn't written over.
        assertNotEquals(archive, BeatmapFiles.export(copy, downloads))

        LibraryManager.deleteBeatmapSet(LibraryManager.getLibrary().single())
        StoreImporter.importBeatmapSet(ImportSource.zip(archive), "imported")

        assertEquals(setOf("normal.osu", copy.filename), beatmaps().map { it.filename }.toSet())
        assertEquals("audio", File(beatmaps().first().audioPath).readText())
        assertEquals("background", File(beatmaps().first().backgroundPath!!).readText())
    }

    @Test
    fun `A test can have objects as large as osu!standard's`() {
        val document = BeatmapDocument.decode(osu)
        fun scale(usesStandard: Boolean) = document.toTestBeatmap("a.osu", 0.0, usesStandard)!!
            .createDroidPlayableBeatmap().hitObjects.objects.first().gameplayScale

        val standard = document.toBeatmap("a.osu").createStandardPlayableBeatmap().hitObjects.objects.first().gameplayScale

        assertEquals(standard, scale(true), 1e-4f)
        assertTrue(scale(false) > standard)
    }

    @Test
    fun `What wasn't saved is recovered, until it is`() = runBlocking {
        EditorRecovery.folder = File(folder, "recovery").toOkioPath()
        try {
            val original = import()
            val saved = BeatmapFiles.load(original)
            val song = File(folder, "song.ogg").apply { writeText("new song") }
            val name = BeatmapFiles.addDraft("set", song.toOkioPath())
            val edited = saved.addHitObject(100_000.0, Vec2.Zero, EditorHitObject.Circle).withAudio(name)

            val session = EditorRecovery.newSession()!!
            session.write(edited, saved, "set", original.filename, 1234.0)
            // The game is closed, and the system clears its cache.
            LibraryFiles.removeDraftFiles("set")
            song.delete()

            val recovered = EditorRecovery.findPending().single().recover(folder.toOkioPath())
            assertEquals(edited.encode(), recovered.document.encode())
            assertEquals(saved.encode(), recovered.savedDocument!!.encode())
            assertEquals(original, recovered.beatmap)
            assertEquals(1234.0, recovered.time, 0.0)
            assertEquals("new song", File(LibraryFiles.beatmapSetFile("set", name)!!).readText())

            // Saved, there's nothing to recover, nor once it's closed.
            recovered.session.write(edited, edited, "set", original.filename, 0.0)
            assertTrue(EditorRecovery.findPending().isEmpty())
            recovered.session.write(edited, null, "new set", null, 0.0)
            val new = EditorRecovery.findPending().single().recover(folder.toOkioPath())
            assertEquals("new set", new.beatmap.setDirectory)
            assertEquals(null, new.savedDocument)
            recovered.session.close()
            recovered.session.write(edited, null, "new set", null, 0.0)
            assertTrue(EditorRecovery.findPending().isEmpty())
        } finally {
            EditorRecovery.folder = null
            BeatmapFiles.discardDrafts("set")
        }
    }
}
