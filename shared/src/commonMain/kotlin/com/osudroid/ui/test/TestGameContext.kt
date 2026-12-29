package com.osudroid.ui.test

import com.osudroid.beatmaps.RankedStatus
import com.osudroid.OsuGame
import com.osudroid.BeatmapSelection
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.DatabaseManager
import com.osudroid.data.StoredBeatmapStatus
import com.reco1l.verktex.Platform
import com.reco1l.verktex.testing.UITestStage
import kotlin.time.Clock
import okio.Path.Companion.toPath
import com.osudroid.library.LibraryManager

/**
 * Sets up what the game would, for the scenes and components shown in the UI test browser, which
 * runs without the main activity (see [com.osudroid.OsuGame.isHeadless]).
 *
 * Everything is made up or kept in memory: the database is seeded with [TestData], whose beatmaps
 * are written to the cache folder so they can be played, songs are played by a [FakeMusicService]
 * (silently, the songs' files are empty) and multiplayer by the mock socket of debug builds. Nothing
 * goes online and no file of the game is changed, except the preferences, which are shared with the
 * game.
 */
object TestGameContext {

    /**
     * The music service every component sees as the game's.
     */
    lateinit var music: FakeMusicService
        private set


    /**
     * Must run before any component is built, some of them keep the music service they first see. The
     * platform sets up the toasts before. The database is an empty one kept in memory, so the game's
     * own is never touched.
     */
    suspend fun install() {

        DatabaseManager.openInMemory()
        seedDatabase()
        LibraryManager.loadLibrary()

        music = FakeMusicService()
        OsuGame.music = music

        // The scenes are shown logged out.
        OsuGame.online.session.logout()
    }

    /**
     * Restores the state the scenes share once a test is closed. Registered by [useGameContext].
     */
    fun reset() {
        OsuGame.multiplayer?.roomScene?.teardownSession()
        OsuGame.multiplayer?.leave()

        music.stop()
        BeatmapSelection.beatmap = null
        music.isGaming = false
    }


    private suspend fun seedDatabase() {
        val beatmapSets = TestData.beatmapSets()
        val beatmaps = beatmapSets.flatMap { it.beatmaps }

        writeBeatmapFiles(beatmaps)

        DatabaseManager.beatmapInfoTable.insertAll(beatmaps)
        // Every status, and one of a beatmap the mirrors don't know.
        DatabaseManager.beatmapStatusTable.upsertAll(beatmapSets.flatMapIndexed { index, set ->
            val status = RankedStatus.entries.getOrNull(index % (RankedStatus.entries.size + 1))
            set.beatmaps.map { beatmap ->
                // Every third set known has an update.
                val currentMD5 = if (status == null) null else if (index % 3 == 1) "updated" else beatmap.md5
                StoredBeatmapStatus(beatmap.md5, status?.value, currentMD5, Clock.System.now().toEpochMilliseconds())
            }
        })
        DatabaseManager.scoreInfoTable.insertScores(beatmaps.flatMap { TestData.scores(it) })
        TestData.modPresets().forEach { DatabaseManager.modPresetTable.insert(it) }
        DatabaseManager.beatmapCollectionsTable.insertCollection("Favourites")
    }

    // The files of the beatmaps, so they can be played: their .osu, an empty audio file and a background.
    private fun writeBeatmapFiles(beatmaps: List<BeatmapInfo>) {
        val fileSystem = Platform.fileSystem

        for (beatmap in beatmaps) {
            val directory = beatmap.setDirectory.toPath()
            fileSystem.createDirectories(directory)
            fileSystem.write(directory / beatmap.filename) { write(TestData.beatmapFile(beatmap)) }
            fileSystem.write(directory / TestData.AUDIO_FILENAME) {}
            fileSystem.write(directory / TestData.BACKGROUND_FILENAME) { write(TestData.backgroundFile(beatmap.title)) }
        }
    }
}

/**
 * Restores the shared state of the game when the test is closed.
 */
fun UITestStage.useGameContext() {
    onDispose { TestGameContext.reset() }
}
