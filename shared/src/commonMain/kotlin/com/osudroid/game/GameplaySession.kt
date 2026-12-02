package com.osudroid.game

import kotlin.time.TimeSource
import com.osudroid.OsuGame
import com.osudroid.beatmaps.DifficultyCalculationManager
import com.osudroid.data.BeatmapInfo
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayLoader
import com.osudroid.game.loading.PlayRequest
import com.osudroid.BeatmapSelection
import com.osudroid.game.session.GameplayAttempt
import com.osudroid.game.session.GameplayScene
import com.osudroid.settings.OsuSettings
import com.osudroid.utils.runSafe
import com.reco1l.verktex.settings.Settings
import com.osudroid.multiplayer.Multiplayer
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.resources.Res
import com.osudroid.settings.GameFolders
import com.osudroid.ui.v2.GameLoaderScene
import com.osudroid.ui.v2.SkinSounds
import com.osudroid.ui.v2.multi.LobbyScene
import com.osudroid.utils.ModHashMap
import com.osudroid.utils.async
import com.osudroid.utils.stopAsync
import com.osudroid.utils.updateThread
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.input.Input
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitAll
import com.osudroid.game.objects.GameplayPools
import com.osudroid.ui.v2.SkinTextures
import ru.nsu.ccfit.zuev.osu.helper.MD5Calculator
import ru.nsu.ccfit.zuev.osu.online.OnlineFileOperator
import com.osudroid.ui.v2.results.Results
import ru.nsu.ccfit.zuev.skins.BeatmapSkinManager

/**
 * A play of one beatmap: its loading, its attempts, each a [GameplayAttempt] shown in a [GameplayScene], its retries,
 * its [results] and the replays watched from them. Created by whoever starts the play, with [start].
 */
class GameplaySession {

    /**
     * The results of this play.
     */
    val results: Results by lazy { Results(this) }

    /**
     * The attempt being played, or the last one played. Null before the first is loaded.
     */
    var attempt: GameplayAttempt? = null
        private set

    /**
     * The scene [attempt] is shown in.
     */
    var scene: GameplayScene? = null
        private set

    /**
     * Whether the attempt being loaded is ready to start: in multiplayer, once every player loaded it.
     */
    @Volatile
    var isReadyToStart = false

    /**
     * Whether the player failed the last attempt and kept playing, as in multiplayer: its score isn't submitted.
     */
    val hasFailed: Boolean
        get() = attempt?.hasFailed == true

    // What was asked last, which retrying asks again.
    private var request: PlayRequest? = null

    // The beatmap loaded for the last attempt, which the next reuses.
    private var loaded: LoadedPlay? = null

    // The pools of the attempts, which the next reuses while the skin is the same.
    private var pools: GameplayPools? = null

    private val loadingRequestId = AtomicInt(0)
    private var loadingPipeline: Job? = null
    private var gameLoadingJob: Job? = null
    private var timedDifficultyJob: Job? = null


    /**
     * Starts playing [request], with the loader in front of the game while it loads.
     */
    fun start(request: PlayRequest) {
        start(request.copy(mods = request.mods.deepCopy()), isRestart = false)
    }

    /**
     * Plays the last request again, as it was played: a replay is watched again.
     */
    fun retry() {
        start(request ?: return, isRestart = true)
    }

    /**
     * Watches the replay [replay] of [beatmap], played with [mods].
     */
    fun watchReplay(beatmap: BeatmapInfo, replay: String, mods: ModHashMap) {
        val request = request?.copy(beatmap = beatmap, mods = mods, replay = replay, isHUDEditor = false)
            ?: PlayRequest(beatmap, mods, replay)

        start(request.copy(mods = mods.deepCopy()), isRestart = false)
    }

