package com.osudroid.library

import com.osudroid.data.BeatmapOptions
import com.osudroid.data.DatabaseManager
import com.osudroid.library.store.FileStore
import com.osudroid.library.store.LibraryFiles
import com.osudroid.notifications.Notification
import com.osudroid.notifications.Notifications
import com.osudroid.settings.GameFolders
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.Skins
import com.reco1l.verktex.settings.Settings
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Without a platform the settings are only kept in memory; the database is an in-memory one, and
 * the folders and the file store are temporary ones.
 */
class LibraryImportTest {

    private lateinit var folder: File
    private lateinit var songs: File
    private lateinit var skins: File


    @Before
    fun setUp() {
        folder = Files.createTempDirectory("library-import").toFile()
        songs = File(folder, "Songs").apply { mkdirs() }
        skins = File(folder, "Skin").apply { mkdirs() }

        GameFolders.rootOverride = folder.path

        DatabaseManager.openInMemory()
        LibraryFiles.store = FileStore(File(folder, "files").toOkioPath())
        Notifications.reset()

        // The library is kept between tests: start from the empty database's.
        runBlocking { LibraryManager.loadFromDatabase() }
    }

    @After
    fun tearDown() {
        DatabaseManager.database.close()
        Notifications.reset()
        GameFolders.rootOverride = null
        OsuDroidImport.freeSpace = OsuDroidImport::libraryFreeSpace
        folder.deleteRecursively()
        OsuSettings.all.values.forEach { Settings.remove(it) }
    }


    // A zip archive with the files, by their path inside it.
    private fun archive(file: File, entries: Map<String, String>): File {
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }

    private val osu = File(javaClass.classLoader.getResource("beatmaps/Kenji Ninuma - DISCOPRINCE (peppy) [Normal].osu")!!.toURI()).readText()

    private val beatmapSet = mapOf(
        "Kenji Ninuma - DISCOPRINCE (peppy) [Normal].osu" to osu,
        "20.mp3" to "audio",
        "katamari2.jpg" to "background",
        "hitcircle.png" to "beatmap skin",
        "notes.txt" to "not used by the game",
        "unused.png" to "not used by the game",
    )

    private fun storedFiles() = DatabaseManager.storedFilesTable


    @Test
    fun testImportsABeatmapSetIntoTheStore() = runBlocking {
        val osz = archive(File(folder, "1 Kenji Ninuma - DISCOPRINCE.osz"), beatmapSet)

        assertEquals("1 Kenji Ninuma - DISCOPRINCE", LibraryImport.importBeatmapSet(osz.toOkioPath()))

        val files = storedFiles().getBeatmapSetFiles("1 Kenji Ninuma - DISCOPRINCE").map { it.filename }.toSet()
        assertEquals(setOf("Kenji Ninuma - DISCOPRINCE (peppy) [Normal].osu", "20.mp3", "katamari2.jpg", "hitcircle.png"), files)

        // Its files are found by their name, whatever its case.
        val audio = LibraryFiles.beatmapSetFile("1 Kenji Ninuma - DISCOPRINCE", "20.MP3")
        assertNotNull(audio)
        assertEquals("audio", File(audio!!).readText())

        // Nothing is extracted into osu!droid's folder, and the archive is kept.
        assertTrue(songs.listFiles()!!.isEmpty())
        assertTrue(osz.exists())

        LibraryManager.loadFromDatabase()
        val beatmap = LibraryManager.getLibrary().single().beatmaps.single()
        assertEquals("1 Kenji Ninuma - DISCOPRINCE", beatmap.setDirectory)
        assertEquals("audio", File(beatmap.audioPath).readText())
        assertEquals("background", File(beatmap.backgroundPath!!).readText())
    }

    @Test
    fun testASetIsReadyToBePlayedAsItsImported() = runBlocking {
        LibraryImport.importBeatmapSet(archive(File(folder, "1 Kenji Ninuma - DISCOPRINCE.osz"), beatmapSet).toOkioPath())

        // In the library without loading it again, with its difficulty calculated.
        val beatmap = LibraryManager.getLibrary().single().beatmaps.single()
        assertFalse(beatmap.needsDifficultyCalculation)
        assertTrue(beatmap.droidStarRating!! > 0f && beatmap.standardStarRating!! > 0f)
        assertTrue(beatmap.totalHitObjectCount > 0)

        // As the database has it.
        assertEquals(beatmap, DatabaseManager.beatmapInfoTable.getBeatmapSetList().single().beatmaps.single())
    }

