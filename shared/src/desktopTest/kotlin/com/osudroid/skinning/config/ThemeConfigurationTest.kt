package com.osudroid.skinning.config

import com.osudroid.skinning.config.ThemeConfiguration.Companion.MIN_ACCENT_LUMINANCE
import com.osudroid.skinning.config.ThemeConfiguration.Companion.luminance
import com.osudroid.skinning.config.ThemeConfiguration.Companion.readable
import com.reco1l.verktex.data.Color4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeConfigurationTest {

    @Test
    fun `The default accent is kept`() {
        val accent = ThemeConfiguration().accentColor
        val readable = readable(accent)

        assertEquals(accent.red, readable.red, 0f)
        assertEquals(accent.green, readable.green, 0f)
        assertEquals(accent.blue, readable.blue, 0f)
    }

    @Test
    fun `Black becomes a grey light enough to read`() {
        val readable = readable(Color4("#000000"))

        assertTrue(luminance(readable) >= MIN_ACCENT_LUMINANCE)
        // Barely lighter than it needs: a grey of about 58%.
        assertEquals(readable.red, readable.green, 1e-6f)
        assertEquals(0.58f, readable.red, 0.02f)
    }

    @Test
    fun `A dark color is lightened keeping its hue`() {
        val readable = readable(Color4("#000080"))

        assertTrue(luminance(readable) >= MIN_ACCENT_LUMINANCE)
        assertTrue(luminance(readable) < MIN_ACCENT_LUMINANCE + 0.01f)
        // Still a blue: mixing with white keeps blue the strongest channel and red and green equal.
        assertTrue(readable.blue > readable.red)
        assertEquals(readable.red, readable.green, 1e-6f)
    }

    @Test
    fun `A transparent accent becomes opaque`() {
        assertEquals(1f, readable(Color4(1f, 1f, 1f, 0.2f)).alpha, 0f)
    }
}
