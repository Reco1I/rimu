package com.osudroid.settings

import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okio.FileSystem
import okio.IOException
import okio.Path

/**
 * Where the game keeps its data on a host that can keep it in the device's shared storage (Android's `/rimu`), where it
 * outlives the game being uninstalled, rather than in the application's private folder, the default.
 *
 * The folder can't change while the game runs, as its database and settings are open. Moving the data takes two steps:
 * [copyLibrary] copies the files of the library and the replays, which can be many and never change, while the game runs,
 * then [scheduleMove] has the next start ([resolve], before anything is open) copy the rest and use the new folder. The
 * old one is only deleted after that ([deleteLeftovers]), so a move that's interrupted or fails loses nothing.
 *
 * What's private to the installation ([OsuSettings.privateNames], the account) always stays in the private folder:
 * other applications can read the shared one.
 *
 * @param privateDirectory The application's private folder, which also remembers the choice.
 * @param sharedDirectory The folder in the shared storage, null when there's no such storage right now.
 * @param databaseName The name of the game's database file, by which a folder is known to have the game's data.
 */
class DataFolder(
    private val privateDirectory: Path,
    val sharedDirectory: Path?,
    private val databaseName: String,
    private val fileSystem: FileSystem = Platform.fileSystem,
    private val freeSpace: (Path) -> Long? = Platform::getFreeSpace
) {

    @Serializable
    private enum class Change {
        // To the other folder, with the data.
        Move,
        // To the shared folder, with the data it already has.
        Use
    }

    @Serializable
    private data class State(
        val isShared: Boolean = false,
        // What the next start does.
        val change: Change? = null,
        // Whether the folder that isn't used has data that was moved out of it.
        val hasLeftovers: Boolean = false
    )

    private val stateFile = privateDirectory / "data-folder.json"

    private var state = readState()


    /**
     * Whether the player chose the shared folder. It may not be the one in use, see [isUnavailable].
     */
    val isShared: Boolean
        get() = state.isShared

    /**
     * The folder in use since [resolve].
     */
    var current: Path = privateDirectory
        private set

    /**
     * Whether the shared folder was chosen but can't be used (e.g. access to the storage was taken away), so the game
     * runs in the private one, without its data.
     */
    var isUnavailable = false
        private set

    /**
     * Whether this start had to move the data and couldn't: it's still where it was.
     */
    var hasMoveFailed = false
        private set


    //region Start

    /**
     * Makes the change scheduled, if any, and finds the folder to use. Called once as the game starts, before anything
     * in the folder is open.
     *
     * @param hasAccess Whether the game has access to the shared storage.
     */
    fun resolve(hasAccess: Boolean): Path {
        val shared = sharedDirectory?.takeIf { hasAccess && canUse(it) }
        val change = state.change

        if (change != null) {
            hasMoveFailed = shared == null || !make(change, shared)
            if (hasMoveFailed) {
                trySave(state.copy(change = null))
            }
        }

        isUnavailable = state.isShared && shared == null
        current = if (state.isShared && shared != null) shared else privateDirectory
        return current
    }

    private fun make(change: Change, shared: Path): Boolean = try {
        if (change == Change.Move) {
            val (from, to) = if (state.isShared) shared to privateDirectory else privateDirectory to shared
            move(from, to)
            save(State(isShared = !state.isShared, hasLeftovers = true))
        } else {
            save(State(isShared = true, hasLeftovers = true))
        }
        true
    } catch (e: IOException) {
        Logger.e(TAG, "Failed to change the data's folder", e)
        false
    }

    // Copies what copyLibrary couldn't, as it changes while the game runs, and what changed since.
    private fun move(from: Path, to: Path) {
        // Last and at once: a folder with a database has all the data.
        val databases = to / DATABASES
        fileSystem.deleteRecursively(databases, mustExist = false)

        missingFiles(from, to).forEach { copy(it, from, to) }

        for (name in OTHERS) {
            fileSystem.deleteRecursively(to / name, mustExist = false)
            filesIn(from / name).forEach { copy(it, from, to) }
        }
        copySettings(from, to)

        val temporary = to / "$DATABASES.tmp"
        fileSystem.deleteRecursively(temporary, mustExist = false)
        fileSystem.createDirectories(temporary)
        for (file in filesIn(from / DATABASES)) {
            // SQLite's shared memory is made again from its log.
            if (!file.name.endsWith("-shm")) {
                fileSystem.copy(file, temporary / file.name)
            }
        }
        fileSystem.atomicMove(temporary, databases)
    }

    // Without the private ones, which the settings keep in a file of their own that isn't moved.
    private fun copySettings(from: Path, to: Path) {
        fileSystem.delete(to / SETTINGS, mustExist = false)
        if (!fileSystem.exists(from / SETTINGS)) {
            return
        }

        val settings = try {
            Json.parseToJsonElement(fileSystem.read(from / SETTINGS) { readUtf8() }).jsonObject
        } catch (e: IllegalArgumentException) {
            // The settings start over from a broken file too.
            Logger.e(TAG, "The settings can't be read", e)
            return
        }
        val kept = JsonObject(settings.filterKeys { it !in OsuSettings.privateNames })
        fileSystem.write(to / SETTINGS) { writeUtf8(Json.encodeToString(JsonObject.serializer(), kept)) }
    }

    // Whether the folder can be used, made if it isn't there.
    private fun canUse(shared: Path): Boolean = try {
        fileSystem.createDirectories(shared)
        // So that the gallery doesn't show the backgrounds.
        if (!fileSystem.exists(shared / NO_MEDIA)) {
            fileSystem.write(shared / NO_MEDIA) { }
        }
        true
    } catch (e: IOException) {
        Logger.e(TAG, "Can't use $shared", e)
        false
    }

    /**
     * Deletes the data left in the folder it was moved out of, once the game runs in the new one.
     */
    fun deleteLeftovers() {
        if (!state.hasLeftovers) {
            return
        }
        val old = (if (state.isShared) privateDirectory else sharedDirectory) ?: return
        if (old == current) {
            return
        }

        try {
            deleteData(old)
            save(state.copy(hasLeftovers = false))
        } catch (e: IOException) {
            // Tried again on the next start.
            Logger.e(TAG, "Failed to delete the data left in $old", e)
        }
    }

    //endregion


    //region Changes

    /**
     * Whether the shared folder exists, which Android tells from version 11 without access to the storage.
     */
    fun isSharedFolderPresent(): Boolean = sharedDirectory != null && try {
        fileSystem.metadataOrNull(sharedDirectory)?.isDirectory == true
    } catch (_: IOException) {
        false
    }

    /**
     * Whether the shared folder has the game's data, e.g. of an installation before this one. Needs access to it.
     */
    fun hasSharedData(): Boolean = sharedDirectory != null && fileSystem.exists(sharedDirectory / DATABASES / databaseName)

    /**
     * How many bytes the move to the other folder still needs there, null if they fit, leaving some free.
     */
    fun findMissingSpace(): Long? {
        val to = other ?: return null
        val others = (OTHERS + DATABASES + SETTINGS).flatMap { filesIn(current / it) }
        val needed = (missingFiles(current, to) + others).sumOf(::sizeOf) + RESERVED_SPACE
        val free = freeSpace(to) ?: return null
        return (needed - free).takeIf { it > 0 }
    }

    /**
     * Copies the library's files and the replays to the other folder, replacing the data it has, telling its progress
     * from 0 to 1. What was copied is deleted if it fails or is cancelled. Nothing can import nor delete files meanwhile.
     *
     * @throws IOException If a file couldn't be copied.
     */
    suspend fun copyLibrary(onProgress: (Float) -> Unit) {
        val to = other ?: throw IOException("There's no shared storage")
        var isDone = false

        try {
            // First: without it the folder's other files are nothing.
            fileSystem.deleteRecursively(to / DATABASES, mustExist = false)

            for (file in LIBRARY.flatMap { filesIn(to / it) }) {
                coroutineContext.ensureActive()
                if (!fileSystem.exists(current / file.relativeTo(to))) {
                    fileSystem.delete(file)
                }
            }

            val files = missingFiles(current, to)
            val total = files.sumOf(::sizeOf).coerceAtLeast(1L)
            var copied = 0L

            for (file in files) {
                coroutineContext.ensureActive()
                val size = sizeOf(file)
                copy(file, current, to)
                copied += size
                onProgress(copied.toFloat() / total)
            }
            isDone = true
        } finally {
            if (!isDone) {
                try {
                    deleteData(to)
                } catch (e: IOException) {
                    Logger.e(TAG, "Failed to delete what was copied to $to", e)
                }
            }
        }
    }

    /**
     * Has the next start use the other folder with the data of this one, which replaces the one it has.
     *
     * @throws IOException If it can't be remembered.
     */
    fun scheduleMove() = save(state.copy(change = Change.Move))

    /**
     * Has the next start use the shared folder with the data it already has. The private folder's is deleted.
     *
     * @throws IOException If it can't be remembered.
     */
    fun scheduleUse() = save(state.copy(change = Change.Use))

    /**
     * Goes back to the private folder, which the game runs in already, when the shared one [isUnavailable]. The shared
     * one's data is left there.
     *
     * @throws IOException If it can't be remembered.
     */
    fun giveUpShared() {
        check(isUnavailable) { "The shared folder is in use" }
        save(State())
        isUnavailable = false
    }

    //endregion


    // The folder that isn't in use.
    private val other: Path?
        get() = if (current == privateDirectory) sharedDirectory else privateDirectory

    // The library's files and replays that [to] doesn't have whole. Each one's content never changes.
    private fun missingFiles(from: Path, to: Path): List<Path> = LIBRARY.flatMap { filesIn(from / it) }.filter {
        fileSystem.metadataOrNull(to / it.relativeTo(from))?.size != sizeOf(it)
    }

    // The file or the files of the folder at path, none if there's nothing.
    private fun filesIn(path: Path): List<Path> {
        val metadata = fileSystem.metadataOrNull(path) ?: return emptyList()
        if (metadata.isRegularFile) {
            return listOf(path)
        }
        return fileSystem.listRecursively(path).filter { fileSystem.metadataOrNull(it)?.isRegularFile == true }.toList()
    }

    private fun sizeOf(file: Path) = fileSystem.metadataOrNull(file)?.size ?: 0L

    private fun copy(file: Path, from: Path, to: Path) {
        val target = to / file.relativeTo(from)
        target.parent?.let(fileSystem::createDirectories)
        fileSystem.copy(file, target)
    }

    // Deletes the game's data in a folder, and nothing else there: the private one has other files, the shared one may
    // have some of the player's.
    private fun deleteData(folder: Path) {
        // The database first, see move.
        for (name in listOf(DATABASES, "$DATABASES.tmp") + LIBRARY + OTHERS + SETTINGS) {
            fileSystem.deleteRecursively(folder / name, mustExist = false)
        }

        if (folder == sharedDirectory && fileSystem.listOrNull(folder)?.all { it.name == NO_MEDIA } == true) {
            fileSystem.deleteRecursively(folder)
        }
    }


    private fun readState(): State = try {
        if (fileSystem.exists(stateFile)) Json.decodeFromString(fileSystem.read(stateFile) { readUtf8() }) else State()
    } catch (e: IOException) {
        Logger.e(TAG, "Failed to read $stateFile", e)
        State()
    } catch (e: SerializationException) {
        Logger.e(TAG, "Failed to read $stateFile", e)
        State()
    }

    private fun save(newState: State) {
        val temporary = privateDirectory / "${stateFile.name}.tmp"
        fileSystem.createDirectories(privateDirectory)
        fileSystem.write(temporary) { writeUtf8(Json.encodeToString(State.serializer(), newState)) }
        fileSystem.atomicMove(temporary, stateFile)
        state = newState
    }

    private fun trySave(newState: State) = try {
        save(newState)
    } catch (e: IOException) {
        Logger.e(TAG, "Failed to save $stateFile", e)
    }


    companion object {
        private const val TAG = "DataFolder"

        /**
         * The free space a move leaves, in bytes.
         */
        const val RESERVED_SPACE = 256L * 1024 * 1024

        private const val DATABASES = "databases"
        private const val SETTINGS = "settings.json"
        private const val NO_MEDIA = ".nomedia"

        // What the game keeps in its data directory: each place that adds to it has to be here to be moved. The file
        // store and the replays, whose files never change, and the rest.
        private val LIBRARY = listOf("files", "replays")
        private val OTHERS = listOf("default-skin.json", "editor-recovery")
    }
}