    @Test
    fun testSetsAreImportedSeveralAtATime() = runBlocking {
        val archives = List(12) { i ->
            archive(File(folder, "Set $i.osz"), beatmapSet + ("20.mp3" to "audio $i"))
        } + archive(File(folder, "Copy.osz"), beatmapSet + ("20.mp3" to "audio 0"))

        withTimeout(60_000) { LibraryImport.importFiles(archives.map { it.toOkioPath() }).join() }

        // The two with the same files are one, whichever was first.
        val sets = LibraryManager.getLibrary()
        assertEquals(12, sets.size)
        assertEquals(sets.map { it.directory }.toSet(), DatabaseManager.beatmapInfoTable.getBeatmapSetPaths().toSet())
        assertTrue(sets.all { set -> set.beatmaps.none { it.needsDifficultyCalculation } })

        // Nothing opens a set when several were imported.
        assertNull(Notifications.entries.single().onTap)
    }

    @Test
    fun testANoVideoSetIsTheSetWithIt() = runBlocking {
        val osz = archive(File(folder, "1 Kenji Ninuma - DISCOPRINCE [no video].osz"), beatmapSet)

        assertEquals("1 Kenji Ninuma - DISCOPRINCE", LibraryImport.importBeatmapSet(osz.toOkioPath()))
    }

    @Test
    fun testTheSameSetIsImportedOnce() = runBlocking {
        val osz = archive(File(folder, "1 Kenji Ninuma - DISCOPRINCE.osz"), beatmapSet)
        val copy = osz.copyTo(File(folder, "Another Name.osz"))

        assertEquals("1 Kenji Ninuma - DISCOPRINCE", LibraryImport.importBeatmapSet(osz.toOkioPath()))
        assertEquals("1 Kenji Ninuma - DISCOPRINCE", LibraryImport.importBeatmapSet(copy.toOkioPath()))

        assertNull(storedFiles().getBeatmapSet("Another Name"))
    }

    @Test
    fun testAnUpdateTakesThePlaceOfTheSet() = runBlocking {
        val directory = "1 Kenji Ninuma - DISCOPRINCE"
        LibraryImport.importBeatmapSet(archive(File(folder, "$directory.osz"), beatmapSet + ("Old.osu" to osu.replace("Version:Normal", "Version:Old"))).toOkioPath())
        DatabaseManager.beatmapOptionsTable.upsert(BeatmapOptions(directory, isFavorite = true, offset = 12))
        val old = DatabaseManager.beatmapInfoTable.getBeatmapSetList().single().beatmaps
        assertEquals(2, old.size)

        val update = archive(File(folder, "Another name.osz"), beatmapSet.mapValues { (_, content) -> content.replace("OverallDifficulty:", "OverallDifficulty: ") })
        assertEquals(directory, LibraryImport.importDownloaded(update.toOkioPath(), directory))

        val set = DatabaseManager.beatmapInfoTable.getBeatmapSetList().single()
        assertEquals(directory, set.directory)
        assertFalse(set.beatmaps.single().md5 in old.map { it.md5 })
        assertEquals(BeatmapOptions(directory, isFavorite = true, offset = 12), DatabaseManager.beatmapOptionsTable.getOptions(directory))
    }

    @Test
    fun testRenamesAnInvalidArchive() = runBlocking {
        val osz = File(folder, "broken.osz").apply { writeText("not a zip") }

        assertNull(LibraryImport.importBeatmapSet(osz.toOkioPath()))

        assertFalse(osz.exists())
        assertTrue(File(folder, "broken.osz.badzip").exists())
    }

    @Test
    fun testASetWithoutAPlayableBeatmapIsntImported() = runBlocking {
        val osz = archive(File(folder, "Empty.osz"), mapOf("audio.mp3" to "audio"))

        assertNull(LibraryImport.importBeatmapSet(osz.toOkioPath()))

        assertTrue(File(folder, "Empty.badosz").exists())
        assertNull(storedFiles().getBeatmapSet("Empty"))
    }

