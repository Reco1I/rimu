package com.osudroid.game.session

import com.osudroid.OsuGame
import com.osudroid.audio.MusicClock
import com.osudroid.beatmaps.DroidPlayableBeatmap
import com.osudroid.beatmaps.HitWindow
import com.osudroid.beatmaps.constants.BeatmapCountdown
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.game.Cursor
import com.osudroid.game.GameplayContext
import com.osudroid.game.GameplaySession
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
import com.osudroid.scoring.Statistic
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.skinning.OsuSkin
import com.osudroid.ui.v2.SkinSounds
import com.osudroid.ui.v2.SkinTextures
import com.osudroid.ui.v2.game.Countdown
import com.osudroid.ui.v2.hud.GameplayState
import com.osudroid.utils.calculateRate
import com.osudroid.utils.currentTimeMillis
import com.osudroid.utils.updateThread
import com.reco1l.verktex.Logger
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.time.SongClock
import com.reco1l.verktex.ui.Scene
import kotlin.math.max
import kotlin.math.min
import kotlin.time.measureTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import ru.nsu.ccfit.zuev.audio.effect.Metronome
import ru.nsu.ccfit.zuev.osu.scoring.Replay
import ru.nsu.ccfit.zuev.skins.BeatmapSkinManager

/**
 * One attempt at a [LoadedPlay]: the simulation of its gameplay, on its own clock, shown by a [GameplayView] (its
 * [GameplayScene]).
 *
 * The [GameplaySession] makes one for each attempt, [load]s it while the loader shows and [start]s it once the
 * loader is done. It ends by itself once its objects are judged, its results then shown by the session, or as the
 * play is left ([leave]) or retried ([release]). Its state starts afresh with it, apart from the HUD editor's loop,
 * which plays the attempt again in place.
 *
 * It drives the attempt through its parts: the [HitObjectLifetimeController] of its objects, the [SessionJudgements]
 * judging them, the cursors moved by the player or a [ReplayInputSource] and shown by the [CursorPresenter], the
 * [SessionReplay], the [ControlPointTracker], the [BreakController], the [LivePerformance], the [MultiplayerSync], the
 * [PauseController], the [FailController] and, for seeking a replay, the [ReplaySeeker].
 */
