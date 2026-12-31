@file:kotlin.jvm.JvmName("FileChecksums")

package com.osudroid.utils

import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import kotlin.jvm.JvmName
import okio.use
import okio.HashingSink
import okio.IOException
import okio.Path.Companion.toPath
import okio.blackholeSink
import okio.buffer

private const val TAG = "FileChecksums"

/**
 * Computes the MD5 checksum of the file at [path], as lowercase hexadecimal digits, or an empty string
 * if it can't be read.
 */
fun md5Checksum(path: String): String = checksum(path) { HashingSink.md5(it) }

/**
 * Computes the SHA-256 checksum of the file at [path], as lowercase hexadecimal digits, or an empty string
 * if it can't be read.
 */
fun sha256Checksum(path: String): String = checksum(path) { HashingSink.sha256(it) }

private fun checksum(path: String, createSink: (okio.Sink) -> HashingSink): String {
    return try {
        val hashingSink = createSink(blackholeSink())
        Platform.fileSystem.source(path.toPath()).buffer().use { source ->
            hashingSink.buffer().use { source.readAll(it) }
        }
        hashingSink.hash.hex()
    } catch (e: IOException) {
        Logger.e(TAG, "getFileChecksum " + e.message, e)
        ""
    }
}