    @Test
    fun testImportsASkinIntoTheStore() = runBlocking {
        val osk = archive(File(folder, "My Skin.osk"), mapOf("skin.ini" to "[General]", "hitcircle.png" to "image", "readme.txt" to "text"))

        assertEquals("My Skin", LibraryImport.importSkin(osk.toOkioPath()))

        assertEquals(setOf("skin.ini", "hitcircle.png"), storedFiles().getSkinFiles("My Skin").map { it.filename }.toSet())
        assertTrue(osk.exists())

        Skins.load()
        assertEquals(listOf("My Skin"), Skins.all.map { it.name })
    }

    @Test
    fun testCleanupDeletesTheFilesOfADeletedSet() = runBlocking {
        val osz = archive(File(folder, "1 Kenji Ninuma - DISCOPRINCE.osz"), beatmapSet)
        LibraryImport.importBeatmapSet(osz.toOkioPath())
        val audio = File(LibraryFiles.beatmapSetFile("1 Kenji Ninuma - DISCOPRINCE", "20.mp3")!!)

        LibraryManager.loadFromDatabase()
        LibraryManager.deleteBeatmapSet(LibraryManager.getLibrary().single())

        assertFalse(audio.exists())
        assertTrue(LibraryManager.getLibrary().isEmpty())
    }

    @Test
    fun testDeletingASkinLeavesTheFilesOthersUse() = runBlocking {
        val first = archive(File(folder, "First.osk"), mapOf("skin.ini" to "[General]", "hitcircle.png" to "shared", "cursor.png" to "own"))
        val second = archive(File(folder, "Second.osk"), mapOf("skin.ini" to "[General]", "hitcircle.png" to "shared"))
        LibraryImport.importSkin(first.toOkioPath())
        LibraryImport.importSkin(second.toOkioPath())
        Skins.load()

        val own = File(LibraryFiles.skinFile("First", "cursor.png")!!)
        Skins.delete("First")

        assertEquals(listOf("Second"), Skins.all.map { it.name })
        assertTrue(storedFiles().getSkinFiles("First").isEmpty())
        assertNull(LibraryFiles.skinFile("First", "cursor.png"))
        assertFalse(own.exists())
        assertEquals("shared", File(LibraryFiles.skinFile("Second", "hitcircle.png")!!).readText())
    }

    @Test
    fun testOsuDroidsFolderIsImportedOnlyWhenAskedAndLeftAsItIs() = runBlocking {
        val set = File(songs, "1 Kenji Ninuma - DISCOPRINCE").apply { mkdirs() }
        beatmapSet.forEach { (name, content) -> File(set, name).writeText(content) }

        val skin = File(skins, "Folder Skin").apply { mkdirs() }
        File(skin, "skin.ini").writeText("[General]")
        File(skin, "cursor.png").writeText("image")

        // osu!droid's own skin, at the root of its skins folder.
        File(skins, "hitcircle.png").writeText("image")

        assertEquals(3, OsuDroidImport.findPending().size)
        assertTrue(LibraryManager.getLibrary().isEmpty())

        withTimeout(30_000) { OsuDroidImport.importAll().join() }

        LibraryManager.loadFromDatabase()
        assertEquals(listOf("1 Kenji Ninuma - DISCOPRINCE"), LibraryManager.getLibrary().map { it.directory })
        assertEquals(listOf("Folder Skin", OsuDroidImport.ROOT_SKIN_NAME).sorted(), Skins.all.map { it.name }.sorted())

        // osu!droid keeps its files, and what was imported isn't offered again.
        assertTrue(File(set, "notes.txt").exists())
        assertTrue(File(skin, "skin.ini").exists())
        assertTrue(OsuDroidImport.findPending().isEmpty())
    }

    private fun osuDroidSet(name: String, audio: String) {
        val set = File(songs, name).apply { mkdirs() }
        (beatmapSet + ("20.mp3" to audio)).forEach { (file, content) -> File(set, file).writeText(content) }
    }

    private fun importFromOsuDroid(onlyWhatFits: Boolean = false) = runBlocking {
        withTimeout(30_000) { OsuDroidImport.importAll(onlyWhatFits).join() }
        LibraryManager.loadFromDatabase()
        LibraryManager.getLibrary().map { it.directory }
    }

