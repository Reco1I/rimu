package com.osudroid.library

import com.osudroid.OsuGame

import com.osudroid.notifications.Notification
import com.osudroid.notifications.Notifications
import com.osudroid.resources.Res
import com.osudroid.library.store.ImportSource
import com.osudroid.library.store.LibraryFiles
import com.osudroid.library.store.StoreImporter
import com.osudroid.skinning.Skin
import com.osudroid.skinning.SkinSounds
import com.osudroid.skinning.SkinTextures
import com.osudroid.skinning.Skins
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.scenes.mainmenu.MainScene
import com.reco1l.verktex.settings.Settings
import com.osudroid.ui.scenes.songselect.SongSelect
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlin.jvm.JvmOverloads
import kotlin.jvm.JvmStatic
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import com.reco1l.verktex.io.openZipArchive
import kotlinx.coroutines.launch

/**
 * Imports beatmap set (`.osz`) and skin (`.osk`) archives into the file store ([StoreImporter]),
 * each named as the archive: only the files the game reads are kept, see
 * [com.osudroid.library.store.ImportFilter].
 *
 * Archives are the file the game was opened with, the files the player picks or a download; an
 * import never deletes them, whoever made a copy of one deletes it. osu!droid's folder is only imported when the player asks to
 * ([OsuDroidImport]). An archive that isn't valid is renamed to `<name>.badzip`, and one that fails
 * to import to `<name>.bad<extension>`, so they aren't tried again.
 *
 * The library is kept up to date in the background ([refresh]), one refresh or import at a time,
 * telling its progress through [Notifications]. An import takes several files at once ([importEach]),
 * calculating the difficulty of each beatmap, and each beatmap set can be played as soon as it's
 * imported. It pauses while the game is played.
 */
object LibraryImport {

    private const val TAG = "LibraryImport"

    // A set downloaded without its video is the set with it.
    private val NO_VIDEO_SUFFIX = Regex(" \\[no video]$", RegexOption.IGNORE_CASE)

    private val fileSystem: FileSystem
        get() = Platform.fileSystem

    // One refresh or import at a time, in the order they were asked for.
    private val mutex = Mutex()

    private val jobsLock = SynchronizedObject()

    // The refreshes running or waiting for the mutex.
    private val jobs = mutableSetOf<Job>()

    // A refresh of the whole library waiting for the mutex, which another one asked for joins.
    private var queuedRefresh: Job? = null

    // The outdated star ratings are reset by the first refresh, before the difficulties are calculated.
    @Volatile
    private var hasCheckedStarRatings = false

    // osu!droid's folder is looked at once, after the first refresh.
    @Volatile
    private var hasCheckedOsuDroid = false


    /**
     * Brings the library up to date in the background: imports [openedFile] (a beatmap set or skin
     * archive the game was opened with) if there's one, loads the library and calculates the difficulties it lacks. The first
     * one then tells whether osu!droid's folder has anything to import ([OsuDroidImport]).
     *
     * Refreshes run one after the other; one asked for while another of the whole library is
     * still waiting to run is that one.
     */
    @JvmStatic
    @JvmOverloads
    fun refresh(openedFile: String? = null): Job = synchronized(jobsLock) {
        if (openedFile == null) {
            queuedRefresh?.let { if (it.isActive) return it }
        }

        // The job waits for the lock to run, so it sees itself queued.
        val job = OsuGame.scope.launch {
            mutex.withLock {
                val self = currentCoroutineContext()[Job]
                synchronized(jobsLock) {
                    if (queuedRefresh === self) {
                        queuedRefresh = null
                    }
                }
                runRefresh(listOfNotNull(openedFile?.toPath()))
            }

            // The setup guide offers osu!droid's beatmaps and skins itself the first time.
            if (!hasCheckedOsuDroid) {
                hasCheckedOsuDroid = true
                if (Settings[OsuSettings.SetupGuideShown]) {
                    OsuDroidImport.notifyIfPending()
                }
            }
        }

        track(job, isRefresh = openedFile == null)
    }

