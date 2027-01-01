package com.osudroid.editor

import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.hitobjects.CircleSizeCalculator
import com.osudroid.data.BeatmapInfo
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.library.BeatmapCache
import com.osudroid.library.LibraryManager
import com.osudroid.library.store.LibraryFiles
import com.osudroid.library.store.StoreImporter
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import okio.IOException
import okio.Path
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
     * A beatmap the library doesn't have yet, of [document], in a beatmap set of its own. It isn't stored until it's
     * [saved][saveNew].
     */
    fun createBeatmap(document: BeatmapDocument): BeatmapInfo {
        val title = document[DocumentSection.METADATA, "Title"].orEmpty()
        val artist = document[DocumentSection.METADATA, "Artist"].orEmpty()
        val name = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" - ").toFilename().ifEmpty { "New beatmap" }

        val taken = LibraryManager.getLibrary().mapTo(HashSet()) { it.directory.lowercase() }
        return unsavedBeatmap(document, numbered(name).first { it.lowercase() !in taken })
    }

    /**
     * A beatmap the library doesn't have yet, of [document], in the set of [beatmap]. It isn't stored until it's
     * [saved][saveNew].
     */
    fun createDifficulty(document: BeatmapDocument, beatmap: BeatmapInfo): BeatmapInfo = unsavedBeatmap(document, beatmap.setDirectory)

    /**
     * A beatmap the library doesn't have, of [document], in the set [directory].
     */
    internal fun unsavedBeatmap(document: BeatmapDocument, directory: String) =
        BeatmapInfo(document.toBeatmap(""), directory, "", Clock.System.now().toEpochMilliseconds(), false)

    /**
     * Saves [document] over the file of [beatmap].
     *
     * @return The beatmap as the library has it now.
     * @throws IOException If it can't be saved.
     */
    suspend fun save(document: BeatmapDocument, beatmap: BeatmapInfo): BeatmapInfo {
        val saved = store(document, beatmap.setDirectory, beatmap.filename)
        BeatmapCache.invalidate(beatmap.md5)
        return saved
    }

    /**
     * Saves [document], that of [beatmap], for the first time, with its beatmap set if that's new too.
     *
     * @return The beatmap as the library has it.
     * @throws IOException If it can't be saved.
     */
    suspend fun saveNew(document: BeatmapDocument, beatmap: BeatmapInfo): BeatmapInfo =
        store(document, beatmap.setDirectory, availableFilename(document, beatmap.setDirectory), createsSet = true)

    /**
     * Adds [document] to the set of [original] as a difficulty of its own, once it was made one
     * ([BeatmapDocument.asCopy]).
     *
     * @return The new beatmap.
     * @throws IOException If it can't be saved.
     */
    suspend fun saveCopy(document: BeatmapDocument, original: BeatmapInfo): BeatmapInfo =
        store(document, original.setDirectory, availableFilename(document, original.setDirectory))

    // With the files picked for it, those it still uses.
    private suspend fun store(document: BeatmapDocument, directory: String, filename: String, createsSet: Boolean = false): BeatmapInfo {
        val drafts = HashMap<String, Path>()
        for (name in listOfNotNull(document.audioFilename, document.backgroundFilename)) {
            LibraryFiles.draftFile(directory, name)?.let { drafts[name] = it.toPath() }
        }
        return StoreImporter.saveBeatmap(directory, filename, document.withBreaksBetweenObjects().encodeToBytes(), drafts, createsSet)
    }

    /**
     * Has [file], picked by the player, used by the beatmaps edited of the set [directory], by the name returned, which no
     * other file of the set has. It's stored in the set as a beatmap naming it is saved, and deleted by [discardDrafts].
     */
    fun addDraft(directory: String, file: Path): String {
        val extension = file.name.substringAfterLast('.', "").lowercase().let { if (it.isEmpty()) "" else ".$it" }
        // The game splits events at every comma, also those between quotes.
        val name = numbered(file.name.substringBeforeLast('.').replace(",", "").toFilename().ifEmpty { "file" })
            .map { it + extension }
            .first { !hasFile(directory, it) }

        LibraryFiles.addDraftFile(directory, name, file.toString())
        return name
    }

    // The sets of the UI test browsers are folders, where every name has a path.
    private fun hasFile(directory: String, name: String) =
        LibraryFiles.beatmapSetFile(directory, name)?.let { Platform.fileSystem.exists(it.toPath()) } == true

    /**
     * Deletes the files picked for the set [directory], once it isn't edited anymore: those saved are in the set.
     */
    fun discardDrafts(directory: String) {
        for (path in LibraryFiles.removeDraftFiles(directory)) {
            try {
                Platform.fileSystem.delete(path.toPath(), mustExist = false)
            } catch (e: IOException) {
                // Left in the cache, which the system clears.
                Logger.w(TAG, "Couldn't delete $path: ${e.message}")
            }
        }
    }

    /**
     * Writes the whole set of [beatmap], as it's saved, to a `.osz` file in [folder], with a name no file there has.
     *
     * @return The file.
     * @throws IOException If it can't be written.
     */
    suspend fun export(beatmap: BeatmapInfo, folder: Path): Path {
        val fileSystem = Platform.fileSystem
        fileSystem.createDirectories(folder)

        val archive = numbered(beatmap.fullBeatmapsetName.toFilename()).map { folder / "$it.osz" }.first { !fileSystem.exists(it) }
        StoreImporter.exportBeatmapSet(beatmap.setDirectory, archive)
        return archive
    }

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
            .toFilename()

        return numbered(name).map { "$it.osu" }.first { LibraryFiles.beatmapSetFile(directory, it) == null }
    }

    private fun numbered(name: String) = sequenceOf(name) + generateSequence(2) { it + 1 }.map { "$name $it" }

    // Without the characters file systems don't take, and those that end a name in a beatmap's events. Windows takes no dot
    // nor space at its end, and a hidden file at its start isn't wanted.
    private fun String.toFilename() = replace(forbiddenCharacters, "").take(MAX_FILENAME_LENGTH).trim(' ', '.')

    private val forbiddenCharacters = Regex("[\\\\/:*?\"<>|\\x00-\\x1f]")

    private const val TAG = "BeatmapFiles"

    private const val MAX_FILENAME_LENGTH = 200
}

/**
 * The beatmap to test [document] with from [time], without what's before it: its objects from then on, or all of them
 * when there are none left. `null` for a beatmap without objects.
 *
 * @param usesStandardCircleSize See [useStandardCircleSize].
 */
fun BeatmapDocument.toTestBeatmap(
    path: String,
    time: Double,
    usesStandardCircleSize: Boolean = false,
    scope: CoroutineScope? = null
): Beatmap? {
    val remaining = hitObjects.filter { it.time >= time }.ifEmpty { hitObjects }
    if (remaining.isEmpty()) {
        return null
    }
    return copy(hitObjects = remaining).withBreaksBetweenObjects().toBeatmap(path, scope).apply {
        if (usesStandardCircleSize) useStandardCircleSize()
    }
}

/**
 * Has this beatmap, before it's converted to be played, played with objects as large as osu!standard's: its circle size is
 * the osu!droid one that's as large.
 */
fun Beatmap.useStandardCircleSize() {
    difficulty.difficultyCS = CircleSizeCalculator.standardCSToDroidCS(difficulty.difficultyCS)
    difficulty.gameplayCS = CircleSizeCalculator.standardCSToDroidCS(difficulty.gameplayCS)
}
