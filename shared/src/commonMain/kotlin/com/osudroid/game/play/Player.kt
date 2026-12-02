package com.osudroid.game.play

import com.osudroid.OsuGame
import com.osudroid.audio.MusicClock
import com.osudroid.beatmaps.DroidPlayableBeatmap
import com.osudroid.beatmaps.HitWindow
import com.osudroid.beatmaps.constants.BeatmapCountdown
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.game.Cursor
import com.osudroid.game.GameplayContext
import com.osudroid.game.Playfield
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayRequest
import com.osudroid.game.objects.GameplayPools
import com.osudroid.game.objects.PoolSizes
import com.osudroid.game.replay.ReplayControls
import com.osudroid.game.rules.HealthProcessor
import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.math.MathUtils
import com.osudroid.mods.IModApplicableToTrackRate
import com.osudroid.mods.IModShiftsPitch
import com.osudroid.multiplayer.Multiplayer
import com.osudroid.resources.Res
import com.osudroid.scoring.Statistic
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.skinning.OsuSkin
import com.osudroid.ui.v2.SkinSounds
import com.osudroid.ui.v2.SkinTextures
import com.osudroid.ui.v2.game.BreakOverlay
import com.osudroid.ui.v2.game.ComboBurst
import com.osudroid.ui.v2.game.Countdown
import com.osudroid.ui.v2.game.FailOverlay
import com.osudroid.ui.v2.game.GameplayMenuOverlay
import com.osudroid.ui.v2.game.GameplayPlayfield
import com.osudroid.ui.v2.game.PauseOverlay
import com.osudroid.ui.v2.game.PlayIntro
import com.osudroid.ui.v2.game.SkipOverlay
import com.osudroid.ui.v2.hud.GameplayState
import com.osudroid.ui.v2.hud.HUDOverlay
import com.osudroid.ui.v2.hud.elements.HUDLeaderboard
import com.osudroid.utils.calculateRate
import com.osudroid.utils.currentTimeMillis
import com.osudroid.utils.updateThread
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.time.SongClock
import com.reco1l.verktex.time.Stopwatch
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.math.max
import kotlin.math.min
import kotlin.time.measureTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import ru.nsu.ccfit.zuev.audio.effect.Metronome
import ru.nsu.ccfit.zuev.osu.scoring.Replay
import ru.nsu.ccfit.zuev.skins.BeatmapSkinManager

/**
 * One attempt at a [LoadedPlay], as osu!lazer's `Player`: the scene the play is shown in, and the simulation of its
 * gameplay, on its own clock.
 *
 * The [PlayerLoader] makes one for each attempt, [load]s it while the loader shows and [start]s it once the loader is
 * done. It ends by itself once its objects are judged, its results then shown by the loader, or as the play is left
 * ([leave]) or retried ([release]). Its state starts afresh with it, apart from the HUD editor's loop, which plays the
 * attempt again in place.
 *
 * It drives the attempt through its parts: the [HitObjectLifetimeController] of its objects, the [SessionJudgements]
 * judging them, the cursors moved by the player or a [ReplayInputSource] and shown by the [CursorPresenter], the
 * [SessionReplay], the [ControlPointTracker], the [BreakTracker], the [LivePerformance], the [MultiplayerSync], the
 * [PauseController], the [FailController] and, for seeking a replay, the [ReplaySeeker].
 *
 * It holds the [PlayerTree] with the playfield, the [GameplayBackground] and the video behind it, and its overlays:
 * the HUD, the intro, the countdown, the combo bursts, the break screen, the [SkipOverlay], the pause and fail menus
 * ([PauseOverlay], [FailOverlay]), the [FailAnimationContainer] and the replay's controls. The cursors' layer,
 * [PlayerInput], takes the presses none of them took. As it updates it steps the gameplay on its frame-stable clock.
 */
