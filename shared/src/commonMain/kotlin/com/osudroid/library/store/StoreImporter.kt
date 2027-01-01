package com.osudroid.library.store

import com.osudroid.ui.scenes.songselect.SongSelectCovers
import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.parser.BeatmapParser
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetInfo
import com.osudroid.data.BeatmapSetFile
import com.osudroid.data.DatabaseManager
import com.osudroid.data.SkinFile
import com.osudroid.data.StoredBeatmapSet
import com.osudroid.data.StoredSkin
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.library.DifficultyCalculationManager
import com.osudroid.library.LibraryManager
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.ByteString
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import com.reco1l.verktex.io.openZipArchive
import kotlin.time.Clock

/**
 * The files of a beatmap set or skin to import: those of a zip archive, or of a folder.
 *
 * Their names are relative to the root, with `/` between folders, the folder every file is in
 * stripped (archives made from a folder), and macOS's metadata left out.
 */
class ImportSource private constructor(
    private val fileSystem: FileSystem,
    private val root: Path,
    private val isRecursive: Boolean
) {

    /**
     * Each file's path in its [fileSystem], by its name.
     */
    val files: Map<String, Path> by lazy {
        val paths = if (isRecursive) fileSystem.listRecursively(root).toList() else fileSystem.list(root)

        val byName = paths
            .filter { fileSystem.metadataOrNull(it)?.isRegularFile == true }
            .associateBy { it.relativeTo(root).segments.joinToString("/") }
            .filterKeys { !it.startsWith("__MACOSX/") && !it.substringAfterLast('/').startsWith("._") }

        ImportFilter.withoutCommonFolder(byName.keys).mapValues { (_, name) -> byName.getValue(name) }
    }

    /**
     * The size of all its files in bytes, uncompressed: the most that importing it can take, as not all are kept.
     */
    val size: Long
        get() = files.values.sumOf { fileSystem.metadataOrNull(it)?.size ?: 0L }

    /**
     * Reads the text of the file [name], `null` if it can't.
     */
    fun readText(name: String): String? {
        val path = files[name] ?: return null

        return try {
            fileSystem.read(path) { readUtf8() }
        } catch (e: IOException) {
            null
        }
    }

    /**
     * Adds the files [names] to the [store].
     *
     * @return The hash of each, by its name.
     */
    fun addTo(store: FileStore, names: Collection<String>): Map<String, String> =
        names.associateWith { name -> store.add(fileSystem.source(files.getValue(name))).hash }

    companion object {

        /**
         * The files of the zip [archive].
         *
         * @throws IOException If it isn't a valid zip archive.
         */
        fun zip(archive: Path, fileSystem: FileSystem = Platform.fileSystem) = ImportSource(fileSystem.openZipArchive(archive), "/".toPath(), true)

        /**
         * The files of [folder] and its folders, or only those at its root without [recursive].
         */
        fun folder(folder: Path, recursive: Boolean = true) = ImportSource(Platform.fileSystem, folder, recursive)
    }
}

/**
 * Imports beatmap sets and skins into the file store: their files that the game reads
 * ([ImportFilter]) are stored, and the database records which files make them up. Several can be
 * imported at a time.
 */
object StoreImporter {

    private const val TAG = "StoreImporter"

    // Sets and skins are recorded one at a time, so two with the same files imported at once are one.
    private val recordMutex = Mutex()


