package com.osudroid.library.store

import java.nio.file.Files
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FileStoreTest {

    private val fileSystem = FileSystem.SYSTEM

    private lateinit var root: Path
    private lateinit var store: FileStore

    @Before
    fun setUp() {
        root = Files.createTempDirectory("file-store").toOkioPath()
        store = FileStore(root, fileSystem)
    }

    @After
    fun tearDown() {
        fileSystem.deleteRecursively(root)
    }


    @Test
    fun testFilesAreStoredByTheirSha256() {
        val file = store.add("hello".encodeToByteArray())

        // sha256("hello")
        val hash = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
        assertEquals(hash, file.hash)
        assertEquals(5L, file.size)
        assertEquals(root / "2" / "2c" / hash, store.pathOf(hash))
        assertEquals("hello", fileSystem.read(store.pathOf(hash)) { readUtf8() })
        assertTrue(hash in store)
    }

    @Test
    fun testTheSameContentIsStoredOnce() {
        val first = store.add("same".encodeToByteArray())
        val second = store.add("same".encodeToByteArray())

        assertEquals(first, second)
        assertEquals(1, storedFiles().size)
    }

    @Test
    fun testOpenReadsTheContent() {
        val file = store.add("content".encodeToByteArray())

        assertEquals("content", store.open(file.hash).buffer().use { it.readUtf8() })
    }

    @Test
    fun testCleanupDeletesUnusedAndTemporaryFiles() {
        val used = store.add("used".encodeToByteArray())
        val unused = store.add("unused".encodeToByteArray())

        // An add that was interrupted, and a file the store didn't write.
        fileSystem.write(root / ".tmp" / "interrupted.tmp") { writeUtf8("partial") }
        fileSystem.write(root / "notes.txt") { writeUtf8("not stored") }

        assertEquals(1, store.cleanup { it == used.hash })

        assertTrue(used.hash in store)
        assertFalse(unused.hash in store)
        assertFalse(fileSystem.exists(root / ".tmp"))
        assertTrue(fileSystem.exists(root / "notes.txt"))
    }

    @Test
    fun testOnlySha256HashesAreAccepted() {
        assertTrue(FileStore.isHash("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"))
        assertFalse(FileStore.isHash("5d41402abc4b2a76b9719d911017c592"))
        assertFalse(FileStore.isHash("2CF24DBA5FB0A30E26E83B2AC5B9E29E1B161E5C1FA7425E73043362938B9824"))
        assertFalse("../../etc/passwd" in store)
    }

    private fun storedFiles() = fileSystem.listRecursively(root).filter { fileSystem.metadata(it).isRegularFile }.toList()
}