open class Player(
    /**
     * The loader of the play, which keeps it across retries.
     */
    val loader: PlayerLoader,
    internal val loaded: LoadedPlay,
    request: PlayRequest
) : Scene(), GameplayState {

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

    /**
     * The replay watched, a file, null when none is.
     */
    internal val replayPath = request.replay

    /**
     * Whether the HUD editor mode is enabled.
     */
    override var isHUDEditorMode = request.isHUDEditor

    /**
     * Whether the attempt started in the HUD editor, which plays it again in place once it ends.
     */
    internal val startedFromHUDEditor = request.isHUDEditor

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
     * [com.reco1l.verktex.ui.container.ScalingContainer], so its own scale can't be animated.
     */
    val hudLayer = Container().apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    private lateinit var breakOverlay: BreakOverlay

    /**
     * The controls of a replay watched, null otherwise. Made as the attempt is loaded.
     */
    final override var replayControls: ReplayControls? = null
        private set

    private lateinit var input: PlayerInput
    private lateinit var intro: PlayIntro
    private var countdown: Countdown? = null
    private var comboBurst: ComboBurst? = null
    private var skipOverlay: SkipOverlay? = null
    private var pauseOverlay: PauseOverlay? = null
    private var failOverlay: FailOverlay? = null
    private var shownMenu: GameplayMenuOverlay? = null
    private var failAnimation: FailAnimationContainer? = null

    private val stopwatch = Stopwatch()
    private var lastRootWidth = 0f
    private var lastRootHeight = 0f

    //endregion

    //region Gameplay

    /**
     * What the gameplay of this attempt depends on, made as it's loaded.
     */
    final override var context = GameplayContext()
        private set

    override lateinit var stat: Statistic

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
    private val judgements = SessionJudgements(
        parsedBeatmap, playableBeatmap.hitWindow, hitObjects,
        isGameOver = { isGameOver },
        onFail = { fails.onFail(it) },
        onObjectJudged = ::updatePerformance
    )

    private lateinit var scoreProcessor: ScoreProcessor
    private lateinit var healthProcessor: HealthProcessor
    private lateinit var scoreReconstruction: ScoreReconstruction
    private lateinit var performance: LivePerformance
    private lateinit var controlPoints: ControlPointTracker
    private lateinit var breaks: BreakTracker
    private var multiplayer = MultiplayerSync()
    private var metronome: Metronome? = null

    // The length of the music, in milliseconds.
    private var totalLength = Int.MAX_VALUE

    // The time the play started at, in seconds, see initialStartTime.
    private var startTime = 0f

    // The time the skip overlay skips to, in seconds.
    private var skipTime = 0f

    /**
     * Whether the intro can be skipped: until it's over or skipped.
     */
    internal var canSkip = false
        private set

    /**
     * The speed of the countdown shown, null when there's none. See [Countdown].
     */
    internal var countdownSpeed: Float? = null
        private set

    // How long the attempt went on since its last object was judged, in seconds: it ends after 2.
    private var leadOut = 0f

    //endregion

    //region Replay

    private val replays = SessionReplay(loaded)

    // The replay recorded, or the one watched when replaying.
    private val replay: Replay?
        get() = replays.replay

    /**
     * Whether a replay is played rather than the player's input: a recorded one, or one a mod generated.
     */
    val isReplaying: Boolean
        get() = replays.isReplaying

    /**
     * Whether a recorded replay is watched, rather than one generated for the play (see
     * [com.osudroid.mods.IModCreatesReplay]): its results are the recording's.
     */
    internal val isWatchingRecording: Boolean
        get() = isReplaying && !replays.isGenerated

    /**
     * The replay recorded, null when one is played instead.
     */
    internal val recording: Replay?
        get() = replays.recording

    // The replay played back into the cursors, null unless one is played.
    private var replayInput: ReplayInputSource? = null

    // Seeks the replay watched, made with its controls.
    private var seeker: ReplaySeeker? = null

    override val replayId: Int
        get() = loader.results.replayID

    //endregion

    //region State

    // Whether health drains: from the first object's lifetime start, apart from the breaks and the lead out.
    private var isDrainingHealth = false

    // Whether the attempt ended, its results shown, or was left: nothing of it is updated anymore.
    private var isFinished = false

    private val pauses: PauseController = PauseController(
        this, clock, hitObjects,
        multiplayer = { multiplayer },
        isGameOver = { fails.isGameOver }
    )

    private val fails: FailController = FailController(
        this, hitObjects, pauses,
        multiplayer = { multiplayer },
        onGameOver = { isDrainingHealth = false }
    )

    /**
     * Whether the game is over: failed, or a mod's fail condition restarts it.
     */
    internal val isGameOver
        get() = fails.isGameOver

    /**
     * Whether the gameplay is paused: by the player, or by the end of the fail animation.
     */
    val isPaused
        get() = pauses.isPaused

    /**
     * Whether the player failed but kept playing, as in multiplayer: the score isn't submitted.
     */
    val hasFailed
        get() = fails.hasFailed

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
        performance = LivePerformance(loaded.timedDifficulty, isHUDEditorMode)

        // The difficulty at each object may be calculated while playing: the pp so far is shown then.
        loaded.timedDifficulty.onCalculated = {
            if (loader.player === this && hitObjects.objectIndex > 0) {
                updatePerformance(hitObjects.objectIndex - 1)
            }
        }

        if (!prepare(scope, replayPath, loadBeatmapSkin = isNewBeatmap)) {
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

    // Sets up the background, the music, the clock and the replay of the attempt, and the state of its gameplay as it
    // starts: the HUD editor plays the attempt again in place with it.
    private fun prepare(scope: CoroutineScope?, replayPath: String?, loadBeatmapSkin: Boolean): Boolean {
        // Load backgrounds early to minimize waiting time.
        backdrop.load()

        // TODO skin manager
        if (loadBeatmapSkin) {
            BeatmapSkinManager.getInstance().loadBeatmapSkin(playableBeatmap.beatmapsetPath)
        }

        val initialSpeedMultiplier = prepareMusic(scope)
        val poolSizes = PoolSizes.of(objects)

        if (::breaks.isInitialized) {
            breaks.reset()
        }
        video.reset(offset = playableBeatmap.events.videoStartTime / 1000f)
        hitObjects.reset(capacity = max(10, poolSizes.activeObjects))

        prepareClockStart()

        val sliderBorderColor = resolveSliderBorderColor()
        val comboColors = resolveComboColors(scope)

        scope?.ensureActive()

        if (!replays.prepare(scope, replayPath)) {
            return false
        }

        scope?.ensureActive()

        SkinTextures.preloadGameplay()
        SkinSounds.preloadGameplay()

        // The pools keep what they have on a retry, the skin being the same.
        val pools = loader.obtainPools()
        this.pools = pools

        // The cursors of the player, or those of the replay. Kept by the attempt played again in the HUD editor.
        val cursorCount = if (isReplaying) replay!!.cursorMoves.size else CursorCount

        if (cursors.size != cursorCount || cursors.any { it == null }) {
            cursors = Array(cursorCount) { Cursor() }
        }

        val context = createContext(initialSpeedMultiplier, comboColors, sliderBorderColor)
        this.context = context
        judgements.context = context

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

    // Loads the music at the rate the mods start it at, which the clock follows, returning that rate.
    private fun prepareMusic(scope: CoroutineScope?): Float {
        val speedMultiplier = mods.values.calculateRate(Double.NEGATIVE_INFINITY)
        val shiftsPitch = Settings[OsuSettings.ShiftPitchInRateChange] || mods.values.any { it is IModShiftsPitch }

        scope?.ensureActive()

        OsuGame.music.preLoad(loaded.audioPath, speedMultiplier, speedMultiplier != 1f && shiftsPitch)
        clock.rate = speedMultiplier

        scope?.ensureActive()

        totalLength = OsuGame.music.length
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
            replayVersion = if (isReplaying) replay!!.replayVersion else 0,
            controlPoints = playableBeatmap.controlPoints,
            comboColor = GameplayContext.comboColorsByIndex(comboColors),
            sliderBorderColor = sliderBorderColor,
            spinnerRotationsPerSecond = GameplayContext.spinnerRotationsPerSecond(difficulty.od),
            increaseFirstObjectVisibility = Settings[OsuSettings.ShowFirstApproachCircle],
            playfieldOrNull = playfield,
            pools = pools,
            judgements = judgements,
            cursors = cursors
        )

        context.timing.speedMultiplier = speedMultiplier
        return context
    }

    // The state of the gameplay as the attempt starts.
    private fun resetState() {
        Multiplayer.finalData = null
        multiplayer = MultiplayerSync()
        pauses.reset()
        fails.reset()
        leadOut = 0f
        isDrainingHealth = false
    }

    // Makes the statistics, the rules and the cursors of the attempt once it's prepared, and the overlays over them.
    private fun build() {
        val stat = Statistic.forPlay(
            mods, parsedBeatmap.difficulty, objects.size, parsedBeatmap.maxCombo, context.canFail, context.healthDrain
        )
        this.stat = stat

        scoreProcessor = ScoreProcessor(stat)
        healthProcessor = HealthProcessor(stat, playableBeatmap.difficulty.hp, context.lives)
        scoreReconstruction = ScoreReconstruction(
            objects, loaded.timingControlPoints, loaded.breakPeriods, hitWindow, playableBeatmap.difficulty.od,
            context.replayVersion, stat, scoreProcessor, healthProcessor
        )

        metronome = if (context.enablesMetronome(OsuSettings.metronomeSwitch)) Metronome() else null

        cursorPresenter = CursorPresenter(
            cursors, context, playfield.cursors,
            showsCursors = (isReplaying || Settings[OsuSettings.ShowCursor]) && context.aimAutomation == null,
            aimPath = context.aimAutomation?.createAimPath(objects.asList(), context.reflectsInput)
        )

        prepareCountdown()
        canSkip = skipTime > 1

        buildOverlays()
        val hud = hud

        hitObjects.attach(context, events = hud, replayObjectData = if (isReplaying) replay!!.objectData else null)

        if (isReplaying) {
            replayInput = ReplayInputSource(replay!!, cursors, context.reflectsInput, hud::onGameplayTouchDown)
        }

        stat.playerName = playerName()

        breaks = BreakTracker(loaded.breakPeriods, breakOverlay,
            onBreakStart = {
                isDrainingHealth = false
                cursorPresenter.onBreak(true)
                multiplayer.showChat()
                hud.onBreakStateChange(true)
            },
            onBreakEnd = {
                // Ensure the chat is dismissed if it's still shown
                multiplayer.hideChat()
                isDrainingHealth = true
                hud.onBreakStateChange(false)
                cursorPresenter.onBreak(false)
            }
        )

        if (replayControls != null) {
            seeker = ReplaySeeker(
                hitObjects, playfield, pools, scoreProcessor, healthProcessor, cursors, controlPoints,
                scoreReconstruction, breaks, hud, replayInput, cursorPresenter, replay!!.objectData
            )
        }

        judgements.attach(
            stat, scoreProcessor, hud, cursorPresenter, recording,
            watchedStat = if (isWatchingRecording) loader.results.replayStat else null
        )
    }

    // The countdown of the beatmap, when it has one and the settings show it, which delays the skip.
    private fun prepareCountdown() {
        val countdown = playableBeatmap.general.countdown
        countdownSpeed = null

        if (!Settings[OsuSettings.Corovans] || countdown == BeatmapCountdown.NoCountdown) {
            return
        }

        val speed = countdown.speed
        val length = speed * Countdown.COUNTDOWN_LENGTH
        skipTime -= length

        if (speed != 0f && firstObjectStartTime - clock.time >= length) {
            countdownSpeed = speed
        }
    }

    // The name the score is shown with: the player's, the replay's, or the team's in a team versus room.
    private fun playerName(): String = when {
        isWatchingRecording -> loader.results.replayStat!!.playerName
        isReplaying -> replay!!.getStat()!!.playerName
        Multiplayer.room?.isTeamVersus == true -> Multiplayer.player!!.team.toString()
        else -> OsuSettings.onlineUsername
    }

    // Makes what's shown over the gameplay (the HUD, the break screen, the skip overlay...), once the attempt has its
    // statistics.
    private fun buildOverlays() {
        countdownSpeed?.let { speed ->
            val timeToFirstObject = firstObjectStartTime - elapsedTime
            countdown = Countdown(tree.behindObjects, speed, 0f, timeToFirstObject).also {
                it.onFinish = { countdown = null }
            }
        }

        if (Settings[OsuSettings.ComboBurst]) {
            comboBurst = ComboBurst(Playfield.SPACE_WIDTH).also { it.attachAll(tree.behindObjects) }
        }

        intro = PlayIntro(
            tree.overObjects, mods,
            isUnranked = mods.values.any { !it.isRanked } || Multiplayer.isRemoveSliderLock()
        )

        // Made last: its elements read the attempt as they're made.
        val hud = HUDOverlay(this)
        this.hud = hud

        // Below the HUD and the replay's controls, added over it as the attempt starts: it takes what they don't.
        val input = PlayerInput(
            cursors, cursorPresenter, tree.objectPlayfield, clock,
            context = { context },
            isEnabled = { !isReplaying && !isGameOver },
            recording = recording,
            onTouchDown = hud::onGameplayTouchDown
        )
        tree.root += input
        this.input = input

        hud.setEditMode(isHUDEditorMode)
        hud.setSkinData(OsuSkin.current.hud)

        if (canSkip) {
            createSkipOverlay()
        }

        val breakOverlay = BreakOverlay(tree.overObjects, stat, hud)
        breakOverlay.onEnding = {
            if (Multiplayer.isMultiplayer) {
                Multiplayer.roomScene?.chat?.hide()
            }
        }
        this.breakOverlay = breakOverlay
        backdrop.breakAnimator = breakOverlay

        replayControls = if (!startedFromHUDEditor && isReplaying) createReplayControls() else null
    }

    private fun createSkipOverlay() {
        // The chat's height is in window pixels, the HUD's are scaled.
        val paddingBottom = if (Multiplayer.isConnected) Multiplayer.roomScene!!.chat.buttonHeight else 0f

        val overlay = SkipOverlay { updateThread { requestSkip() } }
        overlay.x = (-SKIP_OVERLAY_MARGIN).px
        overlay.y = (-paddingBottom / hud.factor - SKIP_OVERLAY_MARGIN).px

        hud += overlay
        skipOverlay = overlay
    }

    // The controls of a replay watched: designed in dp, so they're not in the scaled HUD, added with it in show().
    private fun createReplayControls(): ReplayControls {
        val controls = ReplayControls()

        controls.onPauseToggle = { isPlaybackPaused -> updateThread { setPlaybackPaused(isPlaybackPaused) } }
        controls.onBackgroundBrightnessChanged = backdrop::setBrightness
        controls.updateSeekPosition(elapsedTime, firstObjectStartTime, lastObjectEndTime)
        controls.onSeek = { targetTime -> updateThread { seekTo(targetTime) } }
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

        val firstObjectTimePreempt = playableBeatmap.hitObjects.objects[0].timePreempt.toFloat() / 1000
        clock.seek(min(clock.time, firstObjectStartTime - firstObjectTimePreempt))
        startTime = clock.time

        music.volume = OsuSettings.musicVolume

        clock.start()
        SkinTextures.startPlayTracking()

        if (!canSkip && Multiplayer.isConnected) {
            Multiplayer.roomScene!!.chat.hide()
        }

        // The skip overlay empties until the intro can't be skipped anymore.
        skipOverlay?.follow(startTime, skipTime - 1f)

        show()
    }

    // Shows the attempt as it starts, its overlays added over the gameplay.
    private fun show() {
        tree.applyPlayfieldSize()
        backdrop.apply()

        replayControls?.defaultBackgroundBrightness = OsuSettings.backgroundBrightness

        if (!isHUDEditorMode && !Settings[OsuSettings.ShowScoreboard]) {
            for (i in hud.childCount - 1 downTo 0) {
                if (hud[i] is HUDLeaderboard) {
                    hud[i].removeSelf()
                }
            }
        }

        // Topmost first: the replay's bar and popups, the HUD, then the replay's gestures, which take every other press,
        // over the cursors' layer.
        val root = tree.root
        hudLayer += hud
        replayControls?.let { root += it.gestureLayer }
        root += hudLayer
        replayControls?.let { root += it }
        PlayerLoader.replaceCurrentScene(this)

        if (isHUDEditorMode) {
            Toasts.show(Res.string.hudEditor_back_for_menu)
        }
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

        // Back and the menu key pause the play, or resume it, from the update thread, which owns the gameplay state.
        if (event is KeyboardEvent && (event.isBackPress ||
                event.action == KeyboardEvent.Action.Down && event.key == KeyboardEvent.Key.Menu)) {
            updateThread { if (isPaused) resume() else pause() }
            return true
        }
        return false
    }

    override fun onUpdate(clock: FrameClock) {
        val root = tree.root
        val gameplayClock = this.clock

        // The playfield follows the size of the window, which is only known after the first layout.
        if (root.bounds.width != lastRootWidth || root.bounds.height != lastRootHeight) {
            lastRootWidth = root.bounds.width
            lastRootHeight = root.bounds.height
            tree.applyPlayfieldSize()
            backdrop.apply()
        }

        intro.onSceneUpdate()
        failAnimation?.update(clock.elapsedFrameTime)

        stopwatch.restart()
        updateProfile.start()

        do {
            // The scene's clock only paces the animations, it must be advanced here. Each step moves it at most a
            // frame-stable amount, more steps are taken while it is catching up.
            gameplayClock.processFrame()

            if (isRunning) {
                input.lastStepTime = Platform.uptimeMillis
            }
            step(gameplayClock.elapsedFrameTime)
            updateProfile.mark("gameplay steps")

            val cursors = cursors
            for (i in cursors.indices) {
                cursors[i]!!.reset(input.lastStepTime, gameplayClock.time * 1000)
            }

            super.onUpdate(clock)
            updateProfile.mark("components")
            // 10ms of allowance when catching up.
        } while (gameplayClock.requiresCatchUp && stopwatch.elapsedSeconds < 0.01f)

        updateProfile.end("end")
    }

    // One step of the gameplay, by dt seconds of its frame-stable clock.
    private fun step(dt: Float) {
        if (!isRunning) {
            return
        }

        stepProfile.start()
        val time = clock.time

        multiplayer.update(dt, context.timing.speedMultiplier, stat)
        stepProfile.mark("multiplayer")

        if (!isGameOver) {
            updateRate()
        }

        replayInput?.update(time, dt)
        cursorPresenter.update(time, dt, isReplaying, stat.combo)
        controlPoints.update(time)
        stepProfile.mark("input and cursors")

        if (!isGameOver) {
            breaks.update(time)
        }

        if (hitObjects.areAllJudged) {
            cursorPresenter.onBreak(true)
        }

        if (isDrainingHealth && healthProcessor.drain(dt, hitObjects.distanceToNextObject) && fails.onHealthDepleted()) {
            return
        }
        stepProfile.mark("breaks and health")

        hitObjects.removeExpired()
        stepProfile.mark("expiry")

        updateOverlays(dt)
        stepProfile.mark("overlays")
        hitObjects.update(dt, time, Multiplayer.isRemoveSliderLock())
        stepProfile.mark("judgement")

        video.update(time, context.timing.speedMultiplier)
        stepProfile.mark("video")

        hitObjects.spawnFollowPoints(time)
        stepProfile.mark("follow points")

        val isPastMusic = hitObjects.spawn(time, controlPoints.timingPoint, totalLength, ::onObjectLifetimeStart)
        stepProfile.mark("spawn")

        fails.updateRestart()

        updateMetronomeAndMuted()

        if (updateEnd(dt, isPastMusic)) {
            return
        }
        updateSkip()

        judgements.onStep()
        stepProfile.end("end")
    }

    // What follows the gameplay over it, by a step of deltaTime seconds.
    private fun updateOverlays(deltaTime: Float) {
        replayControls?.updateSeekPosition(elapsedTime, firstObjectStartTime, lastObjectEndTime)

        comboBurst?.let {
            val combo = stat.combo
            if (combo == 0) it.breakCombo() else it.checkAndShow(combo)
        }

        updateHudAndAnimations(deltaTime)
    }

    private fun updateHudAndAnimations(deltaTime: Float) {
        hud.onGameplayUpdate(this, deltaTime)
        breakOverlay.update(deltaTime)
        countdown?.update(deltaTime)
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
        intro.onFirstObject()
    }

    // The metronome, and the volume of the music under Muted.
    private fun updateMetronomeAndMuted() {
        val musicVolume = context.musicVolumeAt(stat.combo)

        metronome?.let {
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

    // Ends the attempt two seconds after its last object is judged, or once an object starts after the music.
    // Returns whether the step ends there, as the HUD editor plays the attempt again.
    private fun updateEnd(dt: Float, isPastMusic: Boolean): Boolean {
        val isJudged = hitObjects.areAllJudged

        if (isPastMusic || (!isGameOver && isJudged && leadOut > 2)) {
            if (startedFromHUDEditor && isHUDEditorMode) {
                restartInPlace()
                return true
            }

            finish()
        } else if (isJudged) {
            isDrainingHealth = false
            leadOut += dt
        }

        return false
    }

    // Plays the attempt again from its start, as the HUD editor does once it ends.
    private fun restartInPlace() {
        clock.seek(startTime)
        prepare(null, null, loadBeatmapSkin = false)
        backdrop.apply()
        stat.reset()
        skip(force = true)
    }

    //endregion

    //region Skipping

    // The intro can't be skipped once it's over, as the skip overlay hides itself.
    private fun updateSkip() {
        if (canSkip && clock.time > skipTime - 1f) {
            multiplayer.hideChat()
            canSkip = false
            skipOverlay = null
        }
    }

    private fun hideSkipOverlay() {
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

        if (Multiplayer.isConnected) {
            multiplayer.requestSkip {
                SkinSounds.get("menuhit").play()
                hideSkipOverlay()
            }
        } else {
            canSkip = false
            hideSkipOverlay()
            skip()
        }
    }

    /**
     * Skips the intro, to the time before the first object, while it can be skipped.
     */
    fun skip() {
        skip(force = false)
    }

    private fun skip(force: Boolean) {
        multiplayer.hideChat()

        if (clock.time > skipTime - 1f && !force) {
            return
        }

        SkinSounds.get("menuhit").play()

        val difference = skipTime - clock.time
        clock.seek(skipTime)

        updateThread {
            canSkip = false
            updateHudAndAnimations(difference)
            video.seekTo(elapsedTime)
            hideSkipOverlay()
        }
    }

    //endregion

    //region Ending

    // Ends the attempt once its objects are judged: its replay is saved and the loader shows its results.
    private fun finish() {
        stop()
        hitObjects.clear()

        stat.time = currentTimeMillis()

        // A generated replay's play is shown as its player's.
        if (replays.isGenerated) {
            stat.playerName = replay!!.getStat()!!.playerName
        }

        val replayPath = replays.saveRecording(stat)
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
            Logger.i(TAG, "Created while playing: " + pools.missSummary() + ", textures: " + SkinTextures.loadsWhilePlaying)
        }
    }

    /**
     * Saves the replay of a failed attempt, its objects not judged counted as misses, and its score when it has one.
     *
     * @return Whether it was saved: a replay watched isn't.
     */
    fun saveFailedReplay(): Boolean = replays.saveFailed(stat, hitObjects::skipUnjudged)

    //endregion

    //region Pausing and failing

    override fun pause() = pauses.pause()

    fun resume() = pauses.resume()

    /**
     * Releases the player's cursors, as the gameplay stops taking them.
     */
    internal fun releaseInput() {
        if (::input.isInitialized) {
            input.releaseAll()
        }
    }

    /**
     * Stops updating with the gameplay, frozen.
     */
    internal fun freeze() {
        ignoreUpdate = true
        hud.ignoreUpdate = true
    }

    /**
     * Updates with the gameplay again, the menu shown gone.
     */
    internal fun unfreeze() {
        ignoreUpdate = false
        hud.ignoreUpdate = false

        shownMenu?.hide()
        shownMenu = null
    }

    /**
     * Shows the pause menu, or the fail one. Each is made the first time it's shown, then kept.
     */
    internal fun showPauseMenu(isFail: Boolean) {
        val menu = if (isFail) {
            failOverlay ?: FailOverlay(this).also { failOverlay = it }
        } else {
            pauseOverlay ?: PauseOverlay(this).also { pauseOverlay = it }
        }

        shownMenu = menu
        menu.show()
    }

    /**
     * Plays the fail animation, which calls [onFinished] once it ends.
     */
    internal fun playFailAnimation(onFinished: () -> Unit) {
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
     * Seeks the replay watched to [targetTimeSeconds], from its controls.
     */
    internal fun seekTo(targetTimeSeconds: Float) {
        val seeker = seeker ?: return

        if (isFinished) {
            return
        }

        val clampedTime = MathUtils.clamp(targetTimeSeconds, firstObjectStartTime, lastObjectEndTime)

        fails.reset()
        leadOut = 0f
        isDrainingHealth = seeker.seekTo(clampedTime)
        updatePerformance(hitObjects.objectIndex - 1)

        // The rate of the mods at the target may differ from the current one, and FrameStableClock.seek() subtracts
        // (userGlobalOffset * rate) from the position of the music, so the rate is updated first.
        if (rateAdjustingMods.isNotEmpty()) {
            val speedMultiplier = rateAdjustingMods.calculateRate(clampedTime * 1000.0) * (replayControls?.rate ?: 1f)

            if (speedMultiplier != context.timing.speedMultiplier) {
                setSpeedMultiplier(speedMultiplier)
            }
        }

        // Seeks the music with the clock.
        clock.seek(clampedTime)
        video.seekTo(clampedTime)

        // The samples of the sliders already passed at the target aren't played.
        judgements.onSeek()
    }

    //endregion

    //region State for the HUD

    private fun updatePerformance(objectId: Int) {
        performance.update(objectId, stat, isHUDEditorMode)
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

        // The skip overlay's distance from the bottom right corner of the HUD.
        private const val SKIP_OVERLAY_MARGIN = 20f
    }
}