class GameplayAttempt(
    /**
     * The play this attempt is of.
     */
    val session: GameplaySession,
    internal val loaded: LoadedPlay,
    request: PlayRequest
) : GameplayState {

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

    //region View

    /**
     * The clock of the attempt, which follows its music once started.
     */
    internal val clock = FrameStableClock(SongClock(true, true, null))

    private lateinit var view: GameplayView

    override val scene: Scene?
        get() = if (::view.isInitialized) view.scene else null

    override val replayControls: ReplayControls?
        get() = if (::view.isInitialized) view.replayControls else null

    //endregion

    //region Gameplay

    /**
     * What the gameplay of this attempt depends on, made as it's loaded.
     */
    override var context = GameplayContext()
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
    private lateinit var breaks: BreakController
    private var multiplayer = MultiplayerSync()
    private var metronome: Metronome? = null

    // The length of the music, in milliseconds.
    private var totalLength = Int.MAX_VALUE

    // The time the play started at, in seconds, see initialStartTime.
    private var startTime = 0f

    // The time the skip button skips to, in seconds.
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
        get() = session.results.replayID

    //endregion

    //region State

    // Whether health drains: from the first object's lifetime start, apart from the breaks and the lead out.
    private var isDrainingHealth = false

    // Whether the attempt ended, its results shown, or was left: nothing of it is updated anymore.
    private var isFinished = false

    private val pauses: PauseController = PauseController(
        this, clock, hitObjects,
        view = { view },
        multiplayer = { multiplayer },
        isGameOver = { fails.isGameOver }
    )

    private val fails: FailController = FailController(
        this, hitObjects, pauses,
        view = { view },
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
        get() = session.isReadyToStart && !isFinished

    //endregion

    // Logs what a slow step of gameplay spent its time on, in debug builds.
    private val profile = UpdateProfile(TAG, "gameplay step")


    //region Loading

    /**
     * Loads this attempt, shown by [view], while the loader is shown: its background, its music, its clock, its replay
     * and what's shown of it. It's ready to start then, see [GameplaySession.isReadyToStart].
     *
     * @param isNewBeatmap Whether the beatmap isn't the one of the attempt before, whose skin is loaded then.
     * @return Whether the attempt can be played.
     */
    fun load(scope: CoroutineScope, view: GameplayView, isNewBeatmap: Boolean): Boolean {
        this.view = view
        performance = LivePerformance(loaded.timedDifficulty, isHUDEditorMode)

        // The difficulty at each object may be calculated while playing: the pp so far is shown then.
        loaded.timedDifficulty.onCalculated = {
            if (session.attempt === this && hitObjects.objectIndex > 0) {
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

    // Sets up the background, the music, the clock and the replay of the attempt, and the state of its gameplay as it
    // starts: the HUD editor plays the attempt again in place with it.
    private fun prepare(scope: CoroutineScope?, replayPath: String?, loadBeatmapSkin: Boolean): Boolean {
        // Load backgrounds early to minimize waiting time.
        view.loadBackground()

        // TODO skin manager
        if (loadBeatmapSkin) {
            BeatmapSkinManager.getInstance().loadBeatmapSkin(playableBeatmap.beatmapsetPath)
        }

        val initialSpeedMultiplier = prepareMusic(scope)
        val poolSizes = PoolSizes.of(objects)

        if (::breaks.isInitialized) {
            breaks.reset()
        }
        view.video.reset(offset = playableBeatmap.events.videoStartTime / 1000f)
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
        val pools = session.obtainPools()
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
    // to pass and the video to start, and sets where the skip button skips to.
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
        clock.seek(min(clock.time, view.video.offset))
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
            playfieldOrNull = view.playfield,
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

    // Makes the statistics, the rules and the cursors of the attempt once it's prepared, and
    // has the view make what it shows over them.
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
            cursors, context, view.playfield.cursors,
            showsCursors = (isReplaying || Settings[OsuSettings.ShowCursor]) && context.aimAutomation == null,
            aimPath = context.aimAutomation?.createAimPath(objects.asList(), context.reflectsInput)
        )

        prepareCountdown()
        canSkip = skipTime > 1

        view.build()
        val hud = view.hud

        hitObjects.attach(context, events = hud, replayObjectData = if (isReplaying) replay!!.objectData else null)

        if (isReplaying) {
            replayInput = ReplayInputSource(replay!!, cursors, context.reflectsInput, hud::onGameplayTouchDown)
        }

        stat.playerName = playerName()

        breaks = BreakController(loaded.breakPeriods, view.breakAnimator,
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

        if (view.replayControls != null) {
            seeker = ReplaySeeker(
                hitObjects, view.playfield, pools, scoreProcessor, healthProcessor, cursors, controlPoints,
                scoreReconstruction, breaks, hud, replayInput, cursorPresenter, replay!!.objectData
            )
        }

        judgements.attach(
            stat, scoreProcessor, hud, cursorPresenter, recording,
            watchedStat = if (isWatchingRecording) session.results.replayStat else null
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
        isWatchingRecording -> session.results.replayStat!!.playerName
        isReplaying -> replay!!.getStat()!!.playerName
        Multiplayer.room?.isTeamVersus == true -> Multiplayer.player!!.team.toString()
        else -> OsuSettings.onlineUsername
    }

    //endregion

    //region Starting

    /**
     * Starts gameplay, once the loader is done: the clock follows the music from then on.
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

        view.show()
    }

    //endregion

    //region Update

    /**
     * One step of the gameplay, by [dt] seconds of its frame-stable clock.
     */
    fun step(dt: Float) {
        if (!isRunning) {
            return
        }

        profile.start()
        val time = clock.time

        multiplayer.update(dt, context.timing.speedMultiplier, stat)
        profile.mark("multiplayer")

        if (!isGameOver) {
            updateRate()
        }

        replayInput?.update(time, dt)
        cursorPresenter.update(time, dt, isReplaying, stat.combo)
        controlPoints.update(time)
        profile.mark("input and cursors")

        if (!isGameOver) {
            breaks.update(time)
        }

        if (hitObjects.areAllJudged) {
            cursorPresenter.onBreak(true)
        }

        if (isDrainingHealth && healthProcessor.drain(dt, hitObjects.distanceToNextObject) && fails.onHealthDepleted()) {
            return
        }
        profile.mark("breaks and health")

        hitObjects.removeExpired()
        profile.mark("expiry")

        view.onStep(dt)
        profile.mark("view")
        hitObjects.update(dt, time, Multiplayer.isRemoveSliderLock())
        profile.mark("judgement")

        view.video.update(time, context.timing.speedMultiplier)
        profile.mark("video")

        hitObjects.spawnFollowPoints(time)
        profile.mark("follow points")

        val isPastMusic = hitObjects.spawn(time, controlPoints.timingPoint, totalLength, ::onObjectLifetimeStart)
        profile.mark("spawn")

        fails.updateRestart()

        updateMetronomeAndMuted()

        if (updateEnd(dt, isPastMusic)) {
            return
        }
        updateSkip()

        judgements.onStep()
        profile.end("end")
    }

    // Follows the rate of the mods changing it over time and of the replay controls.
    private fun updateRate() {
        val modRate = rateAdjustingMods.calculateRate((clock.time * 1000).toDouble())
        val replayRate = replayControls?.rate ?: 1f
        val speedMultiplier = modRate * replayRate

        if (speedMultiplier != context.timing.speedMultiplier) {
            setSpeedMultiplier(speedMultiplier)
            view.video.setPlaybackSpeed(speedMultiplier)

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
        view.onObjectLifetimeStart()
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
        view.onRestart()
        stat.reset()
        skip(force = true)
    }

    //endregion

    //region Skipping

    // Takes the skip button away once the intro is over, otherwise shows the time left to skip.
    private fun updateSkip() {
        if (!canSkip) {
            return
        }

        val skipEnd = skipTime - 1f

        if (clock.time > skipEnd) {
            multiplayer.hideChat()
            endSkip()
            return
        }

        view.setSkipRemaining((skipEnd - clock.time) / max(skipEnd - startTime, 0.001f))
    }

    private fun endSkip() {
        canSkip = false
        view.setSkipRemaining(null)
    }

    /**
     * The skip button was pressed: skips, or in multiplayer asks the room to.
     */
    fun requestSkip() {
        if (!canSkip || isGameOver || isFinished) {
            return
        }

        if (Multiplayer.isConnected) {
            multiplayer.requestSkip {
                SkinSounds.get("menuhit").play()
                view.setSkipRemaining(null)
            }
        } else {
            endSkip()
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
            view.onSkipped(difference)
        }
    }

    //endregion

    //region Ending

    // Ends the attempt once its objects are judged: its replay is saved and the session shows its results.
    private fun finish() {
        stop()
        hitObjects.clear()

        stat.time = currentTimeMillis()

        // A generated replay's play is shown as its player's.
        if (replays.isGenerated) {
            stat.playerName = replay!!.getStat()!!.playerName
        }

        val replayPath = replays.saveRecording(stat)
        view.onFinished()
        session.onAttemptFinished(this, replayPath)
    }

    // Stops the attempt: nothing of it is updated nor plays anymore.
    private fun stop() {
        if (!isFinished) {
            logPoolMisses()
        }
        isFinished = true

        hitObjects.stopLoopingSamples()

        if (::view.isInitialized) {
            view.video.cancelLoading()
        }
    }

    /**
     * Ends this attempt as the play is left: nothing of it is updated nor plays anymore.
     */
    internal fun leave() {
        stop()
        hitObjects.clear()
    }

    /**
     * Lets this attempt go as another one replaces it, from the pause menu: nothing of it plays anymore.
     */
    internal fun release() {
        stop()
        clock.changeSource(null)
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

    //region Pausing

    override fun pause() = pauses.pause()

    fun resume() = pauses.resume()

    /**
     * Pauses or resumes the playback of the replay watched, from its controls.
     */
    internal fun setPlaybackPaused(isPlaybackPaused: Boolean) {
        if (isPlaybackPaused) {
            clock.pause()
            hitObjects.stopLoopingSamples()
            view.video.pause()
        } else if (!isPaused) {
            if (!clock.isRunning) {
                clock.start()
            }
            hitObjects.playLoopingSamples()
            view.video.resume()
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
        view.video.seekTo(clampedTime)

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

        private const val TAG = "GameplayAttempt"
    }
}
