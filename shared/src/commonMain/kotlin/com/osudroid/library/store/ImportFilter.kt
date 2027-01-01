package com.osudroid.library.store

import com.osudroid.skinning.SkinElements
import com.osudroid.skinning.config.SkinConfiguration
import com.osudroid.skinning.config.SkinConfigurationLoader

/**
 * Decides which files of an imported archive are stored: those the game reads, so that the store
 * doesn't keep what nothing uses (unused images, editor leftovers, `Thumbs.db`...).
 *
 * - A skin keeps the files [SkinElements] lists, its fonts named by its configuration.
 * - A beatmap set keeps its `.osu` files, what they refer to (audio, backgrounds, videos, the files
 *   hit objects name), its storyboard's files and its beatmap skin, under the skin's rule.
 *
 * Storyboards aren't drawn yet, but their files are always kept: when a storyboard can't be read
 * fully, the set keeps every image, sound and video, rather than risk losing one.
 *
 * Paths are relative to the archive's root, with `/` between folders, and compared ignoring case,
 * as osu! does; the paths returned are spelled as given.
 */
object ImportFilter {

    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "bmp")

    private val AUDIO_EXTENSIONS = setOf("mp3", "ogg", "wav")

    private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "avi", "flv", "mkv", "webm", "mov", "wmv", "mpg", "mpeg")


    /**
     * The files of a skin to store, out of [entries].
     *
     * @param readText Reads an entry's text, for its configuration.
     */
    fun skinFiles(entries: Collection<String>, readText: (String) -> String?): Set<String> {
        val byName = entries.associateBy { StoryboardFiles.normalize(it) }

        val configuration = SkinConfigurationLoader.decode(
            jsonText = byName[SkinConfigurationLoader.JSON_FILE]?.let(readText),
            iniText = byName[SkinConfigurationLoader.INI_FILE]?.let(readText)
        )

        return entries.filterTo(LinkedHashSet()) { SkinElements.isSkinFile(it, configuration.fonts) }
    }

    /**
     * The files of a beatmap set to store, out of [entries].
     *
     * @param readText Reads an entry's text, for its `.osu` and `.osb` files.
     */
    fun beatmapSetFiles(entries: Collection<String>, readText: (String) -> String?): Set<String> {
        val byName = entries.associateBy { StoryboardFiles.normalize(it) }
        val kept = HashSet<String>()

        val beatmaps = byName.keys.filter { it.endsWith(".osu") }
        val storyboards = byName.keys.filter { it.endsWith(".osb") }
        kept += beatmaps
        kept += storyboards

        val texts = (beatmaps + storyboards).mapNotNull { byName[it]?.let(readText) }

        for (text in texts) {
            kept += referencedFiles(text)
        }

        val storyboard = StoryboardFiles.scan(texts)
        kept += storyboard.paths

        for (name in byName.keys) {
            val extension = name.substringAfterLast('.', "")

            val isKept = when {
                // The beatmap skin: at the set's root, as the skin's rule has it.
                SkinElements.isSkinFile(name, SkinConfiguration.Default.fonts) -> true

                // Better too much than a storyboard missing a file.
                !storyboard.isComplete -> extension in IMAGE_EXTENSIONS || extension in AUDIO_EXTENSIONS || extension in VIDEO_EXTENSIONS

                else -> false
            }

            if (isKept) {
                kept += name
            }
        }

        return entries.filterTo(LinkedHashSet()) { StoryboardFiles.normalize(it) in kept }
    }

    /**
     * Strips the folder every entry is in, if they're all in one, as some archives are made: the
     * skin or set is that folder's content.
     *
     * @return Each entry by its path from the root found.
     */
    fun withoutCommonFolder(entries: Collection<String>): Map<String, String> {
        val normalized = entries.associateBy { it.replace('\\', '/').trimStart('/') }
        val first = normalized.keys.firstOrNull() ?: return emptyMap()
        val folder = first.substringBefore('/', "")

        val isCommon = folder.isNotEmpty() && normalized.keys.all { it.startsWith("$folder/") }
        if (!isCommon) {
            return normalized
        }

        return normalized.mapKeys { (path, _) -> path.removePrefix("$folder/") }
    }

    /**
     * The files the `.osu` file of [text] names, normalized: its audio, its samples and those of its events.
     */
    fun filesOfBeatmap(text: String): Set<String> = referencedFiles(text).toSet() + StoryboardFiles.scan(listOf(text)).paths

    // The files an .osu file names outside of its events: its audio and the files of hit objects' samples.
    private fun referencedFiles(text: String): List<String> {
        val files = ArrayList<String>()
        var section = ""

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()

            if (line.startsWith('[') && line.endsWith(']')) {
                section = line.substring(1, line.length - 1)
                continue
            }

            when (section) {
                "General" -> if (line.startsWith("AudioFilename")) {
                    line.substringAfter(':', "").takeIf { it.isNotBlank() }?.let { files += StoryboardFiles.normalize(it) }
                }

                // The sample of a hit object is its last field, normalSet:additionSet:index:volume:filename.
                "HitObjects" -> {
                    val sample = line.substringAfterLast(',')
                    if ('|' in sample) continue

                    val parts = sample.split(':')
                    if (parts.size >= 5 && parts[4].isNotBlank()) {
                        files += StoryboardFiles.normalize(parts[4])
                    }
                }
            }
        }

        return files
    }
}
