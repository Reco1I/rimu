package com.osudroid.library.store

import com.osudroid.ui.scenes.songselect.SongSelectCovers
import com.osudroid.beatmaps.parser.BeatmapParser
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetFile
import com.osudroid.data.DatabaseManager
import com.osudroid.data.SkinFile
import com.osudroid.data.StoredBeatmapSet
import com.osudroid.data.StoredSkin
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import kotlin.coroutines.cancellation.CancellationException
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
 * ([ImportFilter]) are stored, and the database records which files make them up.
 */
object StoreImporter {

    private const val TAG = "StoreImporter"


    /**
     * Imports the beatmap set of [source] as [directory], replacing the one of that name. A set
     * with the same files as one already imported isn't imported again.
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
        val beatmaps = hashes.filterKeys { it.endsWith(".osu", ignoreCase = true) }.mapNotNull { (filename, hash) ->
            parseBeatmap(store.pathOf(hash).toString(), directory, filename, dateImported)
        }

        if (beatmaps.isEmpty()) {
            return null
        }

        val files = hashes.map { (filename, hash) -> BeatmapSetFile(directory, filename, StoryboardFiles.normalize(filename), hash) }
        table.putBeatmapSet(StoredBeatmapSet(directory, contentHash, dateImported), files, beatmaps)
        LibraryFiles.setBeatmapSetFiles(directory, files)

        return directory
    }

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
        table.putSkin(StoredSkin(name, contentHash, Clock.System.now().toEpochMilliseconds()), files)
        LibraryFiles.setSkinFiles(name, files)

        return name
    }

    /**
     * Parses the beatmaps of every beatmap set of the store again, replacing those the database
     * has, e.g. once they were cleared.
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

    // The beatmap of a stored .osu file, null if it can't be played (another mode, or it doesn't parse).
    private fun parseBeatmap(path: String, directory: String, filename: String, dateImported: Long): BeatmapInfo? = try {
        BeatmapInfo(BeatmapParser(path).parse(false), directory, filename, dateImported, false)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.e(TAG, "$directory/$filename can't be played", e)
        null
    }
}
