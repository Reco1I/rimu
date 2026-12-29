package com.osudroid.game.play

import com.osudroid.game.rules.ShownJudgement
import com.osudroid.game.play.components.BreakTracker
import com.osudroid.game.play.components.ControlPointTracker
import com.osudroid.game.play.components.CursorPresenter
import com.osudroid.game.play.components.GameplayBackground
import com.osudroid.game.play.components.HitObjectLifetimeController
import com.osudroid.game.play.components.LivePerformance
import com.osudroid.game.play.components.PlayHistory
import com.osudroid.game.play.components.StoryboardSamplePlayer
import com.osudroid.game.play.components.UpdateProfile
import com.osudroid.game.play.components.VideoController
import com.osudroid.game.replay.JudgementMarks
import com.osudroid.game.replay.ReplayInputSource
import com.osudroid.game.replay.ReplayRecorder
import com.osudroid.ui.game.FailAnimationContainer
import com.osudroid.ui.game.overlays.BreakOverlay
import com.osudroid.ui.game.overlays.FailOverlay
import com.osudroid.ui.game.overlays.GameplayMenuOverlay
import com.osudroid.ui.game.overlays.PauseOverlay
import com.osudroid.ui.game.overlays.SkipOverlay
import com.osudroid.game.GameplayState
import com.osudroid.mods.calculateRate
import com.reco1l.verktex.data.fill
import com.osudroid.game.samples.GameplayHitSampleInfo
import com.osudroid.beatmaps.hitobjects.BankHitSampleInfo
import com.osudroid.BeatmapSelection
import com.osudroid.OsuGame
import com.osudroid.ui.scenes.results.ResultsScene
import com.osudroid.ui.scenes.results.SoloResultsScene
import com.osudroid.mods.hooks.IModHasFailCondition
import com.osudroid.library.DifficultyCalculationManager
import com.osudroid.audio.MusicClock
import com.osudroid.beatmaps.DroidPlayableBeatmap
import com.osudroid.beatmaps.hitwindows.HitWindow
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.game.Cursor
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.data.DatabaseManager
import com.osudroid.data.toStoredScore
import com.osudroid.game.GameplayContext
import com.osudroid.game.objects.JudgementListener
import com.osudroid.game.rules.HitEvent
import com.osudroid.game.rules.HitJudging
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.reco1l.verktex.data.Vec2
import com.osudroid.settings.GameFolders
import com.osudroid.game.Playfield
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayRequest
import com.osudroid.game.objects.GameplayPools
import com.osudroid.game.objects.PoolSizes
import com.osudroid.ui.game.ReplayControls
import com.reco1l.verktex.ui.control.SeekBarMark
import com.osudroid.game.rules.HealthProcessor
import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.mods.hooks.IModApplicableToTrackRate
import com.osudroid.mods.hooks.IModShiftsPitch
import com.osudroid.resources.Res
import com.osudroid.scoring.ScoreInfo
import com.reco1l.verktex.bindables.BindableDouble
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.config.OsuSkin
import com.osudroid.skinning.SkinSounds
import com.osudroid.skinning.SkinTextures
import com.osudroid.ui.game.GameplayPlayfield
import com.osudroid.ui.hud.HUDOverlay
import com.osudroid.ui.hud.editor.HUDEditorOverlay
import com.osudroid.ui.hud.elements.HUDLeaderboard
import com.reco1l.verktex.Logger
import com.osudroid.mods.hooks.IModReflectsInput
import com.osudroid.game.replay.ReplaySimulator
import com.osudroid.game.replay.HitObjectResult
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.extendIntoSafeArea
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.time.SongClock
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.math.max
import kotlin.math.min
import kotlin.time.measureTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import com.osudroid.audio.Metronome
import com.osudroid.replay.Replay
import com.osudroid.skinning.BeatmapSkinManager
import kotlin.time.Clock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.osudroid.UpdateDispatcher

/**
 * One attempt at a [LoadedPlay], as osu!lazer's `Player`: the scene the play is shown in, and the simulation of its
 * gameplay, on its own clock.
 *
 * The [PlayerLoader] makes one for each attempt, [load]s it while the loader shows and [start]s it once the loader is
 * done. It ends by itself once its objects are judged, its results then shown by the loader, or as the play is left
 * ([leave]) or retried ([release]). Its state starts afresh with it, apart from the HUD editor's loop, which plays the
 * attempt again in place.
 *
 * It drives the attempt through its parts: the [HitObjectLifetimeController] of its objects, which it judges as
 * their [JudgementListener], each result going to the [ScoreProcessor], the [HealthProcessor] and the
 * results of the objects as osu!lazer's `NewResult`, the cursors moved by the player or a [ReplayInputSource] and shown by
 * the [CursorPresenter], the [ControlPointTracker], the [BreakTracker] and the [LivePerformance]. A replay watched is
 * seeked by playing it forward ([seekTo]). It pauses, resumes and fails as lazer's
 * `Player` does ([pause], [resume], [onFail]). It records a replay
 * ([prepareReplay]), or plays one: one watched, or one a mod generates.
 *
 * It holds the [PlayerTree] with the playfield, the [GameplayBackground] and the video behind it, and its overlays:
 * the HUD, the break screen, the [SkipOverlay], the pause and fail menus
 * ([PauseOverlay], [FailOverlay]), the [FailAnimationContainer] and the replay's controls. The cursors' layer,
 * [PlayerInput], takes the presses none of them took. As it updates it steps the gameplay on its frame-stable clock.
 *
 * As lazer's, there's one per mode, made by [PlayerLoader.createPlayer]: [SoloPlayer], [ReplayPlayer],
 * [MultiplayerPlayer] and [EndlessPlayer] (the HUD editor's). What differs between them are this class's open
 * members, whose defaults are the player's own play: the loader's ([onLoaded], [dispatchesHistoricalMoves],
 * [showResults], [performExit]) and the player's ([prepareReplay], [onBackPressed], [onGameOver], [onCompleted], the
 * hooks of the steps, breaks and skip...).
 */
