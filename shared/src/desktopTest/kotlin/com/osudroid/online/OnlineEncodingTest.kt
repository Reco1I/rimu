package com.osudroid.online

import com.osudroid.utils.sha256Checksum
import java.io.File
import java.math.BigInteger
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class OnlineEncodingTest {

    @Test
    fun `Test HTTP dates match SimpleDateFormat`() {
        val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("GMT") }

        for (millis in listOf(0L, 951_782_400_000L, 1_700_000_000_123L, 4_102_444_799_000L, -86_400_000L, 1_709_164_800_000L)) {
            assertEquals(format.format(Date(millis)) + " GMT", OnlineFileOperator.formatHttpDate(millis))
        }
    }

    @Test
    fun `Test SHA-256 checksum matches MessageDigest`() {
        val file = File.createTempFile("checksum", ".bin").apply { deleteOnExit() }
        file.writeBytes(ByteArray(5000) { (it * 31).toByte() })

        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        val expected = BigInteger(1, digest).toString(16).padStart(64, '0')

        assertEquals(expected, sha256Checksum(file.path))
    }
}