    private fun start(request: PlayRequest, isRestart: Boolean) {
        isReadyToStart = false
        this.request = request

        val requestId = loadingRequestId.incrementAndFetch()

        Verktex.withTreeLock {
            // Retrying from the pause menu, the attempt paused is replaced rather than kept below the next one.
            if (scene != null && Verktex.scene === scene) {
                Verktex.popScene()
            }

            Verktex.pushScene(GameLoaderScene(this, request.beatmap, request.mods, isRestart))
        }

        SkinSounds.get("failsound").stop()

        // A play loading while another starts is stopped first.
        val previousGame = lastStartedGame?.takeIf { it !== this }
        lastStartedGame = this

        val stopping = cancelLoading(false)

        val pipeline = async {
            stopping.await()
            previousGame?.cancelLoading(false)?.await()
            DifficultyCalculationManager.stopCalculation().await()

            if (requestId != loadingRequestId.load()) {
                return@async
            }

            // Not a child of the pipeline (com.osudroid.utils.async, not CoroutineScope.async):
            // the pipeline completes once the loading has started, as before.
            gameLoadingJob = async {
                var succeeded = false
                var cancelled = false

                try {
                    if (requestId != loadingRequestId.load()) {
                        return@async
                    }

                    // Online replays are downloaded first, the attempt reads a file.
                    val replay = request.replay?.let { replay ->
                        if (replay.startsWith("https://")) downloadReplay(replay) ?: return@async else replay
                    }

                    if (requestId != loadingRequestId.load()) {
                        return@async
                    }

                    // Retrying watches the downloaded replay.
                    val loadingRequest = request.copy(replay = replay)
                    this@GameplaySession.request = loadingRequest

                    val previous = loaded
                    var mark = TimeSource.Monotonic.markNow()
                    val play = PlayLoader.load(loadingRequest, previous, this) { timedDifficultyJob = it } ?: return@async
                    Logger.i(TAG, "Loading: beatmap loaded in ${mark.elapsedNow()}")
                    loaded = play

                    // The attempt before, still shown below the loader when retrying from the pause menu.
                    attempt?.release()
                    scene?.dispose()

                    val attempt = GameplayAttempt(this@GameplaySession, play, loadingRequest)
                    val scene = GameplayScene(attempt)
                    this@GameplaySession.attempt = attempt
                    this@GameplaySession.scene = scene

                    mark = TimeSource.Monotonic.markNow()
                    succeeded = attempt.load(this, scene, isNewBeatmap = previous?.parsedBeatmap !== play.parsedBeatmap)
                    Logger.i(TAG, "Loading: attempt loaded in ${mark.elapsedNow()}")

                    if (succeeded && requestId == loadingRequestId.load()) {
                        onAttemptLoaded()
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) {
                        cancelled = true
                        throw e
                    }

                    Logger.e(TAG, "Failed to load gameplay", e)
                } finally {
                    if (requestId == loadingRequestId.load()) {
                        if (!succeeded && !cancelled) {
                            updateThread { quit() }
                        }

                        gameLoadingJob = null
                    }
                }
            }
        }

        loadingPipeline = pipeline

        pipeline.invokeOnCompletion {
            if (loadingPipeline === pipeline) {
                loadingPipeline = null
            }
        }
    }

    // The attempt is ready to start once it's loaded, or in multiplayer once every player loaded it.
    private fun onAttemptLoaded() {
        if (Multiplayer.isMultiplayer) {
            RoomAPI.notifyBeatmapLoaded()
        } else {
            isReadyToStart = true
        }
    }

    /**
     * Starts the attempt loaded, once the loader is done.
     *
     * @param beatmapOffset The offset of the beatmap set, in milliseconds, from its options.
     */
    fun startAttempt(beatmapOffset: Int) {
        val attempt = attempt ?: return
        attempt.start(beatmapOffset)

        // Historical moves are only worth their cost for the player's cursors.
        if (!attempt.isHUDEditorMode && !attempt.isReplaying && attempt.context.aimAutomation == null) {
            Input.dispatchHistoricalMoves = true
        }
    }

    /**
     * Stops loading this play. The returned [Deferred] completes once every loading job has stopped.
     */
    fun cancelLoading(): Deferred<Unit> {
        return cancelLoading(true)
    }

    private fun cancelLoading(invalidatePendingStart: Boolean): Deferred<Unit> {
        if (invalidatePendingStart) {
            loadingRequestId.incrementAndFetch()
        }

        val gameLoadingJob = this.gameLoadingJob
        val timedDifficultyJob = this.timedDifficultyJob
        val loadingPipeline = this.loadingPipeline

        this.gameLoadingJob = null
        this.timedDifficultyJob = null

        val jobCancellation = listOf(
            gameLoadingJob.stopAsync(),
            scene?.takeVideoLoadingJob().stopAsync(),
            timedDifficultyJob.stopAsync()
        )

        val stopped = CompletableDeferred<Unit>()

        async {
            jobCancellation.awaitAll()
            // Whether it completed, failed or was cancelled.
            loadingPipeline?.join()
            stopped.complete(Unit)
        }

        return stopped
    }

