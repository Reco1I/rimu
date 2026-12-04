package com.osudroid.library

import com.osudroid.OsuGame
import com.osudroid.audio.MusicService

import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetInfo
import com.osudroid.data.DatabaseManager
import com.osudroid.library.store.LibraryFiles
import com.osudroid.library.store.StoreImporter
import kotlin.jvm.JvmStatic

object LibraryManager : MusicService.Playlist {


    private var library: MutableList<BeatmapSetInfo> = ArrayList()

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
        currentIndex = 0
        library = DatabaseManager.beatmapInfoTable.getBeatmapSetList().toMutableList()

        // Without the main activity the library is whatever is in the (in-memory) database, there
        // are no difficulties to calculate.
        return !OsuGame.isHeadless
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
        StoreImporter.cleanup()
    }


    @JvmStatic
    fun getLibrary(): List<BeatmapSetInfo> {
        return library
    }

    @JvmStatic
    fun shuffleLibrary() {
        library.shuffle()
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
