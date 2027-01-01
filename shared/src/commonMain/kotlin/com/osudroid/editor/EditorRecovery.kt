package com.osudroid.editor

import com.osudroid.data.BeatmapInfo
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.library.LibraryManager
import com.osudroid.library.store.LibraryFiles
import com.osudroid.utils.LenientJson
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import kotlin.time.Clock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * Keeps what's edited and wasn't saved, for the game to offer it again if it's closed meanwhile, as Android does with what's
 * in the background. Each time the editor is opened is a [Session] with a folder of its own, deleted once the beatmap is
 * saved or the player leaves without saving it: those found as the game starts are what was lost.
 */
object EditorRecovery {

    /**
     * The folder of the sessions, `null` to keep nothing, as in the UI test browsers, whose beatmaps are made up.
     */
    var folder: Path? = null

    /**
     * What's needed to go on with a beatmap. [filename] is `null` for one the library doesn't have.
     */
    @Serializable
    internal class Record(
        val directory: String,
        val filename: String?,
        val name: String,
        val time: Double,
        val files: List<String>,
        val text: String
    )

    /**
     * A beatmap that wasn't saved.
     *
     * @property name How it's called, for the player to know it.
     */
    class Pending internal constructor(internal val session: Session, private val record: Record) {

        val name: String
            get() = record.name

        /**
         * Reads it again, with the files picked for it.
         *
         * @throws IOException If a file can't be read.
         * @throws IllegalArgumentException If it isn't a beatmap.
         */
        fun recover(cache: Path = Platform.storage.cacheDirectory): Recovered {
            val document = BeatmapDocument.decode(record.text)

            // Copies: the editor deletes its drafts, and the session goes on with its own.
            val drafts = cache / "recovered" / session.folder.name
            Platform.fileSystem.createDirectories(drafts)
            for (name in record.files) {
                val file = session.folder / name
                if (Platform.fileSystem.exists(file)) {
                    Platform.fileSystem.copy(file, drafts / name)
                    LibraryFiles.addDraftFile(record.directory, name, (drafts / name).toString())
                }
            }

            // It may have been deleted since: it's a new one then.
            val beatmap = record.filename?.let { LibraryManager.findBeatmap(record.directory, it) }
            return Recovered(
                beatmap = beatmap ?: BeatmapFiles.unsavedBeatmap(document, record.directory),
                document = document,
                savedDocument = beatmap?.let(BeatmapFiles::load),
                time = record.time,
                session = session
            )
        }

        suspend fun discard() = session.close()
    }

    /**
     * @property savedDocument The beatmap as the library has it, `null` for a new one.
     * @property time The time the editor was at, in milliseconds.
     */
    class Recovered(
        val beatmap: BeatmapInfo,
        val document: BeatmapDocument,
        val savedDocument: BeatmapDocument?,
        val time: Double,
        val session: Session
    )

    /**
     * What's kept while the editor is open.
     */
    class Session internal constructor(internal val folder: Path) {

        // A write at a time, in order.
        private val mutex = Mutex()
        private var isClosed = false

        /**
         * Keeps [document], that of the beatmap [filename] (`null` for a new one) of the set [directory], with the files
         * picked for it, unless it's as [savedDocument] is.
         */
        suspend fun write(document: BeatmapDocument, savedDocument: BeatmapDocument?, directory: String, filename: String?, time: Double) =
            mutex.withLock {
                if (isClosed) {
                    return@withLock
                }

                try {
                    val text = document.encode()
                    if (text == savedDocument?.encode()) delete()
                    else write(Record(directory, filename, nameOf(document), time, copyDrafts(document, directory), text))
                } catch (e: IOException) {
                    // It's tried again with the next change.
                    Logger.e(TAG, "Failed to keep what's edited", e)
                }
            }

        /**
         * Deletes what's kept, and keeps nothing else.
         */
        suspend fun close() = mutex.withLock {
            isClosed = true
            try {
                delete()
            } catch (e: IOException) {
                Logger.e(TAG, "Failed to delete $folder", e)
            }
        }

        private fun delete() = Platform.fileSystem.deleteRecursively(folder, mustExist = false)

        private fun write(record: Record) {
            val fileSystem = Platform.fileSystem
            fileSystem.createDirectories(folder)

            // Replaced at once: closed in the middle of it, the last one is still there.
            val temporary = folder / "$RECORD.tmp"
            fileSystem.write(temporary) { writeUtf8(LenientJson.encodeToString(Record.serializer(), record)) }
            fileSystem.atomicMove(temporary, folder / RECORD)
        }

        // The files picked are in the cache, which the system may clear.
        private fun copyDrafts(document: BeatmapDocument, directory: String): List<String> {
            val fileSystem = Platform.fileSystem

            return listOfNotNull(document.audioFilename, document.backgroundFilename).filter { name ->
                val draft = LibraryFiles.draftFile(directory, name)?.toPath() ?: return@filter false
                val copy = folder / name

                if (!fileSystem.exists(copy)) {
                    fileSystem.createDirectories(folder)
                    val temporary = folder / "file.tmp"
                    fileSystem.copy(draft, temporary)
                    fileSystem.atomicMove(temporary, copy)
                }
                true
            }
        }
    }


    /**
     * A session for the editor being opened, `null` if nothing is kept.
     */
    fun newSession(): Session? = folder?.let { root ->
        val id = Clock.System.now().toEpochMilliseconds()
        Session(generateSequence(id) { it + 1 }.map { root / it.toString() }.first { !Platform.fileSystem.exists(it) })
    }

    /**
     * The beatmaps that weren't saved, the last one edited first. It's only asked as the game starts, when none is open.
     */
    suspend fun findPending(): List<Pending> {
        val sessions = folder?.let { Platform.fileSystem.listOrNull(it) }.orEmpty().sortedByDescending { it.name }

        return sessions.mapNotNull { path ->
            val session = Session(path)
            try {
                Pending(session, LenientJson.decodeFromString(Record.serializer(), Platform.fileSystem.read(path / RECORD) { readUtf8() }))
            } catch (e: IOException) {
                // Closed before it was first written.
                Logger.w(TAG, "Nothing to recover in $path: ${e.message}")
                session.close()
                null
            } catch (e: IllegalArgumentException) {
                Logger.e(TAG, "Failed to read what's in $path", e)
                null
            }
        }
    }

    private fun nameOf(document: BeatmapDocument): String {
        fun metadata(key: String) = document[DocumentSection.METADATA, key].orEmpty()
        return "${metadata("Artist")} - ${metadata("Title")} [${metadata("Version")}]"
    }

    private const val TAG = "EditorRecovery"
    private const val RECORD = "beatmap.json"
}
