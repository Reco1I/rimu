package com.osudroid.game.play

import kotlinx.coroutines.cancelChildren
import kotlin.time.TimeSource
import com.osudroid.OsuGame
import com.osudroid.library.DifficultyCalculationManager
import com.osudroid.data.BeatmapInfo
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayLoader
import com.osudroid.game.loading.PlayRequest
import com.osudroid.mods.hooks.IModCreatesReplay
import com.osudroid.resources.Res
import com.osudroid.settings.GameFolders
import com.osudroid.skinning.SkinSounds
import com.osudroid.ui.scenes.multi.LobbyScene
import com.osudroid.utils.ModHashMap
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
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
import com.osudroid.game.objects.GameplayPools
import com.osudroid.skinning.SkinTextures
import com.osudroid.utils.MD5Calculator
import com.osudroid.online.downloadTo
import com.osudroid.online.httpClient
import okio.Path.Companion.toPath
import com.osudroid.ui.scenes.results.ResultsScene
import com.osudroid.scoring.ScoreInfo
import com.osudroid.skinning.BeatmapSkinManager
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.text.spans
import com.osudroid.data.*
import com.osudroid.multiplayer.*
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.multiplayer.api.data.PlayerStatus
import com.osudroid.ui.scenes.settings.FloatPreferenceSlider
import com.osudroid.ui.scenes.settings.PreferenceCheckbox
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.LoadingIndicator
import com.reco1l.verktex.ui.card
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.delay
import com.reco1l.verktex.ui.fadeIn
import com.reco1l.verktex.ui.fadeOut
import com.reco1l.verktex.ui.form.*
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import kotlin.math.*
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformSequence
import kotlin.time.Duration.Companion.milliseconds
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Button.Density
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.icon
import com.reco1l.verktex.ui.animate
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.ui.transitionSlot
import com.reco1l.verktex.audio.AudioStream
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.ModsIndicator
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.osudroid.UpdateDispatcher

/**
 * A play of one beatmap, as osu!lazer's `PlayerLoader`: the screen shown while it loads (the beatmap, its mods, the
 * beatmap's offset and a few settings, while the song select's preview keeps playing through a tunnel effect), its
 * attempts, each a [Player], its retries, its [results] and the replays watched from them. Created by whoever starts
 * the play, with [start]. It's shown again, made anew for the attempt, as each attempt loads, and replaced by the
 * player once it starts.
 */
class PlayerLoader : Scene() {

    /**
     * The results shown of this play's last attempt, null before it ended. Their scene is replaced as another score of
     * a match is shown.
     */
    var resultsScene: ResultsScene? = null

    /**
     * The player of the attempt being played, or of the last one played. Null before the first is loaded.
     */
    var player: Player? = null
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
        get() = player?.hasFailed == true

    // What was asked last, which retrying asks again.
    private var request: PlayRequest? = null

    // The beatmap loaded for the last attempt, which the next reuses.
    private var loaded: LoadedPlay? = null

    // The pools of the attempts, which the next reuses while the skin is the same.
    private var pools: GameplayPools? = null

    private val loadingRequestId = AtomicInt(0)
    // What the loader starts, cancelled as the play is left.
    private val scope = OsuGame.createScope()

    private var loadingPipeline: Job? = null
    private var gameLoadingJob: Job? = null

    // Whether the music service was in gameplay before the play started, given back as it ends; null between plays.
    private var wasGaming: Boolean? = null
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
     * Watches the replay [replay] of [beatmap], played with [mods], whose score is [score].
     */
    fun watchReplay(beatmap: BeatmapInfo, replay: String, mods: ModHashMap, score: ScoreInfo) {
        val request = request?.copy(beatmap = beatmap, mods = mods, replay = replay, replayScore = score, isHUDEditor = false)
            ?: PlayRequest(beatmap, mods, replay, replayScore = score)

        start(request.copy(mods = mods.deepCopy()), isRestart = false)
    }

