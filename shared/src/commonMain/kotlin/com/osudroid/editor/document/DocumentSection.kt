package com.osudroid.editor.document

/**
 * A section of a `.osu` file, with its [lines] as the file has them. What's before the first one, the file's header,
 * is the section without a [name].
 */
data class DocumentSection(val name: String, val lines: List<String>) {

    /**
     * The value of [key], `null` if the section doesn't have it.
     */
    operator fun get(key: String): String? = lines.firstOrNull { it.isPropertyOf(key) }?.substringAfter(':')?.trim()

    /**
     * This section with [key] set to [value], keeping the place and the spacing of the line it replaces.
     */
    fun with(key: String, value: String): DocumentSection {
        // A value can't span lines: it would be read as other properties.
        val text = value.replace(lineBreaks, " ").trim()

        val index = lines.indexOfFirst { it.isPropertyOf(key) }
        if (index >= 0) {
            val line = lines[index]
            val valueStart = line.indexOf(':') + 1
            val spacing = line.substring(valueStart).takeWhile { it == ' ' }.ifEmpty { separatorSpacing }

            return copy(lines = lines.toMutableList().also { it[index] = line.substring(0, valueStart) + spacing + text })
        }

        val end = lines.indexOfLast { it.isNotBlank() } + 1
        return copy(lines = lines.toMutableList().also { it.add(end, "$key:$separatorSpacing$text") })
    }

    // osu! writes a space after the colon in these alone.
    private val separatorSpacing
        get() = if (name == GENERAL || name == EDITOR) " " else ""

    // Lines that start with a space or an underscore, and comments, aren't read by the game.
    private fun String.isPropertyOf(key: String) =
        startsWith(key) && substring(key.length).trimStart().startsWith(':')

    companion object {
        const val GENERAL = "General"
        const val EDITOR = "Editor"
        const val METADATA = "Metadata"
        const val DIFFICULTY = "Difficulty"
        const val EVENTS = "Events"
        const val TIMING_POINTS = "TimingPoints"
        const val COLORS = "Colours"
        const val HIT_OBJECTS = "HitObjects"

        private val lineBreaks = Regex("[\r\n]+")
    }
}
