package com.osudroid.library

import com.osudroid.OsuGame
import com.osudroid.audio.MusicService

import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetInfo
import com.osudroid.data.DatabaseManager
import com.osudroid.library.store.LibraryFiles
import com.osudroid.library.store.StoreImporter
import com.osudroid.ui.scenes.mainmenu.MainScene
import com.reco1l.verktex.Verktex
import kotlin.concurrent.Volatile
import kotlin.jvm.JvmStatic
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object LibraryManager : MusicService.Playlist {


    // Replaced, never changed: it's read from any thread while imports add to it.
    @Volatile
    private var library: List<BeatmapSetInfo> = emptyList()

    // Held while the library is replaced, so that a set added as it loads isn't lost.
    private val libraryMutex = Mutex()

    private var currentIndex = 0


    /**
     * Loads the library from the database, then calculates the difficulties it lacks.
     */
    suspend fun loadLibrary() {
        if (loadFromDatabase()) {
            DifficultyCalculationManager.calculateDifficulties()
        }
    }

    /**
     * Loads the library from the database alone, as the game starts: what's to import is imported
     * afterwards, in the background (see [com.osudroid.library.LibraryImport.refresh]).
     *
     * @return Whether its difficulties are to be calculated, false headless.
     */
    suspend fun loadFromDatabase(): Boolean {
        libraryMutex.withLock {
            currentIndex = 0
            library = DatabaseManager.beatmapInfoTable.getBeatmapSetList()
        }

        // Without the main activity the library is whatever is in the (in-memory) database, there
        // are no difficulties to calculate.
        return !OsuGame.isHeadless
    }

    /**
     * Adds [beatmapSet], just imported, replacing the one of its directory: it can be played from then on, while
     * the import it's part of goes on. Song select shows it on its own, and the menu plays it if it's the first.
     */
    internal suspend fun addBeatmapSet(beatmapSet: BeatmapSetInfo) {
        val isFirst = libraryMutex.withLock {
            val current = library
            val index = current.indexOfFirst { it.directory == beatmapSet.directory }

            library = if (index < 0) current + beatmapSet else current.toMutableList().also { it[index] = beatmapSet }
            current.isEmpty()
        }

        if (isFirst && Verktex.isInitialized) {
            Verktex.scheduleOnUpdate { (Verktex.scene as? MainScene)?.onLibraryChanged() }
        }
    }

    /**
     * Forgets the beatmaps the database has and parses them again from the file store.
     */
    suspend fun clearDatabase() {
        DatabaseManager.beatmapInfoTable.deleteAll()
        StoreImporter.rescanBeatmapSets()
        loadLibrary()
        currentIndex = 0
    }

    /**
     * Deletes a beatmap set from the library. Its files leave the file store unless another set or
     * skin uses them.
     */
    suspend fun deleteBeatmapSet(beatmapSet: BeatmapSetInfo) {
        // Its beatmaps too, which the UI test browsers have without files in the store.
        DatabaseManager.storedFilesTable.deleteBeatmapSet(beatmapSet.directory)
        LibraryFiles.setBeatmapSetFiles(beatmapSet.directory, null)
        BeatmapCache.invalidate(beatmapSet)
        loadLibrary()
        LibraryImport.cleanUpStore()
    }

    /**
     * Deletes a beatmap from its set, or the whole set when it's its only one. Its scores are kept, as a deleted
     * set's are.
     */
    suspend fun deleteBeatmap(beatmap: BeatmapInfo) {
        if (!StoreImporter.removeBeatmap(beatmap)) {
            library.find { it.directory == beatmap.setDirectory }?.let { deleteBeatmapSet(it) }
            return
        }
        BeatmapCache.invalidate(beatmap)
        LibraryImport.cleanUpStore()
    }


    @JvmStatic
    fun getLibrary(): List<BeatmapSetInfo> {
        return library
    }

    @JvmStatic
    fun shuffleLibrary() {
        library = library.shuffled()
        currentIndex = 0
    }

    @JvmStatic
    fun getSizeOfBeatmaps(): Int {
        return library.size
    }


    @JvmStatic
    fun getCurrentBeatmapSet(): BeatmapSetInfo {
        return library[currentIndex]
    }

    @JvmStatic
    fun selectNextBeatmapSet(): BeatmapSetInfo? {

        if (library.isEmpty()) {
            currentIndex = 0
            return null
        }

        currentIndex = ++currentIndex % library.size
        return library[currentIndex]
    }

    @JvmStatic
    fun selectPreviousBeatmapSet(): BeatmapSetInfo? {

        if (library.isEmpty()) {
            currentIndex = 0
            return null
        }

        currentIndex = if (currentIndex == 0) library.size - 1 else --currentIndex
        return library[currentIndex]
    }

    override fun nextBeatmapSet() = selectNextBeatmapSet()

    override fun previousBeatmapSet() = selectPreviousBeatmapSet()


    @JvmStatic
    fun findBeatmapSetIndex(info: BeatmapInfo) {

        for (i in library.indices) {

            if (library[i].directory == info.setDirectory) {
                currentIndex = i
                return
            }
        }

        currentIndex = 0
    }


    /**
     * The beatmap of the file [filename] of the library's set [directory], `null` if it has none.
     */
    fun findBeatmap(directory: String, filename: String): BeatmapInfo? =
        library.find { it.directory == directory }?.beatmaps?.find { it.filename == filename }

    @JvmStatic
    fun findBeatmapByMD5(md5: String?): BeatmapInfo? {

        if (md5 == null) {
            return null
        }

        for (i in library.size - 1 downTo 0) {
            val beatmaps = library[i].beatmaps

            for (j in beatmaps.size - 1 downTo 0) {
                val beatmap = beatmaps[j]

                if (md5 == beatmap.md5) {
                    return beatmap
                }
            }
        }

        return null
    }
}