    /**
     * Imports the beatmap set (`.osz`) and skin (`.osk`) archives [files] in the background, as a
     * refresh does with the file the game was opened with, e.g. the ones the player picked. Other
     * files are skipped.
     *
     * @param deleteAfter Whether the files are deleted once imported, when they're copies.
     */
    @JvmStatic
    fun importFiles(files: List<Path>, deleteAfter: Boolean = false): Job = synchronized(jobsLock) {
        val job = OsuGame.scope.launch {
            try {
                mutex.withLock { runRefresh(files) }
            } finally {
                if (deleteAfter) {
                    files.forEach { deleteSafely(it) }
                }
            }
        }
        track(job, isRefresh = false)
    }

    /**
     * Runs [block] in the background once no refresh or import runs, as one of them: [awaitIdle]
     * waits for it too.
     */
    internal fun runExclusively(block: suspend () -> Unit): Job = synchronized(jobsLock) {
        track(OsuGame.scope.launch { mutex.withLock { block() } }, isRefresh = false)
    }

    // Under jobsLock.
    private fun track(job: Job, isRefresh: Boolean): Job {
        jobs += job
        if (isRefresh) {
            queuedRefresh = job
        }
        job.invokeOnCompletion { synchronized(jobsLock) { jobs -= job } }
        return job
    }

    /**
     * Waits for the refreshes running or waiting to run, e.g. to find a beatmap the game was
     * started with.
     */
    suspend fun awaitIdle() {
        while (true) {
            val running = synchronized(jobsLock) { jobs.toList() }
            if (running.isEmpty()) {
                return
            }
            running.joinAll()
        }
    }

    /**
     * Waits for the library to have a beatmap to play, or for the refreshes running to end without any.
     */
    suspend fun awaitBeatmaps() {
        while (LibraryManager.getLibrary().isEmpty() && isRefreshing) {
            delay(50.milliseconds)
        }
    }

    /**
     * Deletes the files of the store nothing uses anymore, once no import runs: the files of a set being
     * imported aren't used by any yet. It returns at once if one does.
     */
    internal suspend fun cleanUpStore() {
        if (!mutex.tryLock()) {
            runExclusively { StoreImporter.cleanup() }
            return
        }

        try {
            StoreImporter.cleanup()
        } finally {
            mutex.unlock()
        }
    }

    /**
     * Whether a refresh runs or waits to run.
     */
    val isRefreshing: Boolean
        get() = synchronized(jobsLock) { jobs.isNotEmpty() }

    /**
     * Imports a beatmap set downloaded to [file], once no refresh runs, and adds it to the
     * library.
     *
     * @param replacedDirectory The set of the library it's a new version of, whose place it takes: what
     * the player set for that one (favorite, collections, offset) stays. As any other set when null.
     * @return Its name in the library, `null` if it couldn't be imported.
     */
    suspend fun importDownloaded(file: Path, replacedDirectory: String? = null): String? = mutex.withLock {
        val directory = if (replacedDirectory != null) {
            // It'd write the difficulties of the old beatmaps over the new ones. Loading the library starts it again.
            DifficultyCalculationManager.stopCalculation()
            importBeatmapSet(file, replacedDirectory)
        } else {
            importBeatmapSet(file)
        } ?: return null

        LibraryManager.loadLibrary()
        notifyLibraryChanged()
        directory
    }