    @Test
    fun testOsuDroidsLibraryIsntImportedWithoutSpaceForIt() = runBlocking {
        osuDroidSet("Small", "audio")
        osuDroidSet("Large", "a".repeat(1_000_000))
        OsuDroidImport.freeSpace = { OsuDroidImport.RESERVED_SPACE + 500_000 }

        assertEquals(emptyList<String>(), importFromOsuDroid())
        assertEquals(2, OsuDroidImport.findPending().size)
        assertEquals(Notification.State.Failed, Notifications.entries.single().state)
        assertNotNull(Notifications.entries.single().actionLabel)

        // Asked for what fits, the rest is still offered.
        assertEquals(listOf("Small"), importFromOsuDroid(onlyWhatFits = true))
        assertEquals(listOf("Large"), OsuDroidImport.findPending().map { it.path.name })

        OsuDroidImport.freeSpace = { OsuDroidImport.RESERVED_SPACE + 2_000_000 }
        assertEquals(listOf("Large", "Small"), importFromOsuDroid().sorted())
        assertTrue(OsuDroidImport.findPending().isEmpty())
    }

    @Test
    fun testASetThatRunsOutOfSpaceIsOfferedAgain() = runBlocking {
        osuDroidSet("Set", "audio")

        // The store can't be written to, and the space is gone by the time it fails.
        val store = LibraryFiles.store
        File(folder, "blocked").writeText("a file")
        LibraryFiles.store = FileStore(File(folder, "blocked/files").toOkioPath())
        val free = ArrayDeque(listOf(Long.MAX_VALUE, Long.MAX_VALUE))
        OsuDroidImport.freeSpace = { free.removeFirstOrNull() ?: 0L }

        assertEquals(emptyList<String>(), importFromOsuDroid())
        assertEquals(1, OsuDroidImport.findPending().size)

        LibraryFiles.store = store
        OsuDroidImport.freeSpace = { null }
        assertEquals(listOf("Set"), importFromOsuDroid())
    }

    @Test
    fun testImportsPickedFilesAndDeletesTheCopies() = runBlocking {
        val picked = File(folder, "Picked").apply { mkdirs() }
        val osz = archive(File(picked, "1 Kenji Ninuma - DISCOPRINCE.osz"), beatmapSet)
        val osk = archive(File(picked, "My Skin.OSK"), mapOf("skin.ini" to "[General]", "hitcircle.png" to "image"))
        val other = File(picked, "notes.txt").apply { writeText("text") }

        withTimeout(30_000) {
            LibraryImport.importFiles(listOf(osz, osk, other).map { it.toOkioPath() }, deleteAfter = true).join()
        }

        assertEquals(listOf("1 Kenji Ninuma - DISCOPRINCE"), LibraryManager.getLibrary().map { it.directory })
        assertEquals(listOf("My Skin"), Skins.all.map { it.name })
        assertFalse(osz.exists() || osk.exists() || other.exists())
    }

    @Test
    fun testRefreshesRunInTheBackgroundOneAtATime() = runBlocking {

        // Kept outside osu!droid's folder, whose archives are offered to import.
        val elsewhere = File(folder, "Elsewhere").apply { mkdirs() }
        val osz = archive(File(elsewhere, "1 Kenji Ninuma - DISCOPRINCE.osz"), beatmapSet)

        val first = LibraryImport.refresh(osz.path)
        val second = LibraryImport.refresh()

        withTimeout(30_000) { LibraryImport.awaitIdle() }

        assertTrue(first.isCompleted && second.isCompleted)
        assertFalse(LibraryImport.isRefreshing)
        assertEquals(listOf("1 Kenji Ninuma - DISCOPRINCE"), LibraryManager.getLibrary().map { it.directory })

        // A single message told of the set imported, osu!droid's folder has nothing to offer.
        val messages = Notifications.entries.filter { it.state != Notification.State.Active }
        assertEquals(1, messages.size)
        assertEquals(Notification.State.Info, messages[0].state)
        // Tapping it opens the set.
        assertNotNull(messages[0].onTap)
    }
}