    /**
     * Called by [attempt] once it ended with its objects judged, its recording saved to [replayPath] (null when
     * nothing was recorded): its results are shown, or the HUD editor shown again.
     */
    internal fun onAttemptFinished(attempt: GameplayAttempt, replayPath: String?) {
        BeatmapSkinManager.setSkinEnabled(false)

        if (attempt.startedFromHUDEditor) {
            returnToPreviousScene()
        } else {
            val stat = attempt.stat
            val beatmapInfo = attempt.loaded.beatmapInfo

            if (attempt.isWatchingRecording) {
                // The replay watched, so it can be watched again.
                results.load(results.replayStat!!, null, OsuGame.music, attempt.replayPath, null, beatmapInfo)
            } else {
                if (Multiplayer.isConnected) {
                    Multiplayer.log("Match ended, moving to results scene.")
                    Multiplayer.roomScene!!.chat.show()

                    async { runSafe { RoomAPI.submitFinalScore(stat.toJson()) } }

                    Toasts.show("Loading room statistics...")
                }
                results.load(stat, beatmapInfo, OsuGame.music, replayPath, attempt.loaded.parsedBeatmap.md5, null)
            }
            OsuGame.music.volume = 0.2f
            replaceCurrentScene(results.scene!!)
        }

        // The next attempt loads the beatmap again.
        loaded = null
        pools = null

        // Resume difficulty calculation.
        DifficultyCalculationManager.calculateDifficulties()
        Input.dispatchHistoricalMoves = false

        scene?.dispose()
    }

    /**
     * The pools of the attempt being prepared: the last attempt's, unless the skin textures changed since.
     */
    internal fun obtainPools(): GameplayPools {
        val revision = SkinTextures.revision
        return pools?.takeIf { it.skinRevision == revision } ?: GameplayPools(revision).also { pools = it }
    }

    /**
     * Leaves the play, for the scene before it, or the multiplayer room.
     */
    fun quit() {
        if (lastStartedGame === this) {
            lastStartedGame = null
        }

        // Disable historical event processing for more efficient ACTION_MOVE reports.
        Input.dispatchHistoricalMoves = false

        val attempt = attempt
        val scene = scene

        BeatmapSkinManager.setSkinEnabled(false)
        pools = null
        attempt?.leave()
        scene?.leave()
        BeatmapSkinManager.getInstance().clearSkin()

        loaded = null

        if (attempt != null) {
            resumePreview(attempt)
        }

        // A replay isn't watched again by retrying once left.
        if (attempt?.isReplaying == true) {
            request = request?.copy(replay = null)
        }

        if (Multiplayer.isMultiplayer) {
            scene?.dispose()

            OsuGame.music.stop()

            val roomScene = Multiplayer.roomScene

            if (Multiplayer.isConnected && roomScene != null) {
                returnToPreviousScene()

                if (Verktex.scene !== roomScene) {
                    roomScene.show()
                }
            } else {
                replaceCurrentScene(LobbyScene())
            }

            return
        }

        SkinSounds.get("failsound").stop()
        returnToPreviousScene()
        scene?.dispose()

        // Resume difficulty calculation.
        DifficultyCalculationManager.calculateDifficulties()
    }

    // Plays the preview of the selected beatmap again as the play is left, from where the music was.
    private fun resumePreview(attempt: GameplayAttempt) {
        val selectedBeatmap = BeatmapSelection.beatmap

        if (selectedBeatmap != null && !Multiplayer.isMultiplayer && Settings[OsuSettings.PlayMusicPreview]) {
            OsuGame.music.resumePreviewAfterPlay(selectedBeatmap, attempt.elapsedTime * 1000)
        }
    }

    /**
     * Downloads the online replay at [url] into the cache, returning the file it was saved to, or `null` if it
     * couldn't be downloaded.
     */
    private suspend fun downloadReplay(url: String): String? {
        val path = GameFolders.cachePath + "/" + MD5Calculator.getStringMD5(url) + ".odr"
        Logger.i(TAG, "ReplayFile = $path")

        if (!OnlineFileOperator.downloadFile(url, path)) {
            Toasts.showLong(Res.string.replay_cantdownload)
            return null
        }

        return path
    }

    companion object {
        private const val TAG = "GameplaySession"

        // The play started last, whose loading a new play stops first. Quitting it clears it, otherwise
        // it's kept until the next play starts.
        @Volatile
        private var lastStartedGame: GameplaySession? = null

        internal fun replaceCurrentScene(newScene: Scene) {
            Verktex.withTreeLock {
                Verktex.popScene()
                Verktex.pushScene(newScene)
            }
        }

        internal fun returnToPreviousScene() {
            Verktex.withTreeLock {
                Verktex.popScene()
            }
        }
    }
}