    /**
     * Imports the beatmap set of [source] as [directory], replacing the one of that name. A set
     * with the same files as one already imported isn't imported again. The difficulty of its beatmaps
     * is calculated too, so it's ready to be played once it's in the library, which it's added to
     * right away ([LibraryManager.addBeatmapSet]).
     *
     * @return The name of the set imported, or of the one it's the same as, `null` if none of its
     * beatmaps can be played.
     */
    suspend fun importBeatmapSet(source: ImportSource, directory: String): String? {
        val store = LibraryFiles.store
        val table = DatabaseManager.storedFilesTable

        val names = ImportFilter.beatmapSetFiles(source.files.keys, source::readText)
        if (names.none { it.endsWith(".osu", ignoreCase = true) }) {
            return null
        }

        val hashes = source.addTo(store, names)
        val contentHash = contentHash(hashes.mapKeys { (name, _) -> StoryboardFiles.normalize(name) })

        table.findBeatmapSetByContent(contentHash)?.let { return it }

        val dateImported = Clock.System.now().toEpochMilliseconds()
        val beatmaps = coroutineScope {
            hashes.filterKeys { it.endsWith(".osu", ignoreCase = true) }.map { (filename, hash) ->
                async(DifficultyCalculationManager.dispatcher) {
                    parseBeatmap(store.pathOf(hash).toString(), directory, filename, dateImported, difficultyScope = this)
                }
            }.awaitAll().filterNotNull()
        }

        if (beatmaps.isEmpty()) {
            return null
        }

        val files = hashes.map { (filename, hash) -> BeatmapSetFile(directory, filename, StoryboardFiles.normalize(filename), hash) }

        return recordMutex.withLock {
            table.findBeatmapSetByContent(contentHash)?.let { return@withLock it }

            // The difficulties the player made in the set replaced aren't in what's imported: they stay.
            val kept = editedBeatmaps(directory).filter { edited -> files.none { it.filenameLower == edited.filenameLower } }
            val keptBeatmaps = kept.mapNotNull { file ->
                LibraryManager.findBeatmap(directory, file.filename) ?: parseBeatmap(store.pathOf(file.hash).toString(), directory, file.filename, dateImported)
            }
            val allFiles = files + kept
            val allBeatmaps = beatmaps + keptBeatmaps

            table.putBeatmapSet(StoredBeatmapSet(directory, contentHash(allFiles), dateImported), allFiles, allBeatmaps)
            LibraryFiles.setBeatmapSetFiles(directory, allFiles)
            LibraryManager.addBeatmapSet(BeatmapSetInfo(beatmaps[0].setId, directory, allBeatmaps))

            directory
        }
    }

    /**
     * Writes the beatmap file [filename] of the beatmap set [directory], one it has or a new one, with [contents],
     * and updates the library with it, as the editor saves it. Its difficulty is calculated too.
     *
     * @return The beatmap as the library has it.
     * @throws IOException If it can't be stored, or it isn't a beatmap that can be played.
     */
    suspend fun saveBeatmap(directory: String, filename: String, contents: ByteString): BeatmapInfo {
        val store = LibraryFiles.store
        val table = DatabaseManager.storedFilesTable

        val hash = store.add(contents.toByteArray()).hash
        val now = Clock.System.now().toEpochMilliseconds()

        val beatmap = withContext(DifficultyCalculationManager.dispatcher) {
            parseBeatmap(store.pathOf(hash).toString(), directory, filename, now, difficultyScope = this)
        } ?: throw IOException("$filename can't be played")

        return recordMutex.withLock {
            val set = table.getBeatmapSet(directory) ?: throw IOException("The library doesn't have the beatmap set $directory")
            val file = BeatmapSetFile(directory, filename, StoryboardFiles.normalize(filename), hash)
            val files = table.getBeatmapSetFiles(directory).filter { it.filenameLower != file.filenameLower } + file

            table.putBeatmap(set.copy(contentHash = contentHash(files)), file, beatmap)
            LibraryFiles.setBeatmapSetFiles(directory, files)

            val current = LibraryManager.getLibrary().find { it.directory == directory }
            val beatmaps = current?.beatmaps.orEmpty().filter { !it.isSameFile(beatmap) } + beatmap
            LibraryManager.addBeatmapSet(BeatmapSetInfo(current?.id ?: beatmap.setId, directory, beatmaps))

            beatmap
        }
    }

    /**
     * Takes [beatmap] out of its beatmap set, in the database and the library. Its file stays in the store until it's
     * cleaned up, and what the set's other beatmaps may use stays in the set.
     *
     * @return Whether it was, false if it's the only beatmap of its set, which is left as it is.
     */
    internal suspend fun removeBeatmap(beatmap: BeatmapInfo): Boolean = recordMutex.withLock {
        val table = DatabaseManager.storedFilesTable
        val directory = beatmap.setDirectory

        val current = LibraryManager.getLibrary().find { it.directory == directory } ?: return@withLock false
        val beatmaps = current.beatmaps.filter { !it.isSameFile(beatmap) }
        if (beatmaps.isEmpty()) {
            return@withLock false
        }

        // The UI test browsers' sets have no files in the store.
        val set = table.getBeatmapSet(directory)
        val (removed, files) = table.getBeatmapSetFiles(directory)
            .partition { it.filenameLower == StoryboardFiles.normalize(beatmap.filename) }

        table.deleteBeatmap(set?.copy(contentHash = contentHash(files)), removed.firstOrNull(), beatmap)
        if (set != null) {
            LibraryFiles.setBeatmapSetFiles(directory, files)
        }
        LibraryManager.addBeatmapSet(current.copy(beatmaps = beatmaps))
        true
    }

