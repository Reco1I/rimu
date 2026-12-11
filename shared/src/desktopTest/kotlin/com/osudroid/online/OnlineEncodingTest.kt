package com.osudroid.online

import com.osudroid.utils.sha256Checksum
import java.io.File
import java.math.BigInteger
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Test

class OnlineEncodingTest {

    @Test
    fun `Test SHA-256 checksum matches MessageDigest`() {
        val file = File.createTempFile("checksum", ".bin").apply { deleteOnExit() }
        file.writeBytes(ByteArray(5000) { (it * 31).toByte() })

        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        val expected = BigInteger(1, digest).toString(16).padStart(64, '0')

        assertEquals(expected, sha256Checksum(file.path))
    }
}
