package com.osudroid.library.store

/**
 * The files a beatmap set's events refer to: its backgrounds, videos and storyboard (sprites, the
 * frames of animations and samples), which importing keeps. The storyboard itself is read by
 * [com.osudroid.storyboard.StoryboardParser] as it's played.
 */
class StoryboardFiles private constructor(

    /**
     * The paths referred to, relative to the set's root with `/` between folders, in lowercase as
     * osu! file names are case-insensitive.
     */
    val paths: Set<String>,

    /**
     * Whether every event was understood. When it's not, a file may be missing from [paths].
     */
    val isComplete: Boolean
) {

    companion object {

        private val SECTION = Regex("^\\[(.+)]\\s*$")

        /**
         * Reads the `[Events]` of each of [files] (the text of the set's `.osu` and `.osb` files),
         * with the variables of their `[Variables]` sections substituted.
         */
        fun scan(files: Collection<String>): StoryboardFiles {
            val variables = HashMap<String, String>()

            // Variables first: an .osb's apply to the events of every file, as osu!stable reads them.
            for (text in files) {
                forEachLine(text, "Variables") { line ->
                    val separator = line.indexOf('=')
                    if (line.startsWith('$') && separator > 1) {
                        variables[line.substring(0, separator).trim()] = line.substring(separator + 1).trim()
                    }
                }
            }

            // Longest names first, so that $ab isn't replaced as $a followed by "b".
            val sortedVariables = variables.entries.sortedByDescending { it.key.length }
            val paths = HashSet<String>()
            var isComplete = true

            for (text in files) {
                forEachLine(text, "Events") { rawLine ->
                    // Commands are indented, and comments start with //.
                    if (rawLine.startsWith(' ') || rawLine.startsWith('_') || rawLine.startsWith("//")) {
                        return@forEachLine
                    }

                    var line = rawLine
                    if ('$' in line) {
                        for ((name, value) in sortedVariables) {
                            line = line.replace(name, value)
                        }
                    }

                    if (!readEvent(line, paths)) {
                        isComplete = false
                    }
                }
            }

            return StoryboardFiles(paths, isComplete)
        }

        // Adds the files of an event, returning whether it was understood.
        private fun readEvent(line: String, paths: MutableSet<String>): Boolean {
            val fields = splitFields(line)
            if (fields.isEmpty()) {
                return true
            }

            fun add(path: String): Boolean {
                val normalized = normalize(path)
                if (normalized.isEmpty() || '$' in normalized) {
                    return false
                }
                paths += normalized
                return true
            }

            return when (fields[0]) {
                // Background: 0,time,"file",x,y
                "0", "Background" -> fields.size < 3 || add(fields[2])

                // Video: 1,time,"file" or Video,time,"file"
                "1", "Video" -> fields.size >= 3 && add(fields[2])

                // Break periods and colour changes name no file.
                "2", "Break", "3", "Colour" -> true

                // Sprite,layer,origin,"file",x,y
                "4", "Sprite" -> fields.size >= 4 && add(fields[3])

                // Sample,time,layer,"file",volume
                "5", "Sample" -> fields.size >= 4 && add(fields[3])

                // Animation,layer,origin,"file",x,y,frameCount,frameDelay,loopType: file0.png...
                "6", "Animation" -> {
                    val frameCount = fields.getOrNull(6)?.toIntOrNull()
                    if (fields.size < 7 || frameCount == null || frameCount < 0) {
                        return false
                    }

                    val file = fields[3]
                    val dot = file.lastIndexOf('.')
                    val name = if (dot >= 0) file.substring(0, dot) else file
                    val extension = if (dot >= 0) file.substring(dot) else ""

                    // The file itself is kept too: some storyboards name a frame directly.
                    add(file) && (0 until frameCount).all { add("$name$it$extension") }
                }

                else -> false
            }
        }

        // The fields of an event: comma separated, a field in quotes may hold commas.
        private fun splitFields(line: String): List<String> {
            val fields = ArrayList<String>()
            val current = StringBuilder()
            var inQuotes = false

            for (char in line) {
                when {
                    char == '"' -> inQuotes = !inQuotes
                    char == ',' && !inQuotes -> {
                        fields += current.toString().trim()
                        current.clear()
                    }
                    else -> current.append(char)
                }
            }

            fields += current.toString().trim()
            return fields
        }

        /**
         * [path] as [paths] holds them: relative, with `/` between folders, in lowercase.
         */
        fun normalize(path: String) = path.trim().trim('"').replace('\\', '/').trimStart('/').lowercase()

        // Calls [action] with each non-blank line of the section [name] of an osu! file.
        private inline fun forEachLine(text: String, name: String, action: (String) -> Unit) {
            var inSection = false

            for (rawLine in text.lineSequence()) {
                val line = rawLine.trimEnd('\r')
                val section = SECTION.matchEntire(line.trim())

                if (section != null) {
                    inSection = section.groupValues[1] == name
                    continue
                }

                if (inSection && line.isNotBlank()) {
                    action(line)
                }
            }
        }
    }
}
