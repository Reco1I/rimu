package com.osudroid.settings

import java.nio.file.Files
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataFolderTest {

    private val root = Files.createTempDirectory("data-folder").toOkioPath()
    private val privateFolder = root / "private"
    private val sharedFolder = root / "storage" / "rimu"
    private val files = FileSystem.SYSTEM

    private val data = mapOf(
        "files/0/0a/0abc" to "a song",
        "files/1/1b/1bcd" to "a background",
        "replays/score.rmr" to "a replay",
        "databases/room-release.db" to "the database",
        "databases/room-release.db-wal" to "its log",
        "default-skin.json" to "a layout",
        "editor-recovery/1/session.json" to "a beatmap",
    )

    @After
    fun tearDown() = files.deleteRecursively(root)


    // Each is what a start of the game makes.
    private fun folder(hasAccess: Boolean = true, freeSpace: Long? = null) =
        DataFolder(privateFolder, sharedFolder, "room-release.db", files) { freeSpace }.apply { resolve(hasAccess) }

    private fun write(folder: Path, name: String, text: String) {
        val file = folder / name
        files.createDirectories(file.parent!!)
        files.write(file) { writeUtf8(text) }
    }

    private fun read(folder: Path, name: String) = files.read(folder / name) { readUtf8() }

    private fun writeData(folder: Path) {
        data.forEach { (name, text) -> write(folder, name, text) }
        write(folder, "settings.json", """{ "cursorSize": 80, "onlineToken": "secret" }""")
    }

    private fun assertHasData(folder: Path) = data.forEach { (name, text) -> assertEquals(text, read(folder, name)) }

    private fun assertHasNoData(folder: Path) =
        (data.keys + "settings.json").forEach { assertFalse("$it in $folder", files.exists(folder / it)) }

    private fun moveToShared() {
        folder().apply {
            runBlocking { copyLibrary { } }
            scheduleMove()
        }
    }


    @Test
    fun `it is the private folder by default, and nothing is made in the shared storage without access`() {
        val folder = folder(hasAccess = false)

        assertEquals(privateFolder, folder.current)
        assertFalse(folder.isShared)
        assertFalse(folder.isUnavailable)
        assertFalse(files.exists(sharedFolder))
    }

    @Test
    fun `the data is moved on the next start, and only then deleted`() {
        writeData(privateFolder)
        write(privateFolder, "databases/room-release.db-shm", "shared memory")
        write(privateFolder, "private-settings.json", "the account")
        write(privateFolder, "other-library/file", "not the game's")
        moveToShared()
        assertHasData(privateFolder)

        // What changed after the copy.
        write(privateFolder, "databases/room-release.db", "the database")
        write(privateFolder, "files/2/2c/2cde", "a late file")

        val folder = folder()
        assertEquals(sharedFolder, folder.current)
        assertTrue(folder.isShared)
        assertFalse(folder.hasMoveFailed)
        assertHasData(sharedFolder)
        assertEquals("a late file", read(sharedFolder, "files/2/2c/2cde"))
        assertFalse(files.exists(sharedFolder / "databases/room-release.db-shm"))
        assertTrue(files.exists(sharedFolder / ".nomedia"))
        assertHasData(privateFolder)

        folder.deleteLeftovers()
        assertHasNoData(privateFolder)
        assertEquals("the account", read(privateFolder, "private-settings.json"))
        assertEquals("not the game's", read(privateFolder, "other-library/file"))

        // And it stays there.
        assertEquals(sharedFolder, folder().apply { deleteLeftovers() }.current)
        assertHasData(sharedFolder)
    }

    @Test
    fun `the account isn't moved to the shared storage`() {
        writeData(privateFolder)
        moveToShared()
        folder()

        assertTrue("cursorSize" in read(sharedFolder, "settings.json"))
        assertFalse("secret" in read(sharedFolder, "settings.json"))
    }

    @Test
    fun `the data is moved back, leaving the player's files in the shared folder`() {
        writeData(sharedFolder)
        write(sharedFolder, "notes.txt", "the player's")
        folder().scheduleUse()
        folder().apply {
            runBlocking { copyLibrary { } }
            scheduleMove()
        }

        val folder = folder()
        folder.deleteLeftovers()

        assertEquals(privateFolder, folder.current)
        assertHasData(privateFolder)
        assertHasNoData(sharedFolder)
        assertEquals("the player's", read(sharedFolder, "notes.txt"))
    }

    @Test
    fun `a new installation uses the data it finds`() {
        writeData(sharedFolder)
        write(privateFolder, "databases/room-release.db", "an empty database")

        val first = folder()
        assertEquals(privateFolder, first.current)
        assertTrue(first.isSharedFolderPresent())
        assertTrue(first.hasSharedData())
        first.scheduleUse()

        val folder = folder()
        folder.deleteLeftovers()
        assertEquals(sharedFolder, folder.current)
        assertHasData(sharedFolder)
        assertHasNoData(privateFolder)
    }

    @Test
    fun `moving replaces the data the shared folder has`() {
        writeData(privateFolder)
        write(sharedFolder, "databases/room-release.db", "an old database")
        write(sharedFolder, "files/3/3d/3def", "an old file")
        moveToShared()
        folder()

        assertHasData(sharedFolder)
        assertFalse(files.exists(sharedFolder / "files/3/3d/3def"))
    }

    @Test
    fun `without access the shared folder's data is left alone`() {
        writeData(privateFolder)
        moveToShared()
        folder().deleteLeftovers()

        val folder = folder(hasAccess = false)
        assertTrue(folder.isShared)
        assertTrue(folder.isUnavailable)
        assertEquals(privateFolder, folder.current)
        folder.deleteLeftovers()
        assertHasData(sharedFolder)

        // Once it's back, it's used again.
        assertEquals(sharedFolder, folder().current)

        folder(hasAccess = false).giveUpShared()
        folder().apply {
            deleteLeftovers()
            assertFalse(isShared)
            assertTrue(hasSharedData())
        }
        assertHasData(sharedFolder)
    }

    @Test
    fun `a move that can't be made leaves the data where it was`() {
        writeData(privateFolder)
        moveToShared()

        val folder = folder(hasAccess = false)
        assertTrue(folder.hasMoveFailed)
        assertEquals(privateFolder, folder.current)
        folder.deleteLeftovers()
        assertHasData(privateFolder)

        // It isn't tried again by itself.
        assertEquals(privateFolder, folder().current)
    }

    @Test
    fun `cancelling deletes what was copied`() {
        writeData(privateFolder)
        val folder = folder()

        runBlocking {
            val job: Job = launch {
                val context = currentCoroutineContext()
                folder.copyLibrary { context.cancel(CancellationException("cancelled")) }
            }
            job.join()
            assertTrue(job.isCancelled)
        }

        assertHasNoData(sharedFolder)
        assertHasData(privateFolder)
        assertEquals(privateFolder, folder().current)
    }

    @Test
    fun `the space the move needs is told`() {
        writeData(privateFolder)

        assertNull(folder().findMissingSpace())
        assertNull(folder(freeSpace = DataFolder.RESERVED_SPACE * 2).findMissingSpace())
        assertNotNull(folder(freeSpace = DataFolder.RESERVED_SPACE).findMissingSpace())
    }
}
