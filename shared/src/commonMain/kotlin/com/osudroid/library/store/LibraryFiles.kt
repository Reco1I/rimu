package com.osudroid.library.store

import com.osudroid.data.BeatmapSetFile
import com.osudroid.data.DatabaseManager
import com.osudroid.data.SkinFile
import com.reco1l.verktex.Platform
import kotlin.jvm.JvmName
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.ByteString.Companion.encodeUtf8
import okio.Path.Companion.toPath

/**
 * The files of the library's beatmap sets and skins, in the [store], by their name: what reads a
 * set's or a skin's file asks here for its path, as it read it from a folder before.
 *
 * The beatmap sets' names are kept in memory, loaded with the library ([load]) and updated as sets
 * are imported or deleted, so that their files are found without the database, which suspends. A
 * skin's are loaded when it's chosen ([loadSkin]).
 */
object LibraryFiles {

    /**
     * The file store, in the application's private folder, next to the database. Tests give one of
     * their own.
     */
    var store: FileStore
        get() = currentStore ?: FileStore(Platform.storage.dataDirectory / "files").also {
            currentStore = it
            isDefaultStore = true
        }
        set(value) {
            currentStore = value
            isDefaultStore = false
        }

    private var currentStore: FileStore? = null

    /**
     * Whether [store] is the game's own, not one a test gave.
     */
    var isDefaultStore = false
        private set

    private val lock = SynchronizedObject()

    // Each set's files by their name in lowercase, with their hash.
    private val setFiles = HashMap<String, Map<String, String>>()

    // The files the editor's beatmaps use that weren't saved in their sets yet, each set's paths by their name in lowercase.
    private val draftFiles = HashMap<String, Map<String, String>>()

    // The files of the skins loaded, by name, the same way.
    private val skinFiles = HashMap<String, Map<String, String>>()


    /**
     * Loads the names of every beatmap set's files.
     */
    suspend fun load() {
        val files = DatabaseManager.storedFilesTable.getAllBeatmapSetFiles()
        val bySet = files.groupBy { it.setDirectory }.mapValues { (_, files) -> files.toNameMap() }

        synchronized(lock) {
            setFiles.clear()
            setFiles.putAll(bySet)
        }
    }

    /**
     * Sets the files of the beatmap set [directory], as it's imported, or removes them without
     * [files], as it's deleted.
     */
    fun setBeatmapSetFiles(directory: String, files: List<BeatmapSetFile>?) = synchronized(lock) {
        if (files == null) setFiles -= directory else setFiles[directory] = files.toNameMap()
    }

    /**
     * The path of the file [filename] of the beatmap set [directory], whatever its case, `null` if
     * the set has no such file.
     *
     * A [directory] that is an absolute path is a folder, as the beatmap sets the UI test browsers
     * make up: the file is looked for in it.
     */
    fun beatmapSetFile(directory: String, filename: String?): String? {
        if (filename.isNullOrEmpty()) {
            return null
        }

        val name = normalize(filename)
        val (hash, draft) = synchronized(lock) { setFiles[directory]?.get(name) to draftFiles[directory]?.get(name) }

        return when {
            hash != null -> store.pathOf(hash).toString()
            draft != null -> draft
            directory.toPath().isAbsolute -> "${directory.trimEnd('/')}/$filename"
            else -> null
        }
    }

    /**
     * Has the beatmap set [directory], which may not be in the library yet, find its file [filename] at [path], until it's
     * saved in the set or the drafts are [removed][removeDraftFiles]: what's being edited is shown and played with it.
     */
    fun addDraftFile(directory: String, filename: String, path: String) = synchronized(lock) {
        draftFiles[directory] = draftFiles[directory].orEmpty() + (normalize(filename) to path)
    }

    /**
     * Forgets the files added with [addDraftFile] to the beatmap set [directory], returning their paths.
     */
    fun removeDraftFiles(directory: String): Collection<String> = synchronized(lock) { draftFiles.remove(directory) }?.values.orEmpty()

    /**
     * The path of the draft [filename] of the beatmap set [directory], `null` if it has no such draft.
     */
    fun draftFile(directory: String, filename: String): String? = synchronized(lock) { draftFiles[directory]?.get(normalize(filename)) }

    /**
     * The files of the beatmap set [directory], their names (as the set has them) by their path.
     */
    fun beatmapSetFiles(directory: String): Map<String, String> {
        val files = synchronized(lock) { setFiles[directory] } ?: return emptyMap()
        return files.entries.associate { (name, hash) -> name to store.pathOf(hash).toString() }
    }


    /**
     * Loads the names of the files of the skin [name], if they aren't.
     */
    suspend fun loadSkin(name: String) {
        if (synchronized(lock) { name in skinFiles }) {
            return
        }

        val files = DatabaseManager.storedFilesTable.getSkinFiles(name).toNameMap()
        synchronized(lock) { skinFiles[name] = files }
    }

    /**
     * Sets the files of the skin [name], as it's imported or changed, or forgets them without
     * [files], as it's deleted.
     */
    fun setSkinFiles(name: String, files: List<SkinFile>?) = synchronized(lock) {
        if (files == null) skinFiles -= name else skinFiles[name] = files.toNameMap()
    }

    /**
     * The path of the file [filename] (`/` between folders) of the skin [name], whatever its case,
     * `null` if it has none or the skin isn't loaded.
     */
    fun skinFile(name: String, filename: String): String? {
        val hash = synchronized(lock) { skinFiles[name]?.get(normalize(filename)) } ?: return null
        return store.pathOf(hash).toString()
    }

    /**
     * The files of the skin [name], the path of each by its name in lowercase, none if it isn't loaded.
     */
    fun skinFiles(name: String): Map<String, String> {
        val files = synchronized(lock) { skinFiles[name] } ?: return emptyMap()
        return files.entries.associate { (filename, hash) -> filename to store.pathOf(hash).toString() }
    }

    /**
     * Whether the skin [name] is loaded and has the file [filename].
     */
    fun hasSkinFile(name: String, filename: String) = synchronized(lock) { skinFiles[name]?.containsKey(normalize(filename)) == true }


    private fun normalize(filename: String) = StoryboardFiles.normalize(filename)

    @JvmName("setFilesToNameMap")
    private fun List<BeatmapSetFile>.toNameMap() = associate { it.filenameLower to it.hash }

    @JvmName("skinFilesToNameMap")
    private fun List<SkinFile>.toNameMap() = associate { it.filenameLower to it.hash }
}

/**
 * The hash identifying a set of files, by their names in lowercase and the hashes of their
 * contents: the same files have the same one, whatever their order.
 */
fun contentHash(files: Map<String, String>): String =
    files.entries.sortedBy { it.key }.joinToString("\n") { (name, hash) -> "$name:$hash" }.encodeUtf8().sha256().hex()