    // Imports the archives of [files] (none for a refresh of the library alone), then shows what's new.
    private suspend fun runRefresh(files: List<Path>) {
        // Archives take a while to import: listed in the notification center while they do,
        // without popping up, and told at once when they're all imported.
        var notification: Notification? = null

        fun report(text: CharSequence, done: Int, total: Int) {
            val progress = if (total > 0) done.toFloat() / total else 0f
            val current = notification

            if (current == null) {
                notification = Notifications.startTask(Res.string.notification_library_title, text, isIndeterminate = false, showPreview = false).also {
                    it.progress = progress
                }
            } else {
                current.text = text
                current.progress = progress
            }
        }

        val importedSkins = ArrayList<String>()
        val importedSets = ArrayList<String>()

        try {
            // Before anything is imported, whose star ratings are up to date.
            if (!hasCheckedStarRatings) {
                hasCheckedStarRatings = true
                DifficultyCalculationManager.checkForOutdatedStarRatings()
            }

            importArchives(files.filter { it.extension == "osk" },
                onProgress = { done, total -> report(Res.string.notification_importing_skins.format(done, total), done, total) },
                import = { importSkin(it) }
            ).let { importedSkins += it }

            importArchives(files.filter { it.extension == "osz" },
                onProgress = { done, total -> report(Res.string.notification_importing_beatmaps.format(done, total), done, total) },
                import = { importBeatmapSet(it) }
            ).let { importedSets += it }

            notification?.dismiss()
            notification = null

            onImported(importedSets, importedSkins)

            // What sets and skins replaced or deleted left behind.
            StoreImporter.cleanup()
        } catch (e: CancellationException) {
            notification?.dismiss()
            throw e
        } catch (e: Exception) {
            Logger.e(TAG, "Failed to refresh the library", e)
            notification?.dismiss()
            Notifications.post(Res.string.notification_library_title, Res.string.message_error.format(e.message ?: e::class.simpleName), isError = true)
        }
    }

    /**
     * Shows what was imported: the library and the skins are loaded again, the skin in use too if
     * it was replaced, and one notification tells of it all.
     */
    internal suspend fun onImported(sets: List<String>, skins: List<String>) {
        if (skins.isNotEmpty()) {
            Skins.load()

            if (Skins.current in skins) {
                LibraryFiles.setSkinFiles(Skins.current, null)
                Skin.load()
                SkinSounds.onSkinChanged()
                Verktex.withTreeLock { SkinTextures.onSkinChanged() }
            }
        }

        LibraryManager.loadLibrary()
        notifyLibraryChanged()
        notifyImported(sets, skins)
    }

    // Imports each archive, telling the progress, returning the names of what was imported.
    private suspend fun importArchives(archives: List<Path>, onProgress: (done: Int, total: Int) -> Unit, import: suspend (Path) -> String?): List<String> {
        if (archives.isEmpty()) {
            return emptyList()
        }

        return importEach(archives, { onProgress(it, archives.size) }, import).filterNotNull()
    }

    /**
     * Calls [import] with each of [items], several at a time, telling how many are done. None starts while the
     * game is played, which it would slow down.
     *
     * @return What each one returned, in the order of [items].
     */
    internal suspend fun <T, R> importEach(items: List<T>, onProgress: (done: Int) -> Unit, import: suspend (T) -> R): List<R> = coroutineScope {
        val permits = Semaphore(DifficultyCalculationManager.parallelism)
        val progressMutex = Mutex()
        var done = 0

        onProgress(0)

        items.map { item ->
            async(DifficultyCalculationManager.dispatcher) {
                permits.withPermit {
                    while (OsuGame.isPlaying) {
                        delay(500.milliseconds)
                    }
                    import(item).also { progressMutex.withLock { onProgress(++done) } }
                }
            }
        }.awaitAll()
    }

    // One notification for what a refresh imported, naming it if it's a single beatmap set or skin. Tapping a single
    // set's opens it in song select.
    private fun notifyImported(sets: List<String>, skins: List<String>) {
        val title = Res.string.notification_library_title

        when {
            sets.isEmpty() && skins.isEmpty() -> return
            sets.size == 1 && skins.isEmpty() -> Notifications.post(Res.string.notification_beatmap_set_imported, sets[0], onTap = { SongSelect.open(sets[0]) })
            sets.isEmpty() && skins.size == 1 -> Notifications.post(Res.string.notification_skin_imported, skins[0])
            skins.isEmpty() -> Notifications.post(title, Res.string.notification_beatmap_sets_imported.format(sets.size))
            sets.isEmpty() -> Notifications.post(title, Res.string.notification_skins_imported.format(skins.size))
            else -> Notifications.post(title, Res.string.notification_beatmap_sets_and_skins_imported.format(sets.size, skins.size))
        }
    }

