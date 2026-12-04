package com.osudroid.library.store

import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import kotlin.random.Random
import okio.Buffer
import okio.FileSystem
import okio.HashingSink
import okio.IOException
import okio.Path
import okio.Source
import okio.buffer
import okio.use

/**
 * A content-addressed store of files, as osu!lazer's: each file is kept once, named by the SHA-256 of
 * its content, at `<root>/<h0>/<h0h1>/<hash>` (`0/0a/0abc12...`), without an extension. What a file
 * is called and what uses it is the database's to know; the store only knows contents.
 *
 * SHA-256 rather than MD5: two files with the same hash are the same file here, and MD5 collisions
 * can be made at will, so an archive could replace another's file. MD5 stays for what servers
 * require (a beatmap's checksum).
 */
class FileStore(val root: Path, private val fileSystem: FileSystem = Platform.fileSystem) {

    /**
     * A file added to the store: its [hash] and its [size] in bytes.
     */
    data class StoredFile(val hash: String, val size: Long)

    // Files are written here first, and moved to their hash once it's known.
    private val temporaryFolder = root / TEMPORARY_FOLDER


    /**
     * The path of the file with [hash], whether it's stored or not.
     */
    fun pathOf(hash: String): Path {
        require(isHash(hash)) { "\"$hash\" isn't a SHA-256 hash" }
        return root / hash.substring(0, 1) / hash.substring(0, 2) / hash
    }

    /**
     * Whether the file with [hash] is stored.
     */
    operator fun contains(hash: String) = isHash(hash) && fileSystem.exists(pathOf(hash))

    /**
     * Adds the content of [source], closing it, unless a file with the same content is already stored.
     *
     * @return Its hash and size.
     */
    fun add(source: Source): StoredFile {
        fileSystem.createDirectories(temporaryFolder)
        val temporary = temporaryFolder / "${Random.nextLong().toULong().toString(16)}.tmp"

        try {
            val hashing = HashingSink.sha256(fileSystem.sink(temporary))
            val size = source.use { input -> hashing.buffer().use { it.writeAll(input) } }
            val hash = hashing.hash.hex()
            val target = pathOf(hash)

            if (fileSystem.exists(target)) {
                fileSystem.delete(temporary)
            } else {
                target.parent?.let(fileSystem::createDirectories)
                // Atomic, so a file at its hash is always whole: one interrupted stays in the
                // temporary folder, which [cleanup] empties.
                fileSystem.atomicMove(temporary, target)
            }

            return StoredFile(hash, size)
        } catch (e: IOException) {
            fileSystem.delete(temporary, mustExist = false)
            throw e
        }
    }

    /**
     * Adds [bytes], see [add].
     */
    fun add(bytes: ByteArray): StoredFile = add(Buffer().write(bytes))

    /**
     * Opens the file with [hash] to read it.
     */
    fun open(hash: String): Source = fileSystem.source(pathOf(hash))

    /**
     * Deletes the files [isUsed] says aren't used, and the temporary files left by interrupted adds.
     * Files that aren't named as a hash at their place are left alone.
     *
     * @return How many files were deleted.
     */
    fun cleanup(isUsed: (hash: String) -> Boolean): Int {
        var deleted = 0

        try {
            fileSystem.deleteRecursively(temporaryFolder, mustExist = false)
        } catch (e: IOException) {
            Logger.e(TAG, "Failed to delete the temporary files", e)
        }

        val folders = fileSystem.listOrNull(root) ?: return 0

        for (first in folders) {
            if (first.name.length != 1) continue

            for (second in fileSystem.listOrNull(first) ?: continue) {
                for (file in fileSystem.listOrNull(second) ?: continue) {
                    val hash = file.name

                    if (!isHash(hash) || pathOf(hash) != file || isUsed(hash)) {
                        continue
                    }

                    try {
                        fileSystem.delete(file)
                        deleted++
                    } catch (e: IOException) {
                        Logger.e(TAG, "Failed to delete $file", e)
                    }
                }
            }
        }

        return deleted
    }

    companion object {
        private const val TAG = "FileStore"

        private const val TEMPORARY_FOLDER = ".tmp"

        private val HASH = Regex("[0-9a-f]{64}")

        /**
         * Whether [value] is a SHA-256 hash as the store names files: 64 lowercase hexadecimal digits.
         */
        fun isHash(value: String) = HASH.matches(value)
    }
}
