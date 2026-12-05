package com.osudroid.ui.hud

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HUDElementPropertyTest {

    private val font = HUDElementProperty.Choice(
        key = "font",
        label = "Font",
        default = HUDFont.Score,
        options = HUDFont.entries.map { HUDElementProperty.Choice.Option(it, it.serialName, it.serialName) },
    )

    @Test
    fun `A choice is written and read by the name of its option`() {
        assertEquals(JsonPrimitive("fredoka"), font.encode(HUDFont.Fredoka))
        assertEquals(HUDFont.Fredoka, font.decode(JsonPrimitive("fredoka")))
    }

    @Test
    fun `A choice of a newer version can't be read`() {
        assertNull(font.decode(JsonPrimitive("comic_sans")))
        assertNull(font.decode(JsonPrimitive(3)))
    }

    @Test
    fun `A number is kept in its range`() {
        val number = HUDElementProperty.Number("size", "Size", 1f, min = 0.5f, max = 2f, step = 0.1f)
        assertEquals(2f, number.decode(JsonPrimitive(7)))
        assertEquals(0.75f, number.decode(JsonPrimitive("0.75")))
        assertNull(number.decode(JsonPrimitive("big")))
    }

    @Test
    fun `A toggle reads booleans alone`() {
        val toggle = HUDElementProperty.Toggle("glow", "Glow", false)
        assertEquals(true, toggle.decode(JsonPrimitive(true)))
        assertNull(toggle.decode(JsonPrimitive("maybe")))
    }
}