    // Song select and the menu show the library again.
    private fun notifyLibraryChanged() {
        if (!Verktex.isInitialized) {
            return
        }

        Verktex.scheduleOnUpdate {
            when (val scene = Verktex.scene) {
                is SongSelect -> scene.loadBeatmaps()
                is MainScene -> scene.onLibraryChanged()
            }

            // The room's beatmap may be one that was just imported.
            val room = OsuGame.multiplayer?.room
            if (OsuGame.multiplayer?.isConnected == true && room != null) {
                OsuGame.multiplayer?.roomScene?.onRoomBeatmapChange(room.beatmap)
            }
        }
    }


    /**
     * Imports the beatmap set [archive] into the file store as [name], keeping the archive.
     *
     * @return Its name in the library, `null` if it couldn't be imported.
     */
    @JvmStatic
    suspend fun importBeatmapSet(archive: Path, name: String = beatmapSetName(archive.name.substringBeforeLast('.'))): String? {
        return importArchive(archive) { StoreImporter.importBeatmapSet(it, name) }
    }

    /**
     * Imports the skin [archive] into the file store, keeping the archive.
     *
     * @return Its name, `null` if it couldn't be imported.
     */
    @JvmStatic
    suspend fun importSkin(archive: Path): String? {
        return importArchive(archive) { StoreImporter.importSkin(it, archive.name.substringBeforeLast('.')) }
    }

    /**
     * The name of a beatmap set imported from [name], a folder's or an archive's: a set without its
     * video is the set with it.
     */
    internal fun beatmapSetName(name: String) = name.replace(NO_VIDEO_SUFFIX, "")

    // Imports the zip archive with [import], telling and renaming it when it fails.
    private suspend fun importArchive(archive: Path, import: suspend (ImportSource) -> String?): String? {
        val source = try {
            ImportSource.zip(archive)
        } catch (e: IOException) {
            Notifications.post(Res.string.notification_import_failed_title, Res.string.notification_import_invalid.format(archive.name), isError = true)
            Logger.e(TAG, "${archive.name} isn't a valid archive", e)
            renameSafely(archive, archive.name + ".badzip")
            return null
        }

        val imported = try {
            import(source)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(TAG, "Failed to import ${archive.name}", e)
            null
        }

        if (imported == null) {
            Notifications.post(Res.string.notification_import_failed_title, Res.string.notification_import_extract_failed.format(archive.name), isError = true)
            renameSafely(archive, archive.name.substringBeforeLast('.') + ".bad" + archive.extension)
        }

        return imported
    }

    /**
     * The archives of [folder] with the [extension] (lowercase), which open as zip files.
     */
    internal fun findArchives(folder: Path, extension: String): List<Path> {
        val files = fileSystem.listOrNull(folder) ?: return emptyList()

        return files.filter { file ->
            file.extension == extension &&
                fileSystem.metadataOrNull(file)?.isRegularFile == true &&
                runCatching { fileSystem.openZipArchive(file) }.isSuccess
        }
    }

    private fun deleteSafely(file: Path) = try {
        fileSystem.delete(file, mustExist = false)
    } catch (e: IOException) {
        Logger.e(TAG, "Failed to delete $file", e)
    }

    private fun renameSafely(file: Path, name: String) = try {
        fileSystem.atomicMove(file, file.parent?.div(name) ?: name.toPath())
    } catch (e: IOException) {
        Logger.e(TAG, "Failed to rename $file", e)
    }

    internal val Path.extension
        get() = name.substringAfterLast('.', "").lowercase()
}
