package com.osudroid.ui.scenes.settings

import com.osudroid.ui.scenes.settings.SettingsOption.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    private fun option(title: String, summary: String? = null) = SettingsOption(Type.Checkbox, title, title, summary)

    private val sections = listOf(
        SettingsSection.Gameplay to listOf(
            SettingsCategory("Sliders", listOf(option("Snaking in sliders"), option("Snaking out sliders", "Sliders retract"))),
            SettingsCategory("Hidden", listOf(option("Snaking hidden")), isVisible = false),
        ),
        SettingsSection.Audio to listOf(
            SettingsCategory("Volume", listOf(option("Music volume"), option("Effect volume", "Hit sounds and snaking"))),
        ),
        SettingsSection.Input to listOf(
            SettingsCategory("Touch", listOf(option("Remove slider lock"))),
        ),
    )

    private fun titles(results: List<Pair<SettingsSection, List<SettingsCategory>>>) =
        results.map { (section, categories) -> section to categories.map { c -> c.title to c.options.map { it.title } } }

    @Test
    fun `options match by title or summary, whatever the case`() {
        assertEquals(
            listOf(
                SettingsSection.Gameplay to listOf("Sliders" to listOf("Snaking in sliders", "Snaking out sliders")),
                SettingsSection.Audio to listOf("Volume" to listOf("Effect volume")),
            ),
            titles(filterSettings(sections, "  SNAKING ")),
        )
    }

    @Test
    fun `sections and categories without a match are left out`() {
        assertEquals(
            listOf(SettingsSection.Input to listOf("Touch" to listOf("Remove slider lock"))),
            titles(filterSettings(sections, "lock")),
        )
    }

    @Test
    fun `hidden categories are never shown`() {
        assertTrue(filterSettings(sections, "hidden").isEmpty())
    }

    @Test
    fun `an empty query or one without matches finds nothing`() {
        assertTrue(filterSettings(sections, "   ").isEmpty())
        assertTrue(filterSettings(sections, "nothing like this").isEmpty())
    }
}