    // The .osu files of a set that the game's editor made, see BeatmapDocument.isMadeByEditor.
    private suspend fun editedBeatmaps(directory: String): List<BeatmapSetFile> =
        DatabaseManager.storedFilesTable.getBeatmapSetFiles(directory).filter { file ->
            file.filenameLower.endsWith(".osu") && try {
                BeatmapDocument.isMadeByEditor(Platform.fileSystem.read(LibraryFiles.store.pathOf(file.hash)) { readUtf8() })
            } catch (e: IOException) {
                Logger.e(TAG, "Failed to read $directory/${file.filename}", e)
                false
            }
        }

    private fun contentHash(files: List<BeatmapSetFile>) = contentHash(files.associate { it.filenameLower to it.hash })

    /**
     * Imports the skin of [source] as [name], replacing the one of that name. A skin with the same
     * files as one already imported isn't imported again.
     *
     * @return The name of the skin imported, or of the one it's the same as, `null` if it has no
     * file the game reads.
     */
    suspend fun importSkin(source: ImportSource, name: String): String? {
        val table = DatabaseManager.storedFilesTable

        val names = ImportFilter.skinFiles(source.files.keys, source::readText)
        if (names.isEmpty()) {
            return null
        }

        val hashes = source.addTo(LibraryFiles.store, names)
        val contentHash = contentHash(hashes.mapKeys { (filename, _) -> StoryboardFiles.normalize(filename) })

        table.findSkinByContent(contentHash)?.let { return it }

        val files = hashes.map { (filename, hash) -> SkinFile(name, filename, StoryboardFiles.normalize(filename), hash) }

        return recordMutex.withLock {
            table.findSkinByContent(contentHash)?.let { return@withLock it }

            table.putSkin(StoredSkin(name, contentHash, Clock.System.now().toEpochMilliseconds()), files)
            LibraryFiles.setSkinFiles(name, files)

            name
        }
    }

    /**
     * Takes the skin [name] out of the database. Its files stay in the store until it's cleaned up.
     */
    internal suspend fun removeSkin(name: String) = recordMutex.withLock {
        DatabaseManager.storedFilesTable.deleteSkin(name)
        LibraryFiles.setSkinFiles(name, null)
    }

    /**
     * Parses the beatmaps of every beatmap set of the store again, replacing those the database
     * has, e.g. once they were cleared. Their difficulty is left to [DifficultyCalculationManager.calculateDifficulties].
     */
    suspend fun rescanBeatmapSets() {
        val store = LibraryFiles.store
        val table = DatabaseManager.storedFilesTable
        val dateImported = Clock.System.now().toEpochMilliseconds()

        val beatmaps = table.getAllBeatmapSetFiles()
            .filter { it.filenameLower.endsWith(".osu") }
            .mapNotNull { parseBeatmap(store.pathOf(it.hash).toString(), it.setDirectory, it.filename, dateImported) }

        DatabaseManager.beatmapInfoTable.insertAll(beatmaps)
    }

    /**
     * Deletes the files of the store that no beatmap set or skin uses anymore.
     *
     * @return How many were deleted.
     */
    suspend fun cleanup(): Int {
        // A database kept in memory (tests, the UI test browsers) doesn't know the game's store's files.
        if (DatabaseManager.isInMemory && LibraryFiles.isDefaultStore) {
            return 0
        }

        val used = DatabaseManager.storedFilesTable.getUsedHashes().toHashSet()
        // The thumbnails are of the game's own store, not of one a test gives.
        if (LibraryFiles.isDefaultStore) {
            SongSelectCovers.cleanup { it in used }
        }
        return LibraryFiles.store.cleanup { it in used }
    }

    // The beatmap of a stored .osu file, null if it can't be played (another mode, or it doesn't parse). With a
    // difficultyScope, its hit objects are read and its difficulty calculated, until the scope is cancelled.
    private fun parseBeatmap(
        path: String,
        directory: String,
        filename: String,
        dateImported: Long,
        difficultyScope: CoroutineScope? = null
    ): BeatmapInfo? = try {
        val beatmap = BeatmapParser(path, difficultyScope).parse(difficultyScope != null)

        BeatmapInfo(beatmap, directory, filename, dateImported, false, difficultyScope).also {
            if (difficultyScope != null) {
                calculateDifficulty(it, beatmap, difficultyScope)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.e(TAG, "$directory/$filename can't be played", e)
        null
    }

    // One that can't be calculated is imported without its star ratings, and tried again with the library's.
    private fun calculateDifficulty(beatmapInfo: BeatmapInfo, beatmap: Beatmap, scope: CoroutineScope) = try {
        DifficultyCalculationManager.calculateStarRatings(beatmapInfo, beatmap, scope)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.e(TAG, "Failed to calculate the difficulty of ${beatmapInfo.setDirectory}/${beatmapInfo.filename}", e)
    }
}
