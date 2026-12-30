package com.osudroid.editor

import com.osudroid.beatmaps.Beatmap
import com.osudroid.data.BeatmapInfo
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.library.BeatmapCache
import com.osudroid.library.LibraryManager
import com.osudroid.library.store.LibraryFiles
import com.osudroid.library.store.StoreImporter
import com.reco1l.verktex.Platform
import kotlinx.coroutines.CoroutineScope
import okio.IOException
import okio.Path.Companion.toPath

/**
 * Reads the beatmaps the editor opens from the library, and saves them in it.
 */
object BeatmapFiles {

    /**
     * Reads the file of [beatmap].
     *
     * @throws IOException If it can't be read.
     * @throws IllegalArgumentException If it isn't a beatmap.
     */
    fun load(beatmap: BeatmapInfo): BeatmapDocument =
        BeatmapDocument.decode(Platform.fileSystem.read(beatmap.path.toPath()) { readUtf8() })

    /**
     * Saves [document] over the file of [beatmap].
     *
     * @return The beatmap as the library has it now.
     * @throws IOException If it can't be saved.
     */
    suspend fun save(document: BeatmapDocument, beatmap: BeatmapInfo): BeatmapInfo {
        val saved = StoreImporter.saveBeatmap(beatmap.setDirectory, beatmap.filename, document.withBreaksBetweenObjects().encodeToBytes())
        BeatmapCache.invalidate(beatmap.md5)
        return saved
    }

    /**
     * Adds [document] to the set of [original] as a difficulty of its own, once it was made one
     * ([BeatmapDocument.asCopy]).
     *
     * @return The new beatmap.
     * @throws IOException If it can't be saved.
     */
    suspend fun saveCopy(document: BeatmapDocument, original: BeatmapInfo): BeatmapInfo =
        StoreImporter.saveBeatmap(original.setDirectory, availableFilename(document, original.setDirectory), document.withBreaksBetweenObjects().encodeToBytes())

    /**
     * Whether the set of [beatmap] already has a difficulty called [name], whatever its case.
     */
    fun hasDifficulty(beatmap: BeatmapInfo, name: String): Boolean =
        LibraryManager.getLibrary().find { it.directory == beatmap.setDirectory }?.beatmaps
            ?.any { it.version.equals(name.trim(), ignoreCase = true) } == true

    /**
     * The name of a difficulty made from [name] that the set of [beatmap] doesn't have, to suggest it.
     */
    fun suggestedName(beatmap: BeatmapInfo, name: String): String {
        val copy = "$name (edit)"
        return generateSequence(2) { it + 1 }.map { "$name (edit $it)" }.let { sequenceOf(copy) + it }.first { !hasDifficulty(beatmap, it) }
    }

    // As osu! names them, without the characters file systems don't take.
    private fun availableFilename(document: BeatmapDocument, directory: String): String {
        fun metadata(key: String) = document[DocumentSection.METADATA, key].orEmpty()

        val name = "${metadata("Artist")} - ${metadata("Title")} (${metadata("Creator")}) [${metadata("Version")}]"
            .replace(forbiddenCharacters, "")
            .take(MAX_FILENAME_LENGTH)

        val names = sequenceOf("$name.osu") + generateSequence(2) { it + 1 }.map { "$name $it.osu" }
        return names.first { LibraryFiles.beatmapSetFile(directory, it) == null }
    }

    private val forbiddenCharacters = Regex("[\\\\/:*?\"<>|\\x00-\\x1f]")

    private const val MAX_FILENAME_LENGTH = 200
}

/**
 * The beatmap to test [document] with from [time], without what's before it: its objects from then on, or all of them
 * when there are none left. `null` for a beatmap without objects.
 */
fun BeatmapDocument.toTestBeatmap(path: String, time: Double, scope: CoroutineScope? = null): Beatmap? {
    val remaining = hitObjects.filter { it.time >= time }.ifEmpty { hitObjects }
    if (remaining.isEmpty()) {
        return null
    }
    return copy(hitObjects = remaining).withBreaksBetweenObjects().toBeatmap(path, scope)
}
