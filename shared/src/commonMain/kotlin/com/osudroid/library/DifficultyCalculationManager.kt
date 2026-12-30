package com.osudroid.library

import kotlinx.coroutines.cancelAndJoin
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.Platform
import com.reco1l.verktex.settings.Settings
import com.osudroid.settings.OsuSettings
import com.osudroid.notifications.Notification
import com.osudroid.notifications.Notifications
import com.osudroid.resources.Res
import com.osudroid.ui.scenes.songselect.SongSelect

import com.reco1l.verktex.Logger
import com.osudroid.beatmaps.Beatmap
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.DatabaseManager
import com.osudroid.beatmaps.parser.BeatmapParser
import com.osudroid.difficulty.calculator.DroidDifficultyCalculator
import com.osudroid.difficulty.calculator.StandardDifficultyCalculator
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.jvm.JvmStatic
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max
import com.osudroid.OsuGame

/**
 * Calculates the star ratings the library keeps. A beatmap's are calculated as it's imported
 * ([calculateStarRatings], from [com.osudroid.library.store.StoreImporter]); [calculateDifficulties] calculates in the
 * background those the library lacks, e.g. once a new version of the calculators reset them.
 */
object DifficultyCalculationManager {

    /**
     * How many beatmaps are calculated, and beatmap sets imported, at a time: half of the processors, the rest is the
     * game's.
     */
    internal val parallelism = ceil(Platform.processorCount / 2f).toInt().coerceAtLeast(1)

    /**
     * What imports and calculates beatmaps in the background, on [parallelism] threads in all.
     */
    internal val dispatcher = Dispatchers.Default.limitedParallelism(parallelism)

    private val droidCalculator = DroidDifficultyCalculator()
    private val standardCalculator = StandardDifficultyCalculator()


    private var job: Job? = null

    private var notification: Notification? = null


    /**
     * Stops the running calculation, then resets the star ratings calculated by older versions of the
     * calculators.
     */
    suspend fun checkForOutdatedStarRatings() {
        stopCalculation()
        resetOutdatedStarRatings()
    }

    private suspend fun resetOutdatedStarRatings() {
        if (Settings[OsuSettings.DroidStarRatingVersion] < DroidDifficultyCalculator.VERSION) {
            DatabaseManager.beatmapInfoTable.resetDroidStarRatings()
            Settings[OsuSettings.DroidStarRatingVersion] = DroidDifficultyCalculator.VERSION
        }

        if (Settings[OsuSettings.StandardStarRatingVersion] < StandardDifficultyCalculator.VERSION) {
            DatabaseManager.beatmapInfoTable.resetStandardStarRatings()
            Settings[OsuSettings.StandardStarRatingVersion] = StandardDifficultyCalculator.VERSION
        }
    }


    /**
     * Calculates the star ratings [beatmapInfo] lacks from its [beatmap], parsed with its hit objects.
     */
    internal fun calculateStarRatings(beatmapInfo: BeatmapInfo, beatmap: Beatmap, scope: CoroutineScope) {
        if (beatmapInfo.droidStarRating == null) {
            beatmapInfo.droidStarRating = droidCalculator.calculate(beatmap, scope = scope).starRating.toFloat()
        }

        if (beatmapInfo.standardStarRating == null) {
            beatmapInfo.standardStarRating = standardCalculator.calculate(beatmap, scope = scope).starRating.toFloat()
        }
    }

    /**
     * Calculates the star ratings the library lacks in the background, unless they already are being calculated.
     */
    @JvmStatic
    fun calculateDifficulties() {
        if (job?.isActive == true) {
            return
        }

        val totalBeatmaps = LibraryManager.getLibrary().sumOf { it.beatmaps.size }
        val pendingBeatmaps = LibraryManager.getLibrary().flatMap { set -> set.beatmaps.filter { it.needsDifficultyCalculation } }

        if (pendingBeatmaps.isEmpty()) {
            return
        }

        notification = Notifications.startTask(
            title = Res.string.notification_difficulty_title,
            text = Res.string.notification_difficulty_text,
            isIndeterminate = true,
            // Only listed while it runs, the menu's bell spinning.
            showPreview = false
        )

        job = OsuGame.scope.launch {
            val calculated = AtomicInt(totalBeatmaps - pendingBeatmaps.size)

            // Each chunk is a child of this job, so stopping the job stops them.
            pendingBeatmaps.chunked(max(pendingBeatmaps.size / parallelism, 1)).map { chunk ->
                ensureActive()

                launch(dispatcher) {

                    // .indices to avoid creating an iterator.
                    for (i in chunk.indices) {
                        ensureActive()

                        val beatmapInfo = chunk[i]

                        try {
                            // The beatmap may already be calculated when the player selects the beatmap in song select.
                            if (beatmapInfo.needsDifficultyCalculation) {
                                val startTime = TimeSource.Monotonic.markNow()

                                val beatmap = BeatmapParser(beatmapInfo.path, this, beatmapInfo.md5).parse(true)

                                beatmapInfo.apply(beatmap, this)

                                calculateStarRatings(beatmapInfo, beatmap, this)

                                DatabaseManager.beatmapInfoTable.update(beatmapInfo)

                                if (Platform.application.isDebug) {
                                    Logger.i(
                                        "DifficultyCalculation",
                                        "Calculated difficulty for ${beatmapInfo.path}, took ${startTime.elapsedNow().inWholeMilliseconds}ms."
                                    )
                                }
                            }

                            val done = calculated.incrementAndFetch()
                            notification?.apply {
                                isIndeterminate = false
                                progress = done.toFloat() / totalBeatmaps
                                text = Res.string.notification_difficulty_progress.format(done * 100 / totalBeatmaps)
                            }

                        } catch (e: Exception) {
                            if (e is CancellationException) {
                                throw e
                            }

                            Logger.e(
                                "DifficultyCalculation",
                                "Error while calculating difficulty.",
                                e
                            )
                        }

                    }
                }
            }.joinAll()

            // Nothing to tell once it ends: it goes away.
            notification?.dismiss()
            notification = null

            // Song select shows the new star ratings, the next one loads them anyway.
            (Verktex.scene as? SongSelect)?.loadBeatmaps()

            job = null
        }
    }


    /**
     * Stops the running calculation, returning once it has stopped, at once if there's none.
     */
    suspend fun stopCalculation() {
        job?.cancelAndJoin()
        job = null
        // Stopped before it ended: it starts again later, there's nothing to tell.
        notification?.dismiss()
        notification = null
    }
}