    private fun start(request: PlayRequest, isRestart: Boolean) {
        isReadyToStart = false
        this.request = request

        // The song's end must not play the next one under the play, whatever scene it was started from.
        if (wasGaming == null) {
            wasGaming = OsuGame.music.isGaming
            OsuGame.music.isGaming = true
        }

        val requestId = loadingRequestId.incrementAndFetch()

        Verktex.withTreeLock {
            // Retrying from the pause menu, the attempt paused is replaced rather than kept below the next one.
            if (player != null && Verktex.scene === player) {
                Verktex.popScene()
            }

            prepareAttempt(request.beatmap, request.mods, isRestart)

            if (Verktex.scene !== this) {
                Verktex.pushScene(this)
            }
        }

        SkinSounds.get("failsound")?.stop()

        // A play loading while another starts is stopped first.
        val previousLoader = lastStarted?.takeIf { it !== this }
        lastStarted = this

        val stopping = cancelLoading(false)

        val pipeline = scope.launch {
            stopping.await()
            previousLoader?.cancelLoading(false)?.await()
            DifficultyCalculationManager.stopCalculation()

            if (requestId != loadingRequestId.load()) {
                return@launch
            }

            // Not a child of the pipeline (the loader's scope, not the pipeline's): the pipeline completes once
            // the loading has started.
            gameLoadingJob = scope.launch {
                var succeeded = false
                var cancelled = false

                try {
                    if (requestId != loadingRequestId.load()) {
                        return@launch
                    }

                    // Online replays are downloaded first, the attempt reads a file.
                    val replay = request.replay?.let { replay ->
                        if (replay.startsWith("https://")) downloadReplay(replay) ?: return@launch else replay
                    }

                    if (requestId != loadingRequestId.load()) {
                        return@launch
                    }

                    // Retrying watches the downloaded replay.
                    val loadingRequest = request.copy(replay = replay)
                    this@PlayerLoader.request = loadingRequest

                    val previous = loaded
                    var mark = TimeSource.Monotonic.markNow()
                    val play = PlayLoader.load(loadingRequest, previous, this) { timedDifficultyJob = it } ?: return@launch
                    Logger.i(TAG, "Loading: beatmap loaded in ${mark.elapsedNow()}")
                    loaded = play

                    // The attempt before, still shown below the loader when retrying from the pause menu.
                    player?.release()
                    player?.dispose()

                    val player = createPlayer(play, loadingRequest)
                    this@PlayerLoader.player = player

                    mark = TimeSource.Monotonic.markNow()
                    succeeded = player.load(this, isNewBeatmap = previous?.parsedBeatmap !== play.parsedBeatmap)
                    Logger.i(TAG, "Loading: player loaded in ${mark.elapsedNow()}")

                    if (succeeded && requestId == loadingRequestId.load()) {
                        onPlayerLoaded()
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
                            Verktex.scheduleOnUpdate { quit() }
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

    /**
     * The [Player] of a mode for [request], as osu!lazer's loader is given one: the HUD editor's [EndlessPlayer], a
     * [ReplayPlayer] watching a replay, a [MultiplayerPlayer] in a room, a [ReplayPlayer] playing the replay a mod
     * generates (Autoplay, which can't be used in rooms), otherwise a [SoloPlayer].
     */
    internal fun createPlayer(loaded: LoadedPlay, request: PlayRequest): Player {
        val multiplayer = OsuGame.multiplayer

        return when {
            request.isHUDEditor -> EndlessPlayer(this, loaded, request)
            request.replay != null -> ReplayPlayer(this, loaded, request, request.replay)
            multiplayer != null -> MultiplayerPlayer(this, loaded, request, multiplayer)
            loaded.mods.values.any { it is IModCreatesReplay } -> ReplayPlayer(this, loaded, request, replayPath = null)
            else -> SoloPlayer(this, loaded, request)
        }
    }

    // The player is ready to start once it's loaded, or in multiplayer once every player loaded it.
    private fun onPlayerLoaded() {
        player?.onLoaded()
    }

    /**
     * Forgets the replay watched: retrying plays the beatmap, as a replay isn't watched again once left.
     */
    internal fun forgetReplay() {
        request = request?.copy(replay = null, replayScore = null, replayId = -1)
    }

    /**
     * Starts the player loaded, once the loader is done.
     *
     * @param beatmapOffset The offset of the beatmap set, in milliseconds, from its options.
     */
    fun startPlayer(beatmapOffset: Int) {
        val player = player ?: return
        player.start(beatmapOffset)

        // Historical moves are only worth their cost for the player's cursors.
        if (player.dispatchesHistoricalMoves) {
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

        val jobs = listOfNotNull(gameLoadingJob, player?.takeVideoLoadingJob(), timedDifficultyJob)
        jobs.forEach { it.cancel() }

        val stopped = CompletableDeferred<Unit>()

        // In the game's scope: the next play waits for it, also once this one was left.
        OsuGame.scope.launch {
            jobs.forEach { it.join() }
            // Whether it completed, failed or was cancelled.
            loadingPipeline?.join()
            stopped.complete(Unit)
        }

        return stopped
    }

    /**
     * Called by [player] once it ended with its objects judged, its recording saved to [replayPath] (null when
     * nothing was recorded): its results are shown, or the HUD editor shown again.
     */
    internal fun onPlayerFinished(player: Player, replayPath: String?) {
        BeatmapSkinManager.setSkinEnabled(false)
        restoreGaming()

        player.showResults(replayPath)

        // The next attempt loads the beatmap again.
        loaded?.storyboardResources?.unload()
        loaded = null
        pools = null

        // Resume difficulty calculation.
        DifficultyCalculationManager.calculateDifficulties()
        Input.dispatchHistoricalMoves = false

        player.dispose()
    }

    private fun restoreGaming() {
        wasGaming?.let { OsuGame.music.isGaming = it }
        wasGaming = null
    }

    /**
     * The pools of the player being prepared: the last attempt's, unless the skin textures changed since.
     */
    internal fun obtainPools(): GameplayPools {
        val revision = SkinTextures.revision
        return pools?.takeIf { it.skinRevision == revision } ?: GameplayPools(revision).also { pools = it }
    }

    /**
     * Leaves the play, for the scene before it, or the multiplayer room.
     */
    fun quit() {
        if (lastStarted === this) {
            lastStarted = null
        }

        scope.coroutineContext.cancelChildren()
        restoreGaming()

        // Disable historical event processing for more efficient ACTION_MOVE reports.
        Input.dispatchHistoricalMoves = false

        val player = player

        BeatmapSkinManager.setSkinEnabled(false)
        pools = null
        player?.leave()
        BeatmapSkinManager.getInstance().clearSkin()

        loaded?.storyboardResources?.unload()
        loaded = null

        if (player != null) {
            player.performExit()
        } else {
            exitWithoutPlayer()
        }
    }

    // Leaves a play whose player was never made, its loading having failed: back to the room, or the scene before.
    private fun exitWithoutPlayer() {
        if (OsuGame.multiplayer != null) {
            OsuGame.music.stop()

            val roomScene = OsuGame.multiplayer?.roomScene

            if (OsuGame.multiplayer?.isConnected == true && roomScene != null) {
                returnToPreviousScene()

                if (Verktex.scene !== roomScene) {
                    roomScene.show()
                }
            } else {
                replaceCurrentScene(LobbyScene())
            }
            return
        }

        SkinSounds.get("failsound")?.stop()
        returnToPreviousScene()

        // Resume difficulty calculation.
        DifficultyCalculationManager.calculateDifficulties()
    }

    /**
     * Downloads the online replay at [url] into the cache, returning the file it was saved to, or `null` if it
     * couldn't be downloaded.
     */
    private suspend fun downloadReplay(url: String): String? {
        val path = GameFolders.cachePath.toPath() / (MD5Calculator.getStringMD5(url) + ".odr")

        if (!Platform.fileSystem.exists(path)) {
            try {
                httpClient.downloadTo(url, path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, "Couldn't download the replay $url", e)
                Toasts.showLong(Res.string.replay_cantdownload)
                return null
            }
        }

        return path.toString()
    }

    //region Screen


    // Back cancels the play, once no component consumed it.
    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event is KeyboardEvent && event.isBackPress) {
            cancel()
            return true
        }
        return false
    }

    private var lastTouch = TimeSource.Monotonic.markNow()
    private var isStarting = false
    private var multiplayerLoadElapsed = 0f

    // The content of the loader, made again for each attempt.
    private var mainContainer: Container? = null

    // The beatmap and the mods of the attempt loading, and whether it's a retry.
    private lateinit var beatmapInfo: BeatmapInfo
    private var isRestart = false

    // The options of the beatmap set, read from the database once the attempt starts loading. Gameplay starts
    // once they're read, with their offset.
    private var beatmapOptions = BeatmapOptions("")
    private var isBeatmapOptionsLoaded = false

    // Shows the offset of the options once they're read.
    private var offsetSlider: FormSeekBar? = null

    // The song playing when the loader opened, the preview, kept playing through a tunnel effect while
    // the play loads its own song, see onEnter. Null when retrying, the music is the attempt's then.
    private var previewStream: AudioStream? = null
    private var hasTakenPreview = false

    private val previewTransition = transitionSlot()
    private val previewVolume = animatableFloat({ previewStream?.volume ?: 0f }) { previewStream?.volume = it }
    private val previewLowPass = animatableFloat({ previewStream?.lowPassCutoff ?: AudioStream.MAX_LOW_PASS_CUTOFF }) { previewStream?.lowPassCutoff = it }
    private val previewHighPass = animatableFloat({ previewStream?.highPassCutoff ?: 0f }) { previewStream?.highPassCutoff = it }

    private var fadeTimeout = 2000L
    private var minimumTimeout = 2000L

    // The loader as an attempt starts loading: its content made for the beatmap and the mods, the beatmap set's
    // options read, and the timeouts and the preview's state of a new attempt.
    private fun prepareAttempt(beatmapInfo: BeatmapInfo, mods: ModHashMap, isRestart: Boolean) {
        this.beatmapInfo = beatmapInfo
        this.isRestart = isRestart

        lastTouch = TimeSource.Monotonic.markNow()
        isStarting = false
        multiplayerLoadElapsed = 0f
        hasTakenPreview = false
        fadeTimeout = if (isRestart) 500L else 2000L
        minimumTimeout = if (isRestart) 500L else 2000L
        beatmapOptions = BeatmapOptions(beatmapInfo.setDirectory)
        isBeatmapOptionsLoaded = false
        offsetSlider = null

        mainContainer?.let { this -= it }
        buildContent(beatmapInfo, mods)
        loadBeatmapOptions(beatmapInfo)
    }

    /**
     * The loader as it would show while [beatmapInfo] loads with [mods], without loading it: for the UI tests.
     */
    internal fun showingOnly(beatmapInfo: BeatmapInfo, mods: ModHashMap, isRestart: Boolean): PlayerLoader {
        prepareAttempt(beatmapInfo, mods, isRestart)
        return this
    }

    private fun buildContent(beatmapInfo: BeatmapInfo, mods: ModHashMap) {
        mainContainer = container {
            width = fill()
            height = fill()
            alpha = 0f
            padding = Padding(16f.dip)

            container {
                width = fill()
                height = fill()

                if (beatmapInfo.epilepsyWarning) {
                    linearContainer {
                        spacing = 12f.dip
                        icon {
                            color = themed { palette.accent }
                            iconCode = FAIcon.TriangleExclamation
                            anchor = Anchor.CenterLeft
                            origin = Anchor.CenterLeft
                        }
                        text {
                            color = themed { palette.accent }
                            text = Res.string.epilepsy_warning
                        }
                    }
                }

                linearContainer {
                    width = fill()
                    orientation = Orientation.Vertical
                    anchor = Anchor.CenterLeft
                    origin = Anchor.CenterLeft
                    spacing = 8f.dip

                    text {
                        width = fill()
                        wrapText = true
                        text = beatmapInfo.titleText
                        fontSettings = themed { typography.h1 }
                        color = themed { palette.accent }
                    }

                    text {
                        width = fill()
                        wrapText = true
                        text = beatmapInfo.version
                        fontSettings = themed { typography.h3 }
                        color = themed { palette.accent }
                    }

                    text {
                        width = fill()
                        wrapText = true
                        text = "by ${beatmapInfo.artistText}"
                        fontSize = themed { typography.h3.size }
                        color = themed { palette.contentPrimary }
                    }

                    if (mods.isNotEmpty()) {
                        +ModsIndicator().also {
                            // Next to the headings, the default size of the theme's body text is too small.
                            it.iconSize = 32f.dip
                            it.mods = mods.values
                        }
                    }
                }

                linearContainer {
                    orientation = Orientation.Vertical
                    anchor = Anchor.BottomLeft
                    origin = Anchor.BottomLeft
                    spacing = 16f.dip

                    +LoadingIndicator()

                    textButton {
                        text = "Back"
                        leadingIcon = faSolidIcon(FAIcon.ArrowLeft)
                        onActionUp = {
                            SkinSounds["click-short-confirm"]?.play()
                            cancel()
                        }
                        onActionCancel = { SkinSounds["click-short"]?.play() }
                    }
                }
            }

            +QuickSettingsLayout()
        }
    }

    /**
     * Cancels loading and goes back to the song menu, or to the multiplayer room if in multiplayer.
     */
    private fun cancel() {
        cancelLoading()

        if (OsuGame.multiplayer != null) {
            // Inform that the player has canceled loading.
            RoomAPI.setPlayerStatus(PlayerStatus.NotReady)
            Verktex.withTreeLock { Verktex.popScene() }
            OsuGame.multiplayer?.roomScene?.show()
            return
        }

        Verktex.withTreeLock { Verktex.popScene() }
    }


    // Scenes are never attached to a parent, onAttached doesn't run for them.
    override fun onEnter() {
        super.onEnter()

        BeatmapBackground.fadeBrightness(LOADING_BRIGHTNESS)

        if (!isRestart && !hasTakenPreview) {
            hasTakenPreview = true
            takePreview()
        }

        // Entrance: the content rises.
        mainContainer?.apply {
            clearTransforms()
            alpha = 0f
            translationY = 32f.dip
            transformSequence(0.05f) {
                fadeIn(0.4f, Easing.OutCubic)
                moveToY(0f, 0.55f, Easing.OutCubic)
            }
        }
    }

    /**
     * Takes the preview out of the music service, which the play would stop loading its song, and
     * muffles it as osu!lazer's player loader does: a low-pass closes in while a high-pass opens out.
     */
    private fun takePreview() {
        val stream = OsuGame.music.detach() ?: return
        previewStream = stream

        stream.highPassCutoff = TUNNEL_HIGH_PASS

        previewTransition.run {
            // Song select may not have finished fading it in.
            animate(previewVolume, OsuSettings.musicVolume, 0.3f, Easing.OutQuad)
            animate(previewLowPass, TUNNEL_LOW_PASS, 0.65f, Easing.OutQuint)
            animate(previewHighPass, 0f, 1.25f, Easing.OutQuint)
        }
    }

    // Just before gameplay starts: the preview fades out as the filter opens.
    private fun fadeOutPreview() {
        previewTransition.run {
            animate(previewVolume, 0f, START_DURATION, Easing.OutQuad)
            animate(previewLowPass, AudioStream.MAX_LOW_PASS_CUTOFF, START_DURATION, Easing.OutQuad)
        }
    }

    private fun releasePreview() {
        previewTransition.cancel()
        previewStream?.dispose()
        previewStream = null
    }

    override fun onLeave() {
        super.onLeave()

        // Left without playing (back, a failed load): the preview goes back to the music service, for
        // song select to keep playing and open its filters.
        val stream = previewStream ?: return
        if (isStarting) {
            releasePreview()
        } else {
            previewTransition.cancel()
            previewStream = null
            OsuGame.music.attach(stream)
        }
    }

    private fun loadBeatmapOptions(beatmapInfo: BeatmapInfo) {
        scope.launch {
            val options = DatabaseManager.beatmapOptionsTable.getOptions(beatmapInfo.setDirectory)

            withContext(UpdateDispatcher) {
                // Read for an attempt before the one loading.
                if (this@PlayerLoader.beatmapInfo !== beatmapInfo) {
                    return@withContext
                }

                if (options != null) {
                    beatmapOptions = options
                    offsetSlider?.apply {
                        value = options.offset.toFloat()
                        defaultValue = options.offset.toFloat()
                    }
                }
                isBeatmapOptionsLoaded = true
            }
        }
    }

    override fun onUpdate(clock: FrameClock) {

        if (!isStarting) {

            if (OsuGame.multiplayer != null && !isReadyToStart) {
                multiplayerLoadElapsed += clock.elapsedFrameTime

                if (multiplayerLoadElapsed >= MULTIPLAYER_LOAD_TIMEOUT_SEC) {
                    Toasts.showLong("You have been moved back as you took too long to load the beatmap.")

                    cancel()
                    return
                }
            }

            if (isReadyToStart && isBeatmapOptionsLoaded) {

                // Multiplayer will skip the minimum timeout if it's ready to start.
                if (lastTouch.elapsedNow() > minimumTimeout.milliseconds || OsuGame.multiplayer != null) {
                    isStarting = true

                    val backgroundBrightness = Settings[OsuSettings.BackgroundBrightness]

                    mainContainer?.fadeOut(0.1f, Easing.OutExpo)
                    fadeOutPreview()

                    BeatmapBackground.fadeBrightness(backgroundBrightness / 100f, START_DURATION)

                    // Timed by the scene, gameplay changing the background mustn't keep it from starting.
                    delay(START_DURATION).after {
                        releasePreview()

                        player!!.hudLayer.apply {
                            alpha = 0f
                            scaleX = 0.9f
                            scaleY = 0.9f
                            scaleOrigin = Anchor.Center

                            scaleTo(1f, 0.2f, Easing.OutCubic)
                            fadeIn(0.1f, Easing.OutExpo)
                        }

                        startPlayer(beatmapOptions.offset)
                    }
                }

            } else {
                lastTouch = TimeSource.Monotonic.markNow()
            }
        }

        super.onUpdate(clock)
    }


    private inner class QuickSettingsLayout : ScrollableContainer() {

        init {
            width = wrap()
            height = fill()
            maxWidth = fill(0.35f)
            // Wide enough for a slider's label, reset button and value on one line, which 35% of
            // a small screen isn't.
            minWidth = 340f.dip
            anchor = Anchor.TopRight
            origin = Anchor.TopRight
            scrollAxes = Axis.Y
            alpha = 0.5f

            linearContainer {
                width = fill()
                orientation = Orientation.Vertical
                spacing = 16f.dip

                card {
                    width = fill()
                    title = "Beatmap"
                    isCollapsible = true

                    content.apply {
                        val offsetSeekbar = FormSeekBar().apply {
                            label = Res.string.opt_category_offset
                            control.min = -250f
                            control.max = 250f
                            value = beatmapOptions.offset.toFloat()
                            defaultValue = beatmapOptions.offset.toFloat()
                            valueFormatter = { "${it.roundToInt()}ms" }

                            onValueChanged = {
                                // Not before the options are read, which would replace them.
                                if (isBeatmapOptionsLoaded) {
                                    beatmapOptions.offset = it.roundToInt()
                                    val options = beatmapOptions
                                    OsuGame.scope.launch { DatabaseManager.beatmapOptionsTable.upsert(options) }
                                }
                            }
                        }
                        +offsetSeekbar
                        this@PlayerLoader.offsetSlider = offsetSeekbar

                        linearContainer {
                            anchor = Anchor.TopCenter
                            origin = Anchor.TopCenter
                            spacing = 12f.dip
                            padding = com.reco1l.verktex.data.Padding(8f.dip)

                            fun stepButton(step: Int) = textButton {
                                text = abs(step).toString()
                                density = Density.Small
                                leadingIcon = faSolidIcon(if (step >= 0) FAIcon.Plus else FAIcon.Minus)
                                onActionUp = {
                                    offsetSeekbar.value += step
                                }
                            }

                            stepButton(-5)
                            stepButton(-1)
                            stepButton(1)
                            stepButton(5)
                        }
                    }

                    onExpandStatusChange = {
                        beatmapCardCollapsed = !it
                    }

                    if (beatmapCardCollapsed) {
                        collapse()
                    }
                }

                card {
                    width = fill()
                    title = "Settings"
                    isCollapsible = true

                    content.apply {

                        +FloatPreferenceSlider(OsuSettings.BackgroundBrightness).apply {
                            label = Res.string.opt_bgbrightness_title
                            control.min = 0f
                            control.max = 100f
                            control.step = 0.1f
                            control.precision = 1
                            control.onStopDragging = {
                                if (!isStarting) {
                                    BeatmapBackground.fadeBrightness(LOADING_BRIGHTNESS, 0.1f)
                                }
                            }
                            valueFormatter = { formatString("%.1f%%", it) }
                            onValueChanged = {
                                // The video and the storyboard aren't shown while the background is too dark to see
                                // them, so they're reloaded.
                                player?.reloadVideo()
                                player?.reloadStoryboard()

                                if (!isStarting) {
                                    BeatmapBackground.setBrightness(it / 100f)
                                }
                            }
                        }

                        +PreferenceCheckbox(OsuSettings.EnableVideo).apply {
                            label = Res.string.opt_video_title
                            onValueChanged = {
                                player?.reloadVideo()
                            }
                        }

                        +PreferenceCheckbox(OsuSettings.EnableStoryboard).apply {
                            label = Res.string.opt_enableStoryboard_title
                            onValueChanged = {
                                player?.reloadStoryboard()
                            }
                        }

                        +PreferenceCheckbox(OsuSettings.ShowScoreboard).apply {
                            label = Res.string.opt_show_scoreboard_title
                        }
                    }

                    onExpandStatusChange = {
                        settingsCardCollapsed = !it
                    }

                    if (settingsCardCollapsed) {
                        collapse()
                    }
                }
            }
        }

        override fun onInputEvent(event: InputEvent): Boolean {
            alpha = 1f
            lastTouch = TimeSource.Monotonic.markNow()

            // When the player is restarting, and they touch the layout, assume they want to change settings.
            // In that case, show this loading scene longer.
            if (isRestart) {
                fadeTimeout = 1500L
                minimumTimeout = 1500L
            }

            return super.onInputEvent(event)
        }

        override fun onUpdate(clock: FrameClock) {

            if (alpha > 0.5f && lastTouch.elapsedNow() > fadeTimeout.milliseconds) {
                alpha -= clock.elapsedFrameTime * 1.5f
            }

            super.onUpdate(clock)
        }

    }

    //endregion

    companion object {
        private const val TAG = "PlayerLoader"

        // The play started last, whose loading a new play stops first. Quitting it clears it, otherwise
        // it's kept until the next play starts.
        @Volatile
        private var lastStarted: PlayerLoader? = null

        // The scene below isn't entered in between: the menu or song select would play their music under the play.
        internal fun replaceCurrentScene(newScene: Scene) {
            Verktex.replaceScene(newScene)
        }

        internal fun returnToPreviousScene() {
            Verktex.withTreeLock {
                Verktex.popScene()
            }
        }

        private var beatmapCardCollapsed = false
        private var settingsCardCollapsed = false

        private const val MULTIPLAYER_LOAD_TIMEOUT_SEC = 60f

        // How bright the background is behind the loader, and how long it takes to fade to the
        // gameplay's brightness once it starts.
        private const val LOADING_BRIGHTNESS = 0.3f
        private const val START_DURATION = 0.3f

        // Where the preview's filters go while the play loads, in Hz, as osu!lazer's player loader.
        private const val TUNNEL_LOW_PASS = 1000f
        private const val TUNNEL_HIGH_PASS = 300f
    
    }
}