abstract class Player(
    /**
     * The loader of the play, which keeps it across retries.
     */
    val loader: PlayerLoader,
    internal val loaded: LoadedPlay,
    request: PlayRequest
) : Scene(), GameplayState, JudgementListener {

    //region Beatmap

    private val parsedBeatmap
        get() = loaded.parsedBeatmap
    override val playableBeatmap: DroidPlayableBeatmap
        get() = loaded.playableBeatmap
    private val mods
        get() = loaded.mods
    private val objects
        get() = loaded.objects

    override val hitWindow: HitWindow
        get() = playableBeatmap.hitWindow

    /**
     * The start time of the first object in seconds.
     */
    override val firstObjectStartTime
        get() = loaded.firstObjectStartTime

    /**
     * The end time of the last object in seconds.
     */
    override val lastObjectEndTime
        get() = loaded.lastObjectEndTime

    // The mods changing the rate of the music over time.
    private val rateAdjustingMods = mods.values.filterIsInstance<IModApplicableToTrackRate>()

    //endregion

    //region Request

    override val leaderboardItems = request.leaderboardItems
    override val isLeaderboardOnline = request.isLeaderboardOnline

    override val hasLiveLeaderboard: Boolean
        get() = false

    //endregion

    //region Tree and overlays

    /**
     * The clock of the attempt, which follows its music once started.
     */
    internal val clock = FrameStableClock(SongClock(true, true, null))

    private val tree = PlayerTree(clock)
    private val backdrop = GameplayBackground(loaded, tree)

    override val scene: Scene
        get() = this

    /**
     * The playfield the hit objects and the cursors are in, in osu!pixels.
     */
    val playfield: GameplayPlayfield
        get() = tree.objectPlayfield

    /**
     * The video of the beatmap, kept in time with the attempt.
     */
    val video: VideoController
        get() = backdrop.video

    /**
     * The gameplay HUD, made as the attempt is loaded.
     */
    lateinit var hud: HUDOverlay
        private set

    /**
     * The layer the [hud] is in, which the HUD's entrance animates: the HUD scales itself to the window, as a
     * [com.reco1l.verktex.ui.container.ScalingContainer], so its own scale can't be animated. It keeps the HUD out of the
     * window's cutouts.
     */
    val hudLayer = Container().apply {
        width = fill()
        height = fill()
        padding = extendIntoSafeArea()
    }

    private lateinit var breakOverlay: BreakOverlay

    /**
     * The HUD editor, while it's open over the HUD ([openHUDEditor]).
     */
    protected var hudEditor: HUDEditorOverlay? = null
        private set

    // Whether the paused play freezes once its HUD is laid out, as the HUD editor was closed over it.
    private var freezesOnceLaidOut = false

    /**
     * The controls of a replay watched, null otherwise. Made as the attempt is loaded.
     */
    final override var replayControls: ReplayControls? = null
        private set

    private lateinit var input: PlayerInput
    private var skipOverlay: SkipOverlay? = null
    private var pauseOverlay: PauseOverlay? = null
    private var failOverlay: FailOverlay? = null
    private var shownMenu: GameplayMenuOverlay? = null
    private var failAnimation: FailAnimationContainer? = null

    private var lastRootWidth = 0f
    private var lastRootHeight = 0f

    //endregion

    //region Gameplay

    /**
     * What the gameplay of this attempt depends on, made as it's loaded.
     */
    final override var context = GameplayContext()
        private set

    // The score of the attempt as it finished.
    private var finishedScore: ScoreInfo? = null

    /**
     * The score of the attempt: as it finished, or so far, made as osu!lazer's `Player` populates its `ScoreInfo`.
     */
    val score: ScoreInfo
        get() = finishedScore ?: populateScore()

    final override val performancePoints = BindableDouble(0.0)

    final override val playerName: String
        get() = playerName()

    // The pools of the play, filled as the attempt is loaded.
    private lateinit var pools: GameplayPools

    /**
     * The cursors of the player, or those of the replay.
     */
    internal var cursors = arrayOfNulls<Cursor>(CursorCount)
        private set

    /**
     * Shows the cursors, made as the attempt is loaded.
     */
    internal lateinit var cursorPresenter: CursorPresenter
        private set

    private val hitObjects = HitObjectLifetimeController(loaded)

    // Plays the storyboard's samples, null when it has none.
    private var storyboardSamples: StoryboardSamplePlayer? = null
    private var areStoryboardSamplesEnabled = false

    final override lateinit var scoreProcessor: ScoreProcessor
        private set
    final override lateinit var healthProcessor: HealthProcessor
        private set
    private lateinit var performance: LivePerformance
    private lateinit var controlPoints: ControlPointTracker
    private lateinit var breaks: BreakTracker
    private var metronome: Metronome? = null

    // The length of the music, in milliseconds.
    private var totalLength = Int.MAX_VALUE

    // The time the play started at, in seconds, see initialStartTime.
    private var startTime = 0f

    // Where the attempt starts, early enough for the first object, the lead-in and the video (prepareClockStart).
    private var preparedStartTime = 0f

    // The time the skip overlay skips to, in seconds.
    private var skipTime = 0f

    /**
     * Whether the intro can be skipped: until it's over or skipped.
     */
    internal var canSkip = false
        private set

    // How long the attempt went on since its last object was judged, in seconds: it ends after 2.
    private var leadOut = 0f

    // Skips the storyboard's outro once the objects are judged, as osu!lazer's player does.
    private var outroSkipOverlay: SkipOverlay? = null
    private var isOutroSkipped = false

    //endregion

    //region Replay

    /**
     * The replay played rather than the player's input, null when the player plays: set by a [ReplayPlayer] as it
     * prepares it.
     */
    protected var replay: Replay? = null

    // Records the replay of the player's input, null when a replay is played.
    private var recorder: ReplayRecorder? = null

    /**
     * Whether the replay of a failed attempt can be saved: when the player's input is recorded.
     */
    val canSaveFailedReplay: Boolean
        get() = recorder != null

    // The replay played back into the cursors, null unless one is played.
    private var replayInput: ReplayInputSource? = null

    override val replayId: Int = request.replayId

    //endregion

    //region State

    // Whether health drains: from the first object's lifetime start, apart from the breaks and the lead out.
    private var isDrainingHealth = false

    // Whether the attempt ended, its results shown, or was left: nothing of it is updated anymore.
    private var isFinished = false

    // Whether the music plays again once a seek's fast-forward ends, as it did before it.
    private var playsAfterSeek = false

    /**
     * Whether the game is over: failed, or a mod's fail condition restarts it.
     */
    internal var isGameOver = false
        private set

    /**
     * Whether the gameplay is paused: by the player, or by the end of the fail animation.
     */
    var isPaused = false
        private set

    /**
     * Whether the player failed but kept playing, as in multiplayer: the score isn't submitted.
     */
    var hasFailed = false
        private set

    // What failed the attempt, when a mod's fail condition did, see onFail.
    private var failBehavior: IModHasFailCondition.FailBehavior? = null

    /**
     * Whether the gameplay steps: once it's ready to start, until it ends.
     */
    internal val isRunning
        get() = loader.isReadyToStart && !isFinished

    //endregion

    // Log what a slow step of gameplay and a slow update of the scene spent their time on, in debug builds.
    private val stepProfile = UpdateProfile(TAG, "gameplay step")
    private val updateProfile = UpdateProfile(TAG, "scene update")


    init {
        // The root covers the whole scene instead of keeping its safe area.
        padding = Padding.Zero
        timing.source = clock
        tree.gameplay.onFrame = ::onGameplayFrame
        tree.gameplay.onFrameUpdated = ::onGameplayFrameUpdated
        this += tree.root
    }


    //region Loading

    /**
     * Loads this attempt while the loader is shown: its background, its music, its clock, its replay and its overlays.
     * It's ready to start then, see [PlayerLoader.isReadyToStart].
     *
     * @param isNewBeatmap Whether the beatmap isn't the one of the attempt before, whose skin is loaded then.
     * @return Whether the attempt can be played.
     */
    fun load(scope: CoroutineScope, isNewBeatmap: Boolean): Boolean {
        performance = LivePerformance(loaded.timedDifficulty)

        // The difficulty at each object may be calculated while playing: the pp so far is shown then.
        loaded.timedDifficulty.onCalculated = {
            if (loader.player === this && hitObjects.objectIndex > 0) {
                updatePerformance(hitObjects.objectIndex - 1)
            }
        }

        if (!prepare(scope, loadBeatmapSkin = isNewBeatmap)) {
            return false
        }

        scope.ensureActive()
        build()
        return true
    }

    /**
     * Takes the job loading the video, to stop it with the loading of the play.
     */
    fun takeVideoLoadingJob(): Job? = backdrop.takeVideoLoadingJob()

    /**
     * Loads the video of the beatmap again, or releases it, as the settings changed.
     */
    fun reloadVideo() = backdrop.loadVideo()

    /**
     * Shows the storyboard of the beatmap again, or takes it away, as the settings changed: its files are loaded in
     * the background first when they weren't.
     */
    fun reloadStoryboard() {
        val resources = loaded.storyboardResources ?: return

        if (!Settings[OsuSettings.EnableStoryboard] || resources.isLoaded) {
            applyStoryboard()
            return
        }

        OsuGame.scope.launch {
            resources.load()
            withContext(UpdateDispatcher) {
                if (!isFinished) {
                    applyStoryboard()
                }
            }
        }
    }

    // Makes the storyboard and its samples as the settings say, the storyboard following the health.
    private fun applyStoryboard() {
        backdrop.reloadStoryboard()
        backdrop.storyboard?.isPassing = !::healthProcessor.isInitialized || healthProcessor.health.value >= 0.5f
        createStoryboardSamples()
    }

    private fun createStoryboardSamples() {
        val isEnabled = Settings[OsuSettings.EnableStoryboard] && loaded.storyboardResources?.isLoaded == true
        if (isEnabled == areStoryboardSamplesEnabled) {
            return
        }
        areStoryboardSamplesEnabled = isEnabled

        storyboardSamples?.stop()
        storyboardSamples = if (isEnabled) {
            loaded.storyboard?.let { storyboard ->
                loaded.storyboardResources?.let { StoryboardSamplePlayer(storyboard, it) }
            }?.takeUnless { it.isEmpty }
        } else {
            null
        }
    }

    // Sets up the background, the music, the clock and the replay of the attempt, and the state of its gameplay as it
    // starts: the HUD editor plays the attempt again in place with it.
    private fun prepare(scope: CoroutineScope?, loadBeatmapSkin: Boolean): Boolean {
        // Load backgrounds early to minimize waiting time.
        backdrop.load()

        // TODO skin manager
        if (loadBeatmapSkin) {
            BeatmapSkinManager.getInstance().loadBeatmapSkin(loaded.beatmapInfo.setDirectory)
        }

        val initialSpeedMultiplier = prepareMusic(scope)
        val poolSizes = PoolSizes.of(objects)

        if (::breaks.isInitialized) {
            breaks.reset()
        }
        video.reset(offset = playableBeatmap.events.videoStartTime / 1000f)
        hitObjects.reset(poolSizes)

        storyboardSamples?.reset()
        createStoryboardSamples()

        prepareClockStart()

        val sliderBorderColor = resolveSliderBorderColor()
        val comboColors = resolveComboColors(scope)

        scope?.ensureActive()

        replay = null
        recorder = null

        if (!prepareReplay(scope)) {
            return false
        }

        scope?.ensureActive()
        simulateWatchedReplay()

        SkinTextures.preloadGameplay()
        SkinSounds.preloadGameplay()

        // The pools keep what they have on a retry, the skin being the same.
        val pools = loader.obtainPools()
        this.pools = pools

        // The cursors of the player, or those of the replay. Kept by the attempt played again in the HUD editor.
        val cursorCount = replay?.cursorMoves?.size ?: CursorCount

        if (cursors.size != cursorCount || cursors.any { it == null }) {
            cursors = Array(cursorCount) { Cursor() }
        }

        val context = createContext(initialSpeedMultiplier, comboColors, sliderBorderColor)
        this.context = context

        controlPoints = ControlPointTracker(
            loaded.timingControlPoints, loaded.effectControlPoints,
            playableBeatmap.controlPoints.timing.defaultControlPoint,
            playableBeatmap.controlPoints.effect.defaultControlPoint,
            context.timing
        )

        val firstObject = playableBeatmap.hitObjects.objects[0]
        val preloadTime = measureTime { pools.preload(poolSizes, context.appearanceOf(firstObject).approachCircleStyle) }
        Logger.i(TAG, "Pools filled in $preloadTime: $poolSizes")

        resetState()
        return true
    }

    // Loads the music at the rate the mods start it at, which the clock follows, returning that rate. A beatmap whose
    // music can't be played (none, or no audio output) plays on a silent track instead, as osu!lazer's does.
    private fun prepareMusic(scope: CoroutineScope?): Float {
        val speedMultiplier = mods.values.calculateRate(Double.NEGATIVE_INFINITY)
        val shiftsPitch = Settings[OsuSettings.ShiftPitchInRateChange] || mods.values.any { it is IModShiftsPitch }

        scope?.ensureActive()

        val music = OsuGame.music

        if (!music.preLoad(loaded.audioPath, speedMultiplier, speedMultiplier != 1f && shiftsPitch)) {
            Logger.w(TAG, "The music of the beatmap can't be played, playing a silent track instead")
            music.loadVirtual(((lastObjectEndTime + VIRTUAL_TRACK_EXCESS) * 1000).toInt(), speedMultiplier)
        }
        clock.rate = speedMultiplier

        scope?.ensureActive()

        // Unknown (0) until the platform read the file, as a web page's media elements: no limit then.
        totalLength = OsuGame.music.length.takeIf { it > 0 } ?: Int.MAX_VALUE
        return speedMultiplier
    }

    // Seeks the clock to where the attempt starts: early enough for the first object to show, the beatmap's lead-in
    // to pass and the video to start, and sets where the skip overlay skips to.
    private fun prepareClockStart() {
        val firstObjectTimePreempt = playableBeatmap.hitObjects.objects[0].timePreempt.toFloat() / 1000
        val skipTargetTime = firstObjectStartTime - max(2f, firstObjectTimePreempt)

        clock.gameplayStartTime = skipTargetTime
        clock.seek(min(0f, skipTargetTime))
        skipTime = skipTargetTime - 1

        // Some beatmaps specify a current lead-in time, which overrides the default lead-in time above.
        val leadIn = playableBeatmap.general.audioLeadIn / 1000f
        if (leadIn > 0) {
            clock.seek(min(clock.time, firstObjectStartTime - leadIn))
        }

        // Ensure the video has time to start. Even when the video isn't shown, the offset is applied, so that everyone
        // in multiplayer starts at the same time regardless of the setting.
        clock.seek(min(clock.time, video.offset))

        // The storyboard's intro is shown, as osu!lazer starts its clock at its earliest event. Applied whether it's
        // shown or not, for the same reason.
        loaded.storyboard?.earliestEventTime?.let { clock.seek(min(clock.time, (it / 1000).toFloat())) }

        // Kept for start(), whose change of the clock's source moves it to the music's time.
        preparedStartTime = clock.time
    }

    // The color of the slider borders: the skin's, otherwise the beatmap's, otherwise the beatmap skin's.
    private fun resolveSliderBorderColor(): Color4 =
        OsuSkin.current.slider.borderColor
            ?: playableBeatmap.colors.sliderBorderColor
            ?: BeatmapSkinManager.getInstance().sliderColor

    // The combo colors: the beatmap's, unless it has none or the skin overrides them.
    private fun resolveComboColors(scope: CoroutineScope?): List<Color4> {
        if (OsuSkin.current.comboColors.forceOverride || playableBeatmap.colors.comboColors.isEmpty()) {
            return OsuSkin.current.comboColors.resolved
        }

        return playableBeatmap.colors.comboColors.map {
            scope?.ensureActive()
            it.color
        }
    }

    private fun createContext(speedMultiplier: Float, comboColors: List<Color4>, sliderBorderColor: Color4): GameplayContext {
        val difficulty = playableBeatmap.difficulty

        val context = GameplayContext(
            mods = mods,
            healthDrain = difficulty.hp,
            originalTimePreempt = BeatmapDifficulty.difficultyRange(
                difficulty.ar.toDouble(), HitObject.PREEMPT_MAX, HitObject.PREEMPT_MID, HitObject.PREEMPT_MIN
            ).toFloat(),
            samplesMatchPlaybackRate = playableBeatmap.general.samplesMatchPlaybackRate,
            controlPoints = playableBeatmap.controlPoints,
            comboColor = GameplayContext.comboColorsByIndex(comboColors),
            sliderBorderColor = sliderBorderColor,
            spinnerRotationsPerSecond = GameplayContext.spinnerRotationsPerSecond(difficulty.od),
            increaseFirstObjectVisibility = Settings[OsuSettings.ShowFirstApproachCircle],
            playfieldOrNull = playfield,
            pools = pools,
            judgements = this,
            hitPolicy = hitObjects.hitPolicy,
            cursors = cursors
        )

        context.timing.speedMultiplier = speedMultiplier
        return context
    }

    // The state of the gameplay as the attempt starts.
    private fun resetState() {
        if (::history.isInitialized) {
            history.clear()
        }
        onReset()
        isPaused = false
        resetFailure()
        leadOut = 0f
        hideOutroSkipOverlay()
        isDrainingHealth = false
    }

    // Makes the statistics, the rules and the cursors of the attempt once it's prepared, and the overlays over them.
    private fun build() {
        healthProcessor = HealthProcessor(playableBeatmap.difficulty.hp, context.lives, context.canFail, context.healthDrain).apply {
            failConditions = { result, sliderPart -> context.failBehaviorOn(result, sliderPart) }
            onFailed = ::onFail
        }
        scoreProcessor = ScoreProcessor(
            ScoreInfo.migratedMods(mods, parsedBeatmap.difficulty), parsedBeatmap.difficulty, objects.size, parsedBeatmap.maxCombo, hitWindow, healthProcessor
        )

        history = PlayHistory(scoreProcessor, healthProcessor)
        scoreProcessor.hitEvents.bindCollectionChanged { event ->
            judgementMarks?.let { marks -> event.added.forEach(marks::onJudgement) }
        }

        // The storyboard's pass and fail layers follow the health, as osu!lazer's.
        healthProcessor.health.bindValueChanged { backdrop.storyboard?.isPassing = it.newValue >= 0.5f }

        metronome = if (context.enablesMetronome(OsuSettings.metronomeMode)) Metronome() else null

        cursorPresenter = CursorPresenter(
            cursors, context, playfield.cursors,
            showsCursors = showsCursors && context.aimAutomation == null,
            aimPath = context.aimAutomation?.createAimPath(objects.asList(), context.reflectsInput)
        )

        canSkip = skipTime > 1

        buildOverlays()
        val hud = hud

        val replay = replay
        hitObjects.attach(context, events = hud)

        if (replay != null) {
            replayInput = ReplayInputSource(replay, cursors, context.reflectsInput, hud::onGameplayTouchDown)
        }

        breaks = BreakTracker(loaded.breakPeriods, breakOverlay,
            onBreakStart = {
                isDrainingHealth = false
                cursorPresenter.onBreak(true)
                onBreakStart()
                hud.onBreakStateChange(true)
            },
            onBreakEnd = {
                onBreakEnd()
                isDrainingHealth = true
                hud.onBreakStateChange(false)
                cursorPresenter.onBreak(false)
            }
        )
    }

    /**
     * Prepares the replay of the attempt, as osu!lazer's `PrepareReplay`: the player's input is recorded. A
     * [ReplayPlayer] loads or generates the one it plays instead ([replay]).
     *
     * @return Whether the attempt can be played.
     */
    protected open fun prepareReplay(scope: CoroutineScope?): Boolean {
        recorder = ReplayRecorder(loaded)
        return true
    }

    /**
     * The name the score is shown with: the player's.
     */
    protected open fun playerName(): String = OsuSettings.onlineUsername

    // Makes what's shown over the gameplay (the HUD, the break screen, the skip overlay...), once the attempt has its
    // statistics.
    private fun buildOverlays() {
        // Made last: its elements read the attempt as they're made.
        val hud = HUDOverlay(this)
        this.hud = hud

        // Below the HUD and the replay's controls, added over it as the attempt starts: it takes what they don't.
        val input = PlayerInput(
            cursors, cursorPresenter, tree.objectPlayfield, clock,
            context = { context },
            isEnabled = { hasPlayerInput && !isGameOver },
            recorder = recorder,
            onTouchDown = hud::onGameplayTouchDown
        )
        tree.root += input
        this.input = input

        hud.setSkinData(OsuSkin.current.hud)

        if (canSkip) {
            createSkipOverlay()
        }

        val breakOverlay = BreakOverlay(tree.overObjects, healthProcessor, hud)
        breakOverlay.onEnding = ::onBreakEnding
        this.breakOverlay = breakOverlay
        backdrop.breakAnimator = breakOverlay

        replayControls = if (showsReplayControls) createReplayControls() else null
    }

    private fun createSkipOverlay() {
        // In window pixels, the HUD's are scaled.
        val paddingBottom = skipOverlayBottomPadding

        val overlay = SkipOverlay { requestSkip() }
        overlay.x = (-SKIP_OVERLAY_MARGIN).px
        overlay.y = (-paddingBottom / hud.factor - SKIP_OVERLAY_MARGIN).px

        hud += overlay
        skipOverlay = overlay
    }

    // The misses and combo breaks of a replay watched, which its seek bar marks.
    private var judgementMarks: JudgementMarks? = null

    // The results of each object of the replay watched, judged from its frames without playing it, null for a
    // replay a mod generates (which misses nothing) or a play.
    private var simulatedResults: Array<HitObjectResult>? = null

    private fun simulateWatchedReplay() {
        val replay = replay

        if (!showsReplayControls || replay == null || replay.isGenerated || simulatedResults != null) {
            return
        }

        simulatedResults = try {
            ReplaySimulator(playableBeatmap, mods.values.any { it is IModReflectsInput }).simulate(replay)
        } catch (e: Exception) {
            Logger.e(TAG, "Couldn't judge the replay to mark its misses", e)
            null
        }
    }

    // The seek bar's marks: the breaks, under the misses and the combo breaks.
    private fun updateSeekBarMarks(controls: ReplayControls) {
        val marks = ArrayList<SeekBarMark>()
        loaded.breakPeriods.mapTo(marks) { SeekBarMark(it.startTime / 1000, it.endTime / 1000, alpha = 0.35f) }

        judgementMarks?.read { time, kind ->
            marks += SeekBarMark(time, color = if (kind == JudgementMarks.Kind.Miss) MISS_MARK_COLOR else COMBO_BREAK_MARK_COLOR, alpha = 0.9f)
        }

        controls.marks = marks
    }

    // The controls of a replay watched: designed in dp, so they're not in the scaled HUD, added with it in show().
    private fun createReplayControls(): ReplayControls {
        val controls = ReplayControls()

        controls.onPauseToggle = { isPlaybackPaused -> setPlaybackPaused(isPlaybackPaused) }
        controls.onBackgroundBrightnessChanged = backdrop::setBrightness
        controls.updateSeekPosition(elapsedTime, startTime, lastObjectEndTime)
        controls.onSeek = { targetTime -> seekTo(targetTime) }
        judgementMarks = JudgementMarks(objects.asList()).also { marks ->
            simulatedResults?.let(marks::setSimulated)
        }
        updateSeekBarMarks(controls)
        return controls
    }

    //endregion

    //region Starting

    /**
     * Starts gameplay, once the loader is done: the clock follows the music from then on, and the attempt is shown.
     *
     * @param beatmapOffset The offset of the beatmap set, in milliseconds, from its options.
     */
    fun start(beatmapOffset: Int) {
        val music = OsuGame.music

        // The clock follows the music.
        clock.changeSource(MusicClock(music))

        // Ensure user-defined offset has time to be applied.
        clock.userGlobalOffset = OsuSettings.offset / 1000
        clock.userBeatmapOffset = beatmapOffset / 1000f

        // Changing the source took the music's time: back to where the attempt was prepared to start.
        clock.seek(preparedStartTime)
        startTime = clock.time
        hasStarted = true
        furthestTime = Float.NaN

        music.volume = OsuSettings.musicVolume

        clock.start()
        SkinTextures.startPlayTracking()

        onStarted()

        // The skip overlay empties until the intro can't be skipped anymore.
        skipOverlay?.follow(startTime, skipTime - 1f)

        show()
    }

    // Shows the attempt as it starts, its overlays added over the gameplay.
    private fun show() {
        tree.applyPlayfieldSize()
        backdrop.apply()

        replayControls?.defaultBackgroundBrightness = OsuSettings.backgroundBrightness

        // Topmost first: the replay's bar and popups, the HUD, then the replay's gestures, which take every other press,
        // over the cursors' layer.
        val root = tree.root
        hudLayer += hud
        replayControls?.let { root += it.gestureLayer }
        root += hudLayer
        replayControls?.let { root += it }
        PlayerLoader.replaceCurrentScene(this)
    }

    override fun onEnter() {
        super.onEnter()
        backdrop.applyFallbackColor()
    }

    // The scenes after gameplay show the game's background as everywhere else.
    override fun onLeave() {
        super.onLeave()
        backdrop.resetFallbackColor()
    }

    //endregion

    //region Update

    override fun onInputEvent(event: InputEvent): Boolean {
        // The replay controls, the HUD, then the cursors' layer (PlayerInput), through Verktex's routing.
        if (super.onInputEvent(event)) {
            return true
        }

        // Back and the menu key pause the play, or resume it. While the HUD is edited, they're the editor's.
        if (event is KeyboardEvent && (event.isBackPress ||
                event.action == KeyboardEvent.Action.Down && event.key == KeyboardEvent.Key.Menu)) {
            val editor = hudEditor
            when {
                editor != null -> editor.onBackPress()
                isPaused -> resume()
                else -> pause()
            }
            return true
        }
        return false
    }

    // Whether the game was active at the last update.
    private var wasActive = true

    override fun onUpdate(clock: FrameClock) {
        val root = tree.root

        // The playfield follows the size of the window, which is only known after the first layout.
        if (root.bounds.width != lastRootWidth || root.bounds.height != lastRootHeight) {
            lastRootWidth = root.bounds.width
            lastRootHeight = root.bounds.height
            tree.applyPlayfieldSize()
            backdrop.apply()
        }

        failAnimation?.update(clock.elapsedFrameTime)

        // Gameplay doesn't go on unseen: as the game goes to the background, the attempt is told, as osu!lazer's
        // player pauses as the game loses its focus.
        val isActive = Verktex.isActive.value
        if (isActive != wasActive) {
            wasActive = isActive

            if (!isActive && isRunning && !isPaused) {
                onDeactivated()
            }
        }

        if (freezesOnceLaidOut && !hud.isLayoutPending) {
            freezesOnceLaidOut = false
            tree.gameplay.ignoreUpdate = false
            freeze()
        }


        updateProfile.start()
        super.onUpdate(clock)
        updateProfile.end("end")
    }

    // A frame of the gameplay clock, before what lives on it is updated with it (PlayerTree.gameplay): the gameplay
    // steps by the frame-stable amount the clock moved, and the objects judge themselves as they're updated. More
    // frames are processed in an update while it catches up.
    private fun onGameplayFrame(gameplayClock: FrameStableClock) {
        val time = gameplayClock.time

        if (tree.gameplay.isRewinding) {
            furthestTime = time
            rewindStep(time)
            return
        }

        // In a replay that can be seeked, the clock going back by itself (the music's position jumping back) is a
        // rewind to where it went, so the play there is what it was, rather than playing it again over what it judged.
        if (replayControls != null && !furthestTime.isNaN() && time < furthestTime - BACKWARD_JUMP_TOLERANCE &&
            !tree.gameplay.isFastForwarding) {
            Logger.w(TAG, "The clock went back from $furthestTime to $time, rewinding")
            seekTo(time)
            return
        }
        furthestTime = if (furthestTime.isNaN()) time else max(furthestTime, time)

        if (isRunning) {
            input.lastStepTime = Platform.uptimeMillis
        }
        isStepEnding = step(gameplayClock.elapsedFrameTime)
    }

    // The same frame, once what lives on the clock was updated: the objects were judged. The step ends, and the
    // presses of the frame are dropped.
    private fun onGameplayFrameUpdated(gameplayClock: FrameStableClock) {
        if (isStepEnding) {
            isStepEnding = false
            endStep(gameplayClock.elapsedFrameTime)
        }

        val cursors = cursors
        for (i in cursors.indices) {
            cursors[i]!!.reset(input.lastStepTime, gameplayClock.time * 1000)
        }
    }

    // Whether the step of the frame goes on once the objects judged themselves, see endStep().
    private var isStepEnding = false

    // Whether an object of the step starts after the end of the music, which ends the play.
    private var isStepPastMusic = false

    // The start of a step of the gameplay, by dt seconds of its frame-stable clock, before the objects judge
    // themselves. Returns whether the step goes on after (endStep).
    private fun step(dt: Float): Boolean {
        if (!isRunning) {
            return false
        }

        stepProfile.start()
        val time = clock.time

        onStep(dt)
        stepProfile.mark("mode")

        if (!isGameOver) {
            updateRate()
        }

        replayInput?.update(time, dt)
        cursorPresenter.update(time, dt, replay != null, scoreProcessor.combo.value)
        controlPoints.update(time)
        stepProfile.mark("input and cursors")

        if (!isGameOver) {
            breaks.update(time)
        }

        if (hitObjects.areAllJudged) {
            cursorPresenter.onBreak(true)
        }

        if (isDrainingHealth && healthProcessor.drain(dt, hitObjects.distanceToNextObject) && onHealthDepleted()) {
            return false
        }
        stepProfile.mark("breaks and health")

        updateOverlays(dt)
        stepProfile.mark("overlays")

        video.update(time, context.timing.speedMultiplier)
        storyboardSamples?.update(time, tree.gameplay.isFastForwarding)
        stepProfile.mark("video")

        hitObjects.updateFollowPoints(time)
        stepProfile.mark("follow points")

        isStepPastMusic = hitObjects.spawn(time, controlPoints.timingPoint, totalLength, ::onObjectLifetimeStart)
        stepProfile.mark("spawn")
        return true
    }

    // The end of a step, once the objects judged themselves: what follows their judgements.
    private fun endStep(dt: Float) {
        stepProfile.mark("judgement")

        recordHistory()

        updateRestart()

        updateMetronomeAndMuted()

        if (updateEnd(dt, isStepPastMusic)) {
            return
        }
        updateSkip()

        stepProfile.end("end")
    }

    // What follows the gameplay over it, by a step of deltaTime seconds.
    private fun updateOverlays(deltaTime: Float) {
        replayControls?.let { controls ->
            if (judgementMarks?.hasChanged == true) {
                updateSeekBarMarks(controls)
            }
        }

        val seekTarget = if (isFastForwarding) seekTarget else Float.NaN
        replayControls?.updateSeekPosition(elapsedTime, startTime, lastObjectEndTime, seekTarget)

        updateHudAndAnimations(deltaTime)
    }

    private fun updateHudAndAnimations(deltaTime: Float) {
        hud.onGameplayUpdate(this, deltaTime)
        breakOverlay.update(deltaTime)
    }

    // Follows the rate of the mods changing it over time and of the replay controls.
    private fun updateRate() {
        val modRate = rateAdjustingMods.calculateRate((clock.time * 1000).toDouble())
        val replayRate = replayControls?.rate ?: 1f
        val speedMultiplier = modRate * replayRate

        if (speedMultiplier != context.timing.speedMultiplier) {
            setSpeedMultiplier(speedMultiplier)
            video.setPlaybackSpeed(speedMultiplier)

            val music = OsuGame.music
            music.speed = modRate
            music.setPitchRate(replayRate)
        }
    }

    private fun setSpeedMultiplier(speedMultiplier: Float) {
        context.timing.speedMultiplier = speedMultiplier
        clock.rate = speedMultiplier
    }

    private fun onObjectLifetimeStart() {
        isDrainingHealth = true
    }

    // The metronome, and the volume of the music under Muted.
    private fun updateMetronomeAndMuted() {
        val musicVolume = context.musicVolumeAt(scoreProcessor.combo.value)

        metronome?.takeUnless { isFastForwarding }?.let {
            it.update(clock.time, controlPoints.timingPoint)

            // The metronome is heard as the music isn't.
            if (musicVolume != null) {
                it.setVolume(1 - musicVolume)
            }
        }

        if (clock.time >= 0 && musicVolume != null) {
            OsuGame.music.volume = OsuSettings.musicVolume * musicVolume
        }
    }

    // Ends the attempt two seconds after its last object is judged, or once an object starts after the music. While
    // the storyboard shown goes on, the attempt waits for it to end, which the outro's skip overlay skips, as
    // osu!lazer's player waits for its storyboard. Returns whether the step ends there, as the HUD editor plays the
    // attempt again.
    private fun updateEnd(dt: Float, isPastMusic: Boolean): Boolean {
        val isJudged = hitObjects.areAllJudged
        val waitsForOutro = !isGameOver && !isOutroSkipped && waitsForStoryboardOutro && backdrop.storyboard?.hasEnded == false

        if (isPastMusic || (!isGameOver && isJudged && leadOut > 2 && !waitsForOutro)) {
            if (onCompleted()) {
                return true
            }

            finish()
        } else if (isJudged) {
            isDrainingHealth = false
            leadOut += dt

            if (waitsForOutro && leadOut > 2 && outroSkipOverlay == null) {
                showOutroSkipOverlay()
            }
        }

        return false
    }

    // Offers to skip the storyboard's outro, emptying until it ends.
    private fun showOutroSkipOverlay() {
        val storyboard = backdrop.storyboard ?: return
        val endTime = storyboard.lastEventEndTime?.let { (it / 1000).toFloat() } ?: return

        val overlay = SkipOverlay {
            // The next step ends the attempt.
            if (!isPaused) {
                SkinSounds.get("menuhit")?.play()
                hideOutroSkipOverlay()
                isOutroSkipped = true
            }
        }
        overlay.x = (-SKIP_OVERLAY_MARGIN).px
        overlay.y = (-skipOverlayBottomPadding / hud.factor - SKIP_OVERLAY_MARGIN).px
        overlay.follow(clock.time, endTime)

        hud += overlay
        outroSkipOverlay = overlay
    }

    private fun hideOutroSkipOverlay() {
        outroSkipOverlay?.hide()
        outroSkipOverlay = null
        isOutroSkipped = false
    }

    /**
     * Plays the attempt again from its start, as the HUD editor does once it ends.
     */
    protected fun restartInPlace() {
        clock.seek(startTime)
        furthestTime = Float.NaN
        prepare(null, loadBeatmapSkin = false)
        backdrop.apply()
        scoreProcessor.reset()
        healthProcessor.reset()
        history.clear()
        performancePoints.value = 0.0
        skip(force = true)
    }

    //endregion

    //region Skipping

    // The intro can't be skipped once it's over, as the skip overlay hides itself.
    private fun updateSkip() {
        if (canSkip && clock.time > skipTime - 1f) {
            onSkipEnded()
            canSkip = false
            skipOverlay = null
        }
    }

    /**
     * Takes the skip overlay away, as the intro was skipped.
     */
    protected fun hideSkipOverlay() {
        skipOverlay?.hide()
        skipOverlay = null
    }

    /**
     * The skip overlay was pressed: skips, or in multiplayer asks the room to.
     */
    fun requestSkip() {
        if (!canSkip || isGameOver || isFinished) {
            return
        }

        performSkipRequest()
    }

    /**
     * Skips as the skip overlay was pressed. A [MultiplayerPlayer] asks the room instead.
     */
    protected open fun performSkipRequest() {
        canSkip = false
        hideSkipOverlay()
        skip()
    }

    /**
     * Skips the intro, to the time before the first object, while it can be skipped.
     */
    fun skip() {
        skip(force = false)
    }

    private fun skip(force: Boolean) {
        onSkipEnded()

        if (clock.time > skipTime - 1f && !force) {
            return
        }

        SkinSounds.get("menuhit")?.play()

        val difference = skipTime - clock.time
        clock.seek(skipTime)

        canSkip = false
        updateHudAndAnimations(difference)
        video.seekTo(elapsedTime)
        hideSkipOverlay()
    }

    //endregion

    //region Ending

    // Ends the attempt once its objects are judged: its replay is saved and the loader shows its results.
    private fun finish() {
        stop()
        hitObjects.clear()

        finishedScore = populateScore()

        onFinishing()

        val replayPath = saveReplay()
        tree.resetPlayfieldSize()
        loader.onPlayerFinished(this, replayPath)
    }

    // Stops the attempt: nothing of it is updated nor plays anymore.
    private fun stop() {
        if (!isFinished) {
            logPoolMisses()
        }
        isFinished = true

        hitObjects.stopLoopingSamples()
        storyboardSamples?.stop()
        video.cancelLoading()
    }

    /**
     * Ends this attempt as the play is left: nothing of it is updated nor plays anymore, and what was added over the
     * gameplay is taken out. Its video is released by [dispose], once the scene isn't shown anymore.
     */
    internal fun leave() {
        stop()
        hitObjects.clear()

        backdrop.removeBorder()

        if (::hud.isInitialized) {
            hud.removeSelf()
        }
        hudLayer.removeSelf()
        replayControls?.gestureLayer?.removeSelf()
        replayControls?.removeSelf()

        tree.resetPlayfieldSize()
    }

    /**
     * Lets this attempt go as another one replaces it, from the pause menu: nothing of it plays anymore.
     */
    internal fun release() {
        stop()
        clock.changeSource(null)
    }

    /**
     * Releases what this scene holds once it isn't shown anymore: its video.
     */
    internal fun dispose() {
        video.release()
    }

    // What the pools had to create while playing, each a stall: the pools should be filled with it beforehand.
    private fun logPoolMisses() {
        SkinTextures.stopPlayTracking()

        if (::pools.isInitialized) {
            Logger.i(TAG, "Created while playing: " + pools.missSummary() + ", " + hitObjects.missSummary() + ", textures: " + SkinTextures.loadsWhilePlaying)
        }
    }

    /**
     * Saves the replay recorded with the statistics of the attempt, in the scores folder.
     *
     * @return The file it was saved to, null when nothing was recorded.
     */
    fun saveReplay(): String? {
        val recorder = recorder ?: return null
        val path = GameFolders.scorePath + Replay.newFilename(loaded.beatmapInfo)

        recorder.save(score, path)
        return path
    }

    /**
     * The score of the attempt so far, as osu!lazer's `Player` populates its `ScoreInfo`.
     *
     * @param replayFilename The name of its replay in the scores folder, empty when it has none.
     */
    fun populateScore(replayFilename: String = ""): ScoreInfo = scoreProcessor.populateScore(
        playerName, Clock.System.now().toEpochMilliseconds(), loaded.beatmapInfo.md5, replayFilename, healthProcessor.isAlive
    )

    /**
     * Saves the replay of a failed attempt, as osu!lazer's `FailOverlay` does, its objects not judged counted as
     * misses, and its score when it has one.
     *
     * @return Whether it was saved: only a recorded one is, see [canSaveFailedReplay].
     */
    fun saveFailedReplay(): Boolean {
        val recorder = recorder

        if (recorder == null) {
            Toasts.showLong(Res.string.message_save_replay_failed)
            return false
        }

        hitObjects.skipUnjudged { id ->
            scoreProcessor.applyObject(JudgementResult.Miss, endCombo = false)
        }

        val filename = Replay.newFilename(loaded.beatmapInfo)
        val score = populateScore(filename)
        recorder.save(score, GameFolders.scorePath + filename)

        if (score.totalScore > 0) {
            val scoreInfo = score.toStoredScore()

            OsuGame.scope.launch {
                try {
                    DatabaseManager.scoreInfoTable.insertScore(scoreInfo)
                } catch (e: Exception) {
                    Logger.e(TAG, "Failed to save score to database", e)
                }
            }
        }

        Toasts.showLong(Res.string.message_save_replay_successful)
        return true
    }

    //endregion

    //region Pausing and failing

    /**
     * Pauses the gameplay under the pause menu, unless the mode takes the back press ([onBackPressed]). Once the game is
     * over, it finishes the fail animation instead.
     */
    override fun pause() {
        // The HUD editor holds the play while it's open.
        if (isPaused || hudEditor != null) {
            return
        }

        if (onBackPressed()) {
            return
        }

        if (isGameOver) {
            // Finishes the fail animation now.
            OsuGame.music.setFrequencyForcefully(FailAnimationContainer.MIN_FREQUENCY)
            return
        }

        hitObjects.stopLoopingSamples()

        if (context.aimAutomation == null && hasPlayerInput) {
            releaseInput()
        }

        freezeGameplay()
        showPauseMenu(isFail = false)
    }

    /**
     * Resumes the gameplay, from the pause menu. Once the game is over, it leaves the play.
     */
    fun resume() {
        if (!isPaused) {
            return
        }

        unfreeze()
        isPaused = false

        if (isGameOver) {
            loader.quit()
            return
        }

        if (!clock.isRunning && replayControls?.isPlaybackPaused != true) {
            clock.start()
            video.resume()
            hitObjects.playLoopingSamples()
        }
    }

    // Stops the gameplay where it is, as it's paused or failed.
    private fun freezeGameplay() {
        video.pause()
        storyboardSamples?.stop()
        clock.pause()
        isPaused = true
        freeze()
    }

    // Not failed, as the attempt starts or a replay is seeked.
    private fun resetFailure() {
        isGameOver = false
        failBehavior = null
        hasFailed = false
    }

    // Called once health ran out and no life is left: the play fails, though it goes on in multiplayer
    // (keepsPlayingOnFail). Returns whether the step ends there.
    private fun onHealthDepleted(): Boolean {
        if (keepsPlayingOnFail) {
            if (!hasFailed) {
                Toasts.show("You failed but you can continue playing.")
            }
            hasFailed = true
            return false
        }

        gameOver()
        return true
    }

    /**
     * Fails the play when a mod's fail condition is met by a judgement, see [IModHasFailCondition], as told by the
     * [HealthProcessor]. A restart happens in the next step ([updateRestart]), as the objects of this one are judged.
     */
    private fun onFail(behavior: IModHasFailCondition.FailBehavior) {
        failBehavior = behavior

        if (behavior == IModHasFailCondition.FailBehavior.Fail) {
            healthProcessor.changeHealth(-1.0f)
            gameOver()
        }
    }

    // Starts the play again when a mod's fail condition asked for it, see onFail.
    private fun updateRestart() {
        if (failBehavior != IModHasFailCondition.FailBehavior.Restart || isGameOver) {
            return
        }

        gameOver()

        if (retriesOnFailCondition) {
            loader.retry()
        }
    }

    // The game over: the fail animation, then the fail menu over the frozen gameplay, unless the mode takes it
    // (onGameOver) or a mod's fail condition restarts the play.
    private fun gameOver() {
        if (isGameOver) {
            return
        }
        isGameOver = true

        if (hasPlayerInput) {
            releaseInput()
        }

        // A match ends there for the player.
        if (onGameOver()) {
            return
        }

        hitObjects.stopLoopingSamples()

        if (failBehavior == IModHasFailCondition.FailBehavior.Restart) {
            freezeGameplay()
            return
        }

        SkinSounds.get("failsound")?.play()
        isDrainingHealth = false

        playFailAnimation {
            freezeGameplay()
            showPauseMenu(isFail = true)
        }
    }

    /**
     * Releases the player's cursors, as the gameplay stops taking them.
     */
    private fun releaseInput() {
        if (::input.isInitialized) {
            input.releaseAll()
        }
    }

    /**
     * Stops updating with the gameplay, frozen.
     */
    private fun freeze() {
        ignoreUpdate = true
        hud.ignoreUpdate = true
    }

    /**
     * Updates with the gameplay again, the menu shown gone.
     */
    private fun unfreeze() {
        freezesOnceLaidOut = false
        tree.gameplay.ignoreUpdate = false
        ignoreUpdate = false
        hud.ignoreUpdate = false

        shownMenu?.hide()
        shownMenu = null
    }

    /**
     * Shows the pause menu, or the fail one. Each is made the first time it's shown, then kept.
     */
    private fun showPauseMenu(isFail: Boolean) {
        val menu = if (isFail) {
            failOverlay ?: FailOverlay(this).also { failOverlay = it }
        } else {
            pauseOverlay ?: PauseOverlay(this).also { pauseOverlay = it }
        }

        shownMenu = menu
        menu.show()
    }

    //endregion

    //region HUD editor

    /**
     * Opens the HUD editor over the HUD, as osu!lazer's skin editor: from the pause menu, over the paused play, whose
     * gameplay stays frozen while the HUD updates, or as an [EndlessPlayer] starts, which plays on below it.
     */
    fun openHUDEditor() {
        if (hudEditor != null || isGameOver) {
            return
        }

        shownMenu?.hide()
        shownMenu = null

        // Only the gameplay stays frozen while paused: the HUD and the editor update.
        ignoreUpdate = false
        hud.ignoreUpdate = false
        tree.gameplay.ignoreUpdate = isPaused

        val editor = HUDEditorOverlay(hud, onClosed = ::onHUDEditorClosed)
        hudEditor = editor
        editor.open()
    }

    /**
     * Called once the HUD editor was closed: a paused play shows its pause menu again.
     */
    protected open fun onHUDEditorClosed() {
        hudEditor = null
        tree.gameplay.ignoreUpdate = false

        if (isPaused) {
            // Frozen once the HUD, laid out again, applied its default layout, which waits for its elements' sizes.
            tree.gameplay.ignoreUpdate = true
            freezesOnceLaidOut = true
            showPauseMenu(isFail = false)
        }
    }

    //endregion

    //region Pausing and failing

    /**
     * Plays the fail animation, which calls [onFinished] once it ends.
     */
    private fun playFailAnimation(onFinished: () -> Unit) {
        failAnimation = FailAnimationContainer(
            OsuGame.music, tree.objectPlayfield, tree.behindObjects, context.timing.speedMultiplier,
            onSpeedChanged = video::setPlaybackSpeed,
            onFinished = {
                failAnimation = null
                onFinished()
            }
        )
    }

    /**
     * Pauses or resumes the playback of the replay watched, from its controls.
     */
    internal fun setPlaybackPaused(isPlaybackPaused: Boolean) {
        if (isPlaybackPaused) {
            clock.pause()
            hitObjects.stopLoopingSamples()
            video.pause()
        } else if (!isPaused) {
            if (!clock.isRunning) {
                clock.start()
            }
            hitObjects.playLoopingSamples()
            video.resume()
        }
    }

    //endregion

    //region Seeking

    /**
     * Seeks the replay watched to [targetTimeSeconds], from its controls, as osu!lazer's replays seek: the attempt is
     * played to the target a frame-stable step at a time and without being heard, forward, or for a target behind it
     * backwards, its objects reverting their judgements and its rules going back to what they kept then (the
     * [history]) as the time goes back past them. A rewind goes back to before the objects whose judgement wasn't
     * over at the target (a slider being followed, a spinner being spun), whose state can't be taken back halfway,
     * then plays forward to the target from there. What it shows at the target is what it would show had it been
     * watched there, the objects having judged the replay's frames on the way.
     */
    internal fun seekTo(targetTimeSeconds: Float) {
        if (replayControls == null || isFinished) {
            return
        }

        // From the start of the play, its intro included.
        val target = targetTimeSeconds.coerceIn(startTime, lastObjectEndTime)
        val gameplay = tree.gameplay

        if (!gameplay.isFastForwarding && !gameplay.isRewinding) {
            playsAfterSeek = clock.isRunning
            clock.pause()
            video.pause()
            storyboardSamples?.stop()
            hitObjects.stopLoopingSamples()
        }

        scoreProcessor.isMuted = true
        seekTarget = target

        // Already going back: it goes as far back as the new target needs, then forward to it.
        if (gameplay.isRewinding) {
            rewindTarget = min(rewindTarget, rewindTimeFor(target))
            gameplay.rewind(rewindTarget, ::onRewound)
            return
        }

        gameplay.cancelFastForward()

        // Behind where the play got: the clock may already be behind it, gone back by itself.
        val playedTime = if (furthestTime.isNaN()) clock.time else max(furthestTime, clock.time)

        if (target < playedTime) {
            beginRewind(target)
        } else {
            gameplay.fastForward(target) { onSeekEnded(target) }
        }
    }

    /**
     * Whether gameplay started ([start]), its clock following the music: the loader may still show before.
     */
    internal var hasStarted = false
        private set

    // The furthest time the play got to since the clock was last seeked, in seconds, NaN before its first frame since:
    // a clock behind it went back.
    private var furthestTime = Float.NaN

    // Where the seek going on goes, in seconds, which the seek bar shows until the play is there. NaN once there.
    private var seekTarget = Float.NaN

    /**
     * Whether a seek is going on, see [seekTo].
     */
    internal val isSeeking: Boolean
        get() = !seekTarget.isNaN()

    /**
     * The state of the play's rules, for the log: its time, score, combo, counts, hits kept and health.
     */
    internal fun describeRules() = buildString {
        val score = scoreProcessor
        append("time=${clock.time} score=${score.totalScore.value} combo=${score.combo.value}/${score.highestCombo.value}")
        append(" 300=${score.hit300.value} 100=${score.hit100.value} 50=${score.hit50.value} miss=${score.misses.value}")
        append(" ticks=${score.sliderTickHits} ends=${score.sliderEndHits} events=${score.hitEvents.size}")
        append(" offsets=${score.hitOffsets.size} ur=${score.unstableRate.value} health=${healthProcessor.health.value}")

        append(" marked=${judgementMarks?.count ?: 0}")
    }

    // Where the rewind going on goes back to, in seconds, before playing forward to the seek's target.
    private var rewindTarget = Float.NaN

    // What the rules kept at each step of a replay that can be seeked, which a rewind goes back to.
    private lateinit var history: PlayHistory

    // Records the rules at the step just judged, for a rewind to go back to.
    private fun recordHistory() {
        if (replayControls != null && ::history.isInitialized) {
            history.record(clock.time, performancePoints.value, isDrainingHealth)
        }
    }

    // Starts going back to a time the play can go forward to target from.
    private fun beginRewind(target: Float) {
        rewindTarget = rewindTimeFor(target)

        hitObjects.beginRewind()
        playfield.particles.clear()
        storyboardSamples?.stop()

        tree.gameplay.rewind(rewindTarget, ::onRewound)
    }

    // Where a rewind for a seek to target goes back to: before the objects whose judgement wasn't over then, at a step
    // the history recorded, from which the play goes forward as it went.
    private fun rewindTimeFor(target: Float): Float {
        var time = target

        while (true) {
            val objectsTime = hitObjects.rewindTimeFor(time)
            val stepTime = history.stepTimeAt(objectsTime)

            // Before the first step, the play starts over.
            if (stepTime.isNaN() || stepTime == objectsTime) {
                return objectsTime
            }
            time = stepTime
        }
    }

    // A frame of the rewind, at time: the objects show what they showed then, without judging, and the rules go
    // back to what they kept.
    private fun rewindStep(time: Float) {
        hitObjects.rewindTo(time)
        hitObjects.updateFollowPoints(time)
        restoreHistory(time)
        storyboardSamples?.update(time, isFastForwarding = true)
        updateOverlays(0f)
    }

    private fun restoreHistory(time: Float) {
        val step = history.restore(time)
        performancePoints.value = step?.performancePoints ?: 0.0
        isDrainingHealth = step?.isDrainingHealth ?: false
    }

    // The rewind is back where the play can go forward from to the seek's target: every part of the attempt is put
    // as it was then, and the objects judge themselves again.
    private fun onRewound() {
        val time = clock.time

        restoreHistory(time)
        resetFailure()
        leadOut = 0f
        hideOutroSkipOverlay()

        controlPoints.seekTo(time * 1000)
        hitObjects.endRewind(time, controlPoints.timingPoint)

        breaks.rewindTo(time)
        hud.onBreakStateChange(false)
        cursorPresenter.onBreak(false)
        hud.onSeek()

        // The cursors are left as the replay has them then, held or not, without a press to judge.
        for (cursor in cursors) {
            cursor?.reset(Platform.uptimeMillis, time * 1000)
        }
        replayInput?.seekTo(time)
        cursorPresenter.seekTo(time)
        for (cursor in cursors) {
            cursor?.reset(Platform.uptimeMillis, time * 1000)
        }

        // What the triggers played is dropped, the fast-forward plays them again from here.
        backdrop.storyboard?.reapply()
        storyboardSamples?.reset()

        val target = seekTarget
        tree.gameplay.fastForward(target) { onSeekEnded(target) }
    }

    // The play is at the target of a seek: the music and the video follow from there.
    private fun onSeekEnded(target: Float) {
        scoreProcessor.isMuted = false
        seekTarget = Float.NaN

        // The rate of the mods at the target may differ from the current one, and FrameStableClock.seek() subtracts
        // (userGlobalOffset * rate) from the position of the music, so the rate is updated first.
        if (rateAdjustingMods.isNotEmpty()) {
            val speedMultiplier = rateAdjustingMods.calculateRate(target * 1000.0) * (replayControls?.rate ?: 1f)

            if (speedMultiplier != context.timing.speedMultiplier) {
                setSpeedMultiplier(speedMultiplier)
            }
        }

        clock.seek(target)
        furthestTime = target
        video.seekTo(target)

        // Back in the intro, it can be skipped again; past it, the next step takes the skip overlay away.
        if (!canSkip && skipTime > 1 && target < skipTime - 1f) {
            canSkip = true
            createSkipOverlay()
            skipOverlay?.follow(startTime, skipTime - 1f)
        }

        if (playsAfterSeek && replayControls?.isPlaybackPaused != true && !isPaused) {
            clock.start()
            video.resume()
            hitObjects.playLoopingSamples()
        }
    }

    //endregion

    //region Judgements

    override val combo: Int
        get() = scoreProcessor.combo.value

    override val isJudging: Boolean
        get() = isRunning && !tree.gameplay.isRewinding

    // Silent while it's played forward or backwards to a seek's target.
    override val isFastForwarding: Boolean
        get() = tree.gameplay.isFastForwarding || tree.gameplay.isRewinding

    override fun onCircleJudged(id: Int, hitOffset: Float, position: Vec2, endCombo: Boolean): ShownJudgement? {
        val cursorId = if (isCursorTracked) cursorPresenter.nearestCursor(position.x, position.y) else -1

        if (cursorId >= 0 && cursorPresenter.overlays.isNotEmpty()) {
            cursorPresenter.followCursor(cursorId)
        }

        val result = HitJudging.judge(hitOffset, hitWindow)
        val event = hitEvent(id, HitObjectType.Normal, result, null, hitOffset, position, cursorId)

        return applyResult(event, endCombo)
    }

    override fun onSliderPartJudged(id: Int, part: SliderPart, isHit: Boolean, position: Vec2): ShownJudgement? {
        val cursorId = followSliderCursor(position, isHeadHit = isHit && part == SliderPart.Head)

        val result = if (isHit) JudgementResult.Great else JudgementResult.Miss

        // A missed part only breaks the combo.
        if (!isHit) {
            healthProcessor.applyResult(result, part)
        } else {
            backdrop.storyboard?.triggers?.onHitObjectHit()
        }

        val aimCursorId = if (part == SliderPart.Head) cursorId else -1
        return scoreProcessor.applySliderPartResult(hitEvent(id, HitObjectType.Slider, result, part, 0f, position, aimCursorId))
    }

    override fun onSliderJudged(id: Int, result: JudgementResult, position: Vec2, endCombo: Boolean, isTracked: Boolean): ShownJudgement? {
        followSliderCursor(position, isHeadHit = false)

        val event = hitEvent(id, HitObjectType.Slider, result, null, 0f, position, -1)

        // The whole slider was missed.
        if (result == JudgementResult.Miss) {
            return applyResult(event, endCombo)
        }

        // The slider end is registered before the pp is, which reads the count of slider ends hit.
        return applyResult(event, endCombo, isTracked, sliderTail = true)
    }

    override fun onSliderEnd(id: Int) {
        onTrackingSliders(false)
    }

    override fun onTrackingSliders(isTrackingSliders: Boolean) {
        cursorPresenter.onTrackingSliders(isTrackingSliders)
    }

    override fun onSpinnerStart(id: Int) = Unit

    override fun onHitSamplesPlayed(samples: List<GameplayHitSampleInfo>) {
        val triggers = backdrop.storyboard?.triggers ?: return
        triggers.onHitSamplesPlayed(samples.mapNotNull { it.hitSampleInfo as? BankHitSampleInfo })
    }

    override fun onSpinnerSpin(health: Float) {
        scoreProcessor.applySpinnerRotation()
        healthProcessor.applySpinnerHealth(health)
    }

    override fun onSpinnerBonus(health: Float) {
        scoreProcessor.applySpinnerBonus()
        healthProcessor.applySpinnerHealth(health)
    }

    override fun onSpinnerJudged(id: Int, result: JudgementResult, endCombo: Boolean, spins: Int): ShownJudgement? {
        val position = playableBeatmap.hitObjects.objects[id].position
        return applyResult(hitEvent(id, HitObjectType.Spinner, result, null, 0f, position, -1), endCombo)
    }

    override fun registerAccuracy(type: HitObjectType?, acc: Double) {
        scoreProcessor.applyHitOffset(type!!, acc)
    }

    // Applies the result of an object judged as a whole: to the score and to the health,
    // whose mods' fail conditions may fail the attempt. Once the game is over, nothing is judged anymore.
    private fun applyResult(
        event: HitEvent,
        endCombo: Boolean,
        incrementCombo: Boolean = true,
        sliderTail: Boolean = false
    ): ShownJudgement {
        if (isGameOver) {
            return ShownJudgement.Miss
        }

        val judgement = scoreProcessor.applyResult(event, endCombo, incrementCombo, sliderTail)

        if (event.isHit) {
            backdrop.storyboard?.triggers?.onHitObjectHit()
        }

        healthProcessor.applyResult(event.result, sliderPart = null)
        updatePerformance(event.objectId)

        return judgement
    }

    // The judgement of object [id], whose aim is told when [cursorId] hit it (-1 for none): how far from its center
    // the cursor was.
    private fun hitEvent(
        id: Int,
        type: HitObjectType,
        result: JudgementResult,
        sliderPart: SliderPart?,
        timeOffset: Float,
        position: Vec2,
        cursorId: Int
    ): HitEvent {
        val cursorPosition = if (cursorId >= 0 && result != JudgementResult.Miss) {
            context.cursor(cursorId).getLatestNonUpEvent()?.playfieldPosition
        } else {
            null
        }
        val objectRadius = parsedBeatmap.hitObjects.objects[id].gameplayRadius.toFloat()

        return HitEvent(id, type, result, sliderPart, timeOffset, position, cursorPosition, objectRadius)
    }

    // A mod aiming for the player moves its own cursor rather than using real touch input, so real touch events
    // (e.g. a resting finger) must not be taken as the position of the cursor.
    private val isCursorTracked: Boolean
        get() = context.aimAutomation == null

    // Makes the overlays (Flashlight's area) follow the cursor nearest to a part of a slider judged, returning it when
    // it's needed for the aim of a slider head hit, -1 otherwise or for none.
    private fun followSliderCursor(position: Vec2, isHeadHit: Boolean): Int {
        val isCursorTracked = isCursorTracked
        val isFollowingCursor = cursorPresenter.overlays.isNotEmpty() && isCursorTracked

        if (!isFollowingCursor && !(isHeadHit && isCursorTracked)) {
            return -1
        }

        val cursorId = cursorPresenter.nearestCursor(position.x, position.y)

        if (isFollowingCursor && cursorId >= 0) {
            cursorPresenter.followCursor(cursorId)
        }

        return if (isHeadHit) cursorId else -1
    }

    //endregion

    //region Modes

    /**
     * Whether the cursors are shown: a replay's always are, the player's when the settings show them.
     */
    protected open val showsCursors: Boolean
        get() = Settings[OsuSettings.ShowCursor]

    /**
     * Whether the cursors follow the player's input, which is released as the attempt pauses or fails: not when a
     * replay is played.
     */
    internal open val hasPlayerInput: Boolean
        get() = true

    /**
     * Whether the controls of a replay (playback, rate, seeking) are made.
     */
    protected open val showsReplayControls: Boolean
        get() = false

    /**
     * Whether the input's historical moves are dispatched while playing: only worth their cost for the player's
     * cursors, without a mod aiming.
     */
    internal open val dispatchesHistoricalMoves: Boolean
        get() = context.aimAutomation == null

    /**
     * Whether the attempt goes on once its health ran out, as in multiplayer: it failed, its score isn't submitted.
     */
    internal open val keepsPlayingOnFail: Boolean
        get() = false

    /**
     * Whether a mod's fail condition restarting the attempt retries it.
     */
    internal open val retriesOnFailCondition: Boolean
        get() = true

    /**
     * How far above the bottom of the HUD the skip overlay is, in window pixels.
     */
    protected open val skipOverlayBottomPadding: Float
        get() = 0f

    /**
     * Whether the results wait for the storyboard's outro, which can be skipped. A match's don't.
     */
    protected open val waitsForStoryboardOutro: Boolean
        get() = true

    /**
     * Called once the attempt is loaded, by the loader: it's ready to start.
     */
    internal open fun onLoaded() {
        loader.isReadyToStart = true
    }

    /**
     * Called as the game goes to the background while the attempt runs. Pauses it by default.
     */
    internal open fun onDeactivated() = pause()

    /**
     * Called as back is pressed, before pausing.
     *
     * @return Whether it was taken instead: the attempt isn't paused then.
     */
    internal open fun onBackPressed(): Boolean = false

    /**
     * Called as the game is over, after the input is released.
     *
     * @return Whether it was taken: the attempt neither fails nor restarts then.
     */
    internal open fun onGameOver(): Boolean = false

    /**
     * Called as the attempt ends with its objects judged, before it's finished.
     *
     * @return Whether it was taken: the attempt isn't finished then.
     */
    protected open fun onCompleted(): Boolean = false

    /**
     * Called as the attempt's state starts afresh: as it's loaded, and played again in place.
     */
    protected open fun onReset() = Unit

    /**
     * Called once the attempt started, shown.
     */
    protected open fun onStarted() = Unit

    /**
     * Called at each step of the gameplay, by [dt] seconds.
     */
    protected open fun onStep(dt: Float) = Unit

    /**
     * Called as a break starts.
     */
    protected open fun onBreakStart() = Unit

    /**
     * Called as a break ends.
     */
    protected open fun onBreakEnd() = Unit

    /**
     * Called as the break screen starts going away, before the break ends.
     */
    protected open fun onBreakEnding() = Unit

    /**
     * Called as the intro can't be skipped anymore, or is skipped.
     */
    protected open fun onSkipEnded() = Unit

    /**
     * Called as the attempt finishes, before its replay is saved.
     */
    protected open fun onFinishing() = Unit

    /**
     * Shows the results of the attempt finished, its recording saved to [replayPath] (null when nothing was
     * recorded). Called by the loader.
     */
    internal open fun showResults(replayPath: String?) {
        val scene = createResults(replayPath) ?: return

        loader.resultsScene = scene
        OsuGame.music.volume = 0.2f
        PlayerLoader.replaceCurrentScene(scene)
    }

    /**
     * The results the attempt shows once it ends, as osu!lazer's `Player.CreateResults`: the score just played, which
     * is saved and submitted ([SoloResultsScene]).
     */
    protected open fun createResults(replayPath: String?): ResultsScene? =
        SoloResultsScene(loader, score, loaded.beatmapInfo, OsuGame.music, replayPath, loaded.parsedBeatmap.md5)

    /**
     * Leaves the attempt's scene, once the loader left the play: back to the scene before it, the preview of the
     * selected beatmap playing again.
     */
    internal open fun performExit() {
        resumePreview()
        SkinSounds.get("failsound")?.stop()
        PlayerLoader.returnToPreviousScene()
        dispose()

        // Resume difficulty calculation.
        DifficultyCalculationManager.calculateDifficulties()
    }

    // Plays the preview of the selected beatmap again as the play is left, from where the music was.
    private fun resumePreview() {
        val selectedBeatmap = BeatmapSelection.beatmap

        if (selectedBeatmap != null && Settings[OsuSettings.PlayMusicPreview]) {
            OsuGame.music.resumePreviewAfterPlay(selectedBeatmap, elapsedTime * 1000)
        }
    }

    //endregion

    //region State for the HUD

    private fun updatePerformance(objectId: Int) {
        performance.update(objectId, scoreProcessor, performancePoints, isEditingHUD = hudEditor != null)
    }

    /**
     * The time that gameplay started relative to the start of the beatmap, in seconds.
     */
    override val initialStartTime: Float
        get() = startTime

    /**
     * The current elapsed time relative to the start of the beatmap, in seconds.
     */
    override val elapsedTime: Float
        get() = clock.time

    //endregion

    companion object {
        const val CursorCount = Replay.CursorCount

        private const val TAG = "Player"

        // How long the silent track played in place of music that can't be played lasts past the last object, in
        // seconds: lazer's 1 second, and the lead out of 2 seconds the attempt ends after.
        private const val VIRTUAL_TRACK_EXCESS = 3f


        // How far the clock of a replay that can be seeked can go back by itself before it's rewound, in seconds: less
        // is jitter, which the objects judged never come back for.
        private const val BACKWARD_JUMP_TOLERANCE = 0.05f

        // The skip overlay's distance from the bottom right corner of the HUD.
        private const val SKIP_OVERLAY_MARGIN = 20f

        // The seek bar's marks of the misses and of the combo breaks.
        private val MISS_MARK_COLOR = Colors.Red500
        private val COMBO_BREAK_MARK_COLOR = Colors.Amber400
    }
}
