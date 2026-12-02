package com.osudroid.game.session

import com.osudroid.BeatmapSelection
import com.osudroid.OsuGame
import com.osudroid.audio.MusicClock
import com.osudroid.beatmaps.DifficultyCalculationManager
import com.osudroid.beatmaps.DroidPlayableBeatmap
import com.osudroid.beatmaps.HitWindow
import com.osudroid.beatmaps.constants.BeatmapCountdown
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.data.DatabaseManager
import com.osudroid.data.toScoreInfo
import com.osudroid.game.Cursor
import com.osudroid.game.Gameplay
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
import com.osudroid.math.Vector2
import com.osudroid.mods.IModApplicableToTrackRate
import com.osudroid.mods.IModCreatesReplay
import com.osudroid.mods.IModHasFailCondition
import com.osudroid.mods.IModReflectsInput
import com.osudroid.mods.IModShiftsPitch
import com.osudroid.multiplayer.Multiplayer
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.resources.Res
import com.osudroid.scoring.Statistic
import com.osudroid.settings.GameFolders
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.skinning.OsuSkin
import com.osudroid.ui.v2.SkinSounds
import com.osudroid.ui.v2.SkinTextures
import com.osudroid.ui.v2.game.BreakAnimator
import com.osudroid.ui.v2.game.ComboBurst
import com.osudroid.ui.v2.game.Countdown
import com.osudroid.ui.v2.game.PauseMenu
import com.osudroid.ui.v2.hud.GameplayHUD
import com.osudroid.ui.v2.hud.GameplayState
import com.osudroid.ui.v2.hud.elements.HUDLeaderboard
import com.osudroid.ui.v2.modmenu.ModIcon
import com.osudroid.ui.v2.skinFrames
import com.osudroid.utils.async
import com.osudroid.utils.calculateRate
import com.osudroid.utils.currentTimeMillis
import com.osudroid.utils.runSafe
import com.osudroid.utils.updateThread
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.Input
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.time.SongClock
import com.reco1l.verktex.time.Stopwatch
import com.reco1l.verktex.ui.AnimatedSprite
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.toast.Toasts
import com.reco1l.verktex.ui.transformsAt
import com.reco1l.verktex.ui.transformsNow
import kotlin.math.max
import kotlin.math.min
import kotlin.time.measureTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import ru.nsu.ccfit.zuev.audio.effect.Metronome
import ru.nsu.ccfit.zuev.osu.Utils
import ru.nsu.ccfit.zuev.osu.helper.MD5Calculator
import ru.nsu.ccfit.zuev.osu.scoring.Replay
import ru.nsu.ccfit.zuev.osu.scoring.ResultType
import ru.nsu.ccfit.zuev.skins.BeatmapSkinManager

/**
 * One attempt at a [LoadedPlay]: its scene, the state of its gameplay and its judgement.
 *
 * [Gameplay] makes one for each attempt, [load]s it while the loader shows and [start]s it once the loader is done.
 * It ends with its results shown, or as the play is left ([leave], then [dispose]) or retried ([release]). Its state
 * starts afresh with it, apart from the HUD editor's loop, which plays the attempt again in place.
 *
 * The session drives the attempt through its parts: the [GameplaySceneTree] it's shown in, the [GameplayBackground]
 * behind it, the [ObjectSpawner] and the [ActiveObjects] alive, the [SessionJudgements] judging them, the cursors
 * moved by the [PlayerInput] or a [ReplayInputSource] and shown by the [CursorPresenter], the [ControlPointTracker],
 * the [BreakController], the [LivePerformance], the [MultiplayerSync] and, for seeking a replay, the
 * [ScoreReconstruction].
 */
class GameplaySession(
    /**
     * The play this attempt is of.
     */
    val gameplay: Gameplay,
    private val loaded: LoadedPlay,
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

    // The replay to watch, a file.
    private val replayPath = request.replay

    /**
     * Whether the HUD editor mode is enabled.
     */
    override var isHUDEditorMode = request.isHUDEditor

    // Whether the attempt started in the HUD editor, which plays it again in place once it ends.
    private val startedFromHUDEditor = request.isHUDEditor

    //endregion

    //region Scene

    private val gameplayClock = FrameStableClock(SongClock(true, true, null))
    private val tree = GameplaySceneTree(gameplayClock)
    private val gameplayScene = GameplayScene()
    private val backdrop = GameplayBackground(loaded, tree)

    private val video
        get() = backdrop.video

    override val scene: Scene
        get() = gameplayScene

    /**
     * The gameplay HUD, made as the attempt is loaded.
     */
    lateinit var hud: GameplayHUD
        private set

    /**
     * The layer the [hud] is in, which the HUD's entrance animates: the HUD scales itself to the window, as a
     * [com.reco1l.verktex.ui.container.ScalingContainer], so its own scale can't be animated.
     */
    val hudLayer = Container().apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    private var pauseMenu: PauseMenu? = null
    private var failAnimation: FailAnimation? = null
    private var breakAnimator: BreakAnimator? = null
    private var countdown: Countdown? = null
    private var comboBurst: ComboBurst? = null
    private var skipButton: SkipButton? = null
    private var replayMarquee: Text? = null
    private var unrankedSprite: Sprite? = null
    private val modIcons = ArrayList<ModIcon>()

    override var replayControls: ReplayControls? = null
        private set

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
    private var cursors = arrayOfNulls<Cursor>(CursorCount)

    private val activeObjects = ActiveObjects()
    private val judgements = SessionJudgements(
        parsedBeatmap, playableBeatmap.hitWindow, activeObjects,
        isGameOver = { isGameOver },
        onFail = ::onFail,
        onObjectJudged = ::updatePerformance
    )

    private lateinit var scoreProcessor: ScoreProcessor
    private lateinit var healthProcessor: HealthProcessor
    private lateinit var scoreReconstruction: ScoreReconstruction
    private lateinit var performance: LivePerformance
    private lateinit var controlPoints: ControlPointTracker
    private lateinit var breaks: BreakController
    private lateinit var spawner: ObjectSpawner
    private lateinit var cursorPresenter: CursorPresenter
    private lateinit var input: PlayerInput
    private var multiplayer = MultiplayerSync()
    private var metronome: Metronome? = null

    // The length of the music, in milliseconds.
    private var totalLength = Int.MAX_VALUE

    // The time the play started at, in seconds, see initialStartTime.
    private var startTime = 0f

    // The time the skip button skips to, in seconds.
    private var skipTime = 0f

    // How long the attempt went on since its last object was judged, in seconds: it ends after 2.
    private var leadOut = 0f

    //endregion

    //region Replay

    // The replay recorded, or the one watched when replaying.
    private var replay: Replay? = null

    /**
     * Whether a replay is played rather than the player's input: a recorded one, or one a mod generated.
     */
    var isReplaying = false
        private set

    // Whether a recorded replay is watched, rather than one generated for the play (see IModCreatesReplay): its
    // results are the recording's.
    private val isWatchingRecording: Boolean
        get() = isReplaying && replay?.isGenerated != true

    // The replay played back into the cursors, null unless one is played.
    private var replayInput: ReplayInputSource? = null

    // Whether the skip button was pressed directly, while a replay is played.
    private var isSkipPressed = false

    override val replayId: Int
        get() = gameplay.results.replayID

    //endregion

    //region State

    // Whether health drains: from the first object's lifetime start, apart from the breaks and the lead out.
    private var isDrainingHealth = false

    // Whether the game is over: failed, or a mod's fail condition restarts it.
    private var isGameOver = false

    // Whether the attempt ended, its results shown, or was left: nothing of it is updated anymore.
    private var isFinished = false

    // What failed the attempt, when a mod's fail condition did, see onFail.
    private var failBehavior: IModHasFailCondition.FailBehavior? = null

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

    //endregion

    // Logs what a slow step of gameplay spent its time on, in debug builds.
    private val profile = UpdateProfile(TAG, "gameplay step")


    //region Loading

    /**
     * Loads this attempt while the loader is shown: its background, its music, its clock, its replay and its scene.
     * It's ready to start then, see [Gameplay.isReadyToStart].
     *
     * @param isNewBeatmap Whether the beatmap isn't the one of the attempt before, whose skin is loaded then.
     * @return Whether the attempt can be played.
     */
    fun load(scope: CoroutineScope, isNewBeatmap: Boolean): Boolean {
        performance = LivePerformance(loaded.timedDifficulty, isHUDEditorMode)

        // The difficulty at each object may be calculated while playing: the pp so far is shown then.
        loaded.timedDifficulty.onCalculated = {
            if (gameplay.session === this && ::spawner.isInitialized && spawner.objectIndex > 0) {
                updatePerformance(spawner.objectIndex - 1)
            }
        }

        if (!prepareAttempt(scope, replayPath, loadBeatmapSkin = isNewBeatmap)) {
            return false
        }

        scope.ensureActive()
        buildScene()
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
    private fun prepareAttempt(scope: CoroutineScope?, replayPath: String?, loadBeatmapSkin: Boolean): Boolean {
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
        if (::spawner.isInitialized) {
            spawner.reset()
        }
        video.reset(offset = playableBeatmap.events.videoStartTime / 1000f)
        activeObjects.reset(capacity = max(10, poolSizes.activeObjects))

        prepareClockStart()

        val sliderBorderColor = resolveSliderBorderColor()
        val comboColors = resolveComboColors(scope)

        scope?.ensureActive()

        if (!prepareReplay(scope, replayPath)) {
            return false
        }

        scope?.ensureActive()

        SkinTextures.preloadGameplay()
        SkinSounds.preloadGameplay()

        // The pools keep what they have on a retry, the skin being the same.
        val pools = gameplay.obtainPools()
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
        gameplayClock.rate = speedMultiplier

        scope?.ensureActive()

        totalLength = OsuGame.music.length
        return speedMultiplier
    }

    // Seeks the clock to where the attempt starts: early enough for the first object to show, the beatmap's lead-in
    // to pass and the video to start, and sets where the skip button skips to.
    private fun prepareClockStart() {
        val firstObjectTimePreempt = playableBeatmap.hitObjects.objects[0].timePreempt.toFloat() / 1000
        val skipTargetTime = firstObjectStartTime - max(2f, firstObjectTimePreempt)

        gameplayClock.gameplayStartTime = skipTargetTime
        gameplayClock.seek(min(0f, skipTargetTime))
        skipTime = skipTargetTime - 1

        // Some beatmaps specify a current lead-in time, which overrides the default lead-in time above.
        val leadIn = playableBeatmap.general.audioLeadIn / 1000f
        if (leadIn > 0) {
            gameplayClock.seek(min(gameplayClock.time, firstObjectStartTime - leadIn))
        }

        // Ensure the video has time to start. Even when the video isn't shown, the offset is applied, so that everyone
        // in multiplayer starts at the same time regardless of the setting.
        gameplayClock.seek(min(gameplayClock.time, video.offset))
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

    // Loads the replay to watch from [replayPath], or the one a mod generates, otherwise starts recording one.
    // Returns whether the attempt can be played: false for a replay that can't be watched.
    private fun prepareReplay(scope: CoroutineScope?, replayPath: String?): Boolean {
        val beatmapInfo = loaded.beatmapInfo

        isReplaying = false
        val recording = Replay(true)
        recording.setObjectCount(playableBeatmap.hitObjects.objects.size)
        recording.setBeatmap(beatmapInfo.fullBeatmapsetName, beatmapInfo.fullBeatmapName, playableBeatmap.md5)
        replay = recording

        if (replayPath != null) {
            // Replay decoding may be dependent on the used mods, so we must do this.
            recording.setStat(Statistic().also { it.mod = mods })

            scope?.ensureActive()

            isReplaying = recording.load(replayPath, true)

            if (!isReplaying || !hasModsOf(recording)) {
                Toasts.showLong(Res.string.replay_invalid)
                return false
            }
            return true
        }

        // A mod playing the beatmap: the play is its replay, played as one.
        val replayCreator = mods.values.firstNotNullOfOrNull { it as? IModCreatesReplay } ?: return true

        val generated = replayCreator.createReplay(objects.asList(), mods.values.any { it is IModReflectsInput })
        generated.setBeatmap(beatmapInfo.fullBeatmapsetName, beatmapInfo.fullBeatmapName, playableBeatmap.md5)
        generated.setStat(Statistic().also { it.mod = mods; it.playerName = GENERATED_REPLAY_PLAYER })
        generated.replayVersion = Replay.ReplayFormatVersion

        replay = generated
        isReplaying = true
        return true
    }

    // Whether [replay] was played with the mods of the attempt.
    //
    // In older versions, replay uploads are separated from scores, which means that they may not be uploaded for
    // reasons independent of score uploads (e.g., network failure). When this happens, replays may be very off such
    // that it causes gameplay to appear very wrong (e.g., a score has Hard Rock/Mirror mod while its replay does not).
    // While this can theoretically happen to any score data (not just mods), checking for mods for the time being is
    // enough to dislodge major inconsistencies in gameplay. Checking for mod existence (not equality) is enough for
    // this case since affected mods do not have customizations.
    private fun hasModsOf(replay: Replay): Boolean {
        val replayMods = replay.getStat()!!.mod
        return mods.values.all { replayMods.containsKey(it::class) }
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
            playfieldOrNull = tree.objectPlayfield,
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
        hasFailed = false
        leadOut = 0f
        isGameOver = false
        failBehavior = null
        isPaused = false
        isDrainingHealth = false
    }

    // Makes the statistics, the cursors, the HUD and the rest of the scene of the attempt, once it's prepared.
    private fun buildScene() {
        val stat = createStatistic()
        this.stat = stat

        scoreProcessor = ScoreProcessor(stat)
        healthProcessor = HealthProcessor(stat, playableBeatmap.difficulty.hp, context.lives)
        scoreReconstruction = ScoreReconstruction(
            objects, loaded.timingControlPoints, loaded.breakPeriods, hitWindow, playableBeatmap.difficulty.od,
            context.replayVersion, stat, scoreProcessor, healthProcessor
        )

        metronome = if (context.enablesMetronome(OsuSettings.metronomeSwitch)) Metronome() else null

        val cursorPresenter = CursorPresenter(
            cursors, context, tree.objectPlayfield.cursors,
            showsCursors = (isReplaying || Settings[OsuSettings.ShowCursor]) && context.aimAutomation == null,
            aimPath = context.aimAutomation?.createAimPath(objects.asList(), context.reflectsInput)
        )
        this.cursorPresenter = cursorPresenter

        createCountdown()

        if (Settings[OsuSettings.ComboBurst]) {
            comboBurst = ComboBurst(Playfield.SPACE_WIDTH).also { it.attachAll(tree.behindObjects) }
        }

        createModIcons()
        createUnrankedSprite()

        // Made last: its elements read what's above as they're made.
        val hud = GameplayHUD(this)
        this.hud = hud

        spawner = ObjectSpawner(
            context = context,
            loaded = loaded,
            events = hud,
            replayObjectData = if (isReplaying) replay!!.objectData else null,
            onAdded = activeObjects::add
        )

        val recording = if (isReplaying) null else replay

        if (isReplaying) {
            replayInput = ReplayInputSource(replay!!, cursors, context.reflectsInput, hud::onGameplayTouchDown)
        }
        // Below the HUD and the replay's controls, added over it as the attempt starts: it takes what they don't.
        val input = PlayerInput(
            cursors, cursorPresenter, tree.objectPlayfield, gameplayClock,
            context = { context },
            isEnabled = { !isReplaying && !isGameOver },
            recording = recording,
            onTouchDown = hud::onGameplayTouchDown
        )
        tree.root += input
        this.input = input

        hud.setEditMode(isHUDEditorMode)
        hud.setSkinData(OsuSkin.current.hud)

        createSkipButton()
        stat.playerName = playerName()
        createReplayMarquee()
        createBreaks()
        replayControls = if (!startedFromHUDEditor && isReplaying) createReplayControls() else null

        judgements.attach(
            stat, scoreProcessor, hud, cursorPresenter, recording,
            watchedStat = if (isWatchingRecording) gameplay.results.replayStat else null
        )
    }

    private fun createStatistic(): Statistic {
        val difficulty = parsedBeatmap.difficulty
        val stat = Statistic()

        stat.mod = mods
        stat.migrateLegacyMods(difficulty)
        stat.calculateModScoreMultiplier(difficulty)
        stat.canFail = context.canFail

        // The maximum CS of osu!droid mapped to osu!standard is ~17.62.
        stat.diffModifier = 1 + min(difficulty.od, 10f) / 10f + min(difficulty.hp, 10f) / 10f +
            (min(difficulty.gameplayCS, 17.62f) - 3) / 4f

        stat.healthDrain = context.healthDrain
        stat.beatmapNoteCount = objects.size
        stat.beatmapMaxCombo = parsedBeatmap.maxCombo
        return stat
    }

    // The countdown of the beatmap, when it has one and the settings show it, which delays the skip.
    private fun createCountdown() {
        val countdown = playableBeatmap.general.countdown

        if (!Settings[OsuSettings.Corovans] || countdown == BeatmapCountdown.NoCountdown) {
            return
        }

        val speed = countdown.speed
        val length = speed * Countdown.COUNTDOWN_LENGTH
        skipTime -= length

        val timeToFirstObject = firstObjectStartTime - gameplayClock.time

        if (speed != 0f && timeToFirstObject >= length) {
            this.countdown = Countdown(tree.behindObjects, speed, 0f, timeToFirstObject).also {
                it.onFinish = { this.countdown = null }
            }
        }
    }

    // The icons of the mods, in the top right corner, which fade out as the play starts.
    private fun createModIcons() {
        // From the top right corner of the layer, to the left.
        val position = Vector2(-130, 130)

        for (mod in mods.values) {
            if (!mod.isUserPlayable) {
                continue
            }

            val icon = ModIcon(mod)
            icon.anchor = Anchor.TopRight
            icon.setPosition(position.x, position.y)
            icon.origin = Anchor.Center
            icon.setSize(68f, 66f)
            icon.scale = 1.2f

            tree.overObjects += icon
            modIcons.add(icon)

            position.x -= 25f
        }
    }

    // The sign of an unranked play, shown until the first object.
    private fun createUnrankedSprite() {
        if (mods.values.all { it.isRanked } && !Multiplayer.isRemoveSliderLock()) {
            return
        }

        val sprite = Sprite(SkinTextures.get("play-unranked"))
        sprite.anchor = Anchor.TopCenter
        sprite.origin = Anchor.Center
        sprite.setPosition(0f, 80f)

        tree.overObjects += sprite
        unrankedSprite = sprite
    }

    private fun createSkipButton() {
        skipButton = null

        if (skipTime <= 1) {
            return
        }

        // The chat's height is in window pixels, the HUD's are scaled.
        val paddingBottom = if (Multiplayer.isConnected) Multiplayer.roomScene!!.chat.buttonHeight else 0f

        val button = SkipButton()
        button.anchor = Anchor.BottomRight
        button.origin = Anchor.BottomRight
        button.y = (-paddingBottom / hud.factor).px
        button.alpha = 0.7f

        hud += button
        skipButton = button
    }

    // The name the score is shown with: the player's, the replay's, or the team's in a team versus room.
    private fun playerName(): String = when {
        isWatchingRecording -> gameplay.results.replayStat!!.playerName
        isReplaying -> replay!!.getStat()!!.playerName
        Multiplayer.room?.isTeamVersus == true -> Multiplayer.player!!.team.toString()
        else -> OsuSettings.onlineUsername
    }

    // The text scrolling through the top of the screen while a replay is watched.
    private fun createReplayMarquee() {
        if (!isReplaying || Settings[OsuSettings.HideReplayMarquee]) {
            return
        }

        val metadata = playableBeatmap.metadata
        val text = Text()
        text.text = "Watching ${stat.playerName} play ${metadata.artist} - ${metadata.title} [${metadata.version}]"
        text.setPosition(GameplayHUD.REFERENCE_WIDTH + 5f, REPLAY_MARQUEE_Y)
        text.alpha = 0.7f

        hud.add(0, text)
        replayMarquee = text
    }

    private fun createBreaks() {
        val breakAnimator = BreakAnimator(tree.overObjects, stat, hud)
        breakAnimator.onEnding = {
            if (Multiplayer.isMultiplayer) {
                Multiplayer.roomScene?.chat?.hide()
            }
        }
        this.breakAnimator = breakAnimator
        backdrop.breakAnimator = breakAnimator

        breaks = BreakController(loaded.breakPeriods, breakAnimator,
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
    }

    // The controls of a replay watched: designed in dp, so they're not in the scaled HUD, added with it in start().
    private fun createReplayControls(): ReplayControls {
        val controls = ReplayControls()

        controls.onPauseToggle = { isPlaybackPaused ->
            updateThread {
                if (isPlaybackPaused) {
                    gameplayClock.pause()
                    activeObjects.stopLoopingSamples()
                    video.pause()
                } else if (!isPaused) {
                    if (!gameplayClock.isRunning) {
                        gameplayClock.start()
                    }
                    activeObjects.playLoopingSamples()
                    video.resume()
                }
            }
        }

        controls.onBackgroundBrightnessChanged = backdrop::setBrightness
        controls.updateSeekPosition(gameplayClock.time, firstObjectStartTime, lastObjectEndTime)
        controls.onSeek = { targetTime -> updateThread { seekTo(targetTime) } }
        return controls
    }

    //endregion

    //region Starting

    /**
     * Starts gameplay, once the loader is done.
     *
     * @param beatmapOffset The offset of the beatmap set, in milliseconds, from its options.
     */
    fun start(beatmapOffset: Int) {
        val music = OsuGame.music

        // The clock follows the music.
        gameplayClock.changeSource(MusicClock(music))

        // Ensure user-defined offset has time to be applied.
        gameplayClock.userGlobalOffset = OsuSettings.offset / 1000
        gameplayClock.userBeatmapOffset = beatmapOffset / 1000f

        val firstObjectTimePreempt = playableBeatmap.hitObjects.objects[0].timePreempt.toFloat() / 1000
        gameplayClock.seek(min(gameplayClock.time, firstObjectStartTime - firstObjectTimePreempt))
        startTime = gameplayClock.time

        music.volume = OsuSettings.musicVolume

        gameplayClock.start()
        SkinTextures.startPlayTracking()

        if (skipTime <= 1 && Multiplayer.isConnected) {
            Multiplayer.roomScene!!.chat.hide()
        }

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

        if (!isHUDEditorMode && !isReplaying && context.aimAutomation == null) {
            Input.dispatchHistoricalMoves = true
        }

        // Topmost first: the replay's bar and popups, the HUD, then the replay's gestures, which take every other press,
        // over the cursors' layer.
        val root = tree.root
        hudLayer += hud
        replayControls?.let { root += it.gestureLayer }
        root += hudLayer
        replayControls?.let { root += it }
        Gameplay.replaceCurrentScene(gameplayScene)

        if (isHUDEditorMode) {
            Toasts.show(Res.string.hudEditor_back_for_menu)
        }
    }

    //endregion

    //region Update

    private fun update(dt: Float) {
        if (!gameplay.isReadyToStart || isFinished) {
            return
        }

        input.lastStepTime = Platform.uptimeMillis
        profile.start()
        val time = gameplayClock.time

        multiplayer.update(dt, context.timing.speedMultiplier, stat)
        profile.mark("multiplayer")

        if (!isGameOver) {
            updateRate()
        }

        replayControls?.updateSeekPosition(time, firstObjectStartTime, lastObjectEndTime)

        replayInput?.update(time, dt)
        cursorPresenter.update(time, dt, isReplaying, stat.combo)
        controlPoints.update(time)
        profile.mark("input and cursors")

        if (!isGameOver) {
            breaks.update(time)
        }

        if (spawner.isDone && activeObjects.areAllJudged) {
            cursorPresenter.onBreak(true)
        }

        if (isDrainingHealth && healthProcessor.drain(dt, spawner.distanceToNextObject) && onHealthDepleted()) {
            return
        }
        profile.mark("breaks and health")

        updateComboBurst()
        activeObjects.removeExpired()
        profile.mark("expiry")

        updateHudAndAnimations(dt)
        profile.mark("HUD")
        activeObjects.update(dt, time, Multiplayer.isRemoveSliderLock())
        profile.mark("judgement")

        video.update(time, context.timing.speedMultiplier)
        profile.mark("autoplay and video")

        spawner.spawnFollowPoints(time)
        profile.mark("follow points")

        val isPastMusic = spawner.spawn(time, controlPoints.timingPoint, totalLength, ::onObjectLifetimeStart)
        profile.mark("spawn")

        // A mod's condition asked the play to start again, see onFail.
        if (failBehavior == IModHasFailCondition.FailBehavior.Restart && !isGameOver) {
            gameOver()

            if (!Multiplayer.isMultiplayer) {
                gameplay.retry()
            }
        }

        updateMetronomeAndMuted()

        if (updateEnd(dt, isPastMusic) || updateSkipButton()) {
            return
        }

        judgements.onStep()
        profile.end("end")
    }

    // Follows the rate of the mods changing it over time and of the replay controls.
    private fun updateRate() {
        val modRate = rateAdjustingMods.calculateRate((gameplayClock.time * 1000).toDouble())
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
        gameplayClock.rate = speedMultiplier
    }

    // Called once health ran out and no life is left: the play fails, though it goes on in multiplayer.
    // Returns whether the step ends there.
    private fun onHealthDepleted(): Boolean {
        if (Multiplayer.isMultiplayer) {
            if (!hasFailed) {
                Toasts.show("You failed but you can continue playing.")
            }
            hasFailed = true
            return false
        }

        gameOver()
        return true
    }

    private fun updateComboBurst() {
        val comboBurst = comboBurst ?: return

        if (stat.combo == 0) {
            comboBurst.breakCombo()
        } else {
            comboBurst.checkAndShow(stat.combo)
        }
    }

    private fun updateHudAndAnimations(deltaTime: Float) {
        hud.onGameplayUpdate(this, deltaTime)
        breakAnimator!!.update(deltaTime)
        countdown?.update(deltaTime)
    }

    private fun onObjectLifetimeStart() {
        isDrainingHealth = true

        // Only once: the sign fades out as the first object shows.
        unrankedSprite?.transformsAt(1.5f) {
            scaleTo(1.5f, 0.5f)
                .fadeOut(0.5f)
        }
        unrankedSprite = null
    }

    // The metronome, and the volume of the music under Muted.
    private fun updateMetronomeAndMuted() {
        val musicVolume = context.musicVolumeAt(stat.combo)

        metronome?.let {
            it.update(gameplayClock.time, controlPoints.timingPoint)

            // The metronome is heard as the music isn't.
            if (musicVolume != null) {
                it.setVolume(1 - musicVolume)
            }
        }

        if (gameplayClock.time >= 0 && musicVolume != null) {
            OsuGame.music.volume = OsuSettings.musicVolume * musicVolume
        }
    }

    // Ends the attempt two seconds after its last object is judged, or once an object starts after the music.
    // Returns whether the step ends there, as the HUD editor plays the attempt again.
    private fun updateEnd(dt: Float, isPastMusic: Boolean): Boolean {
        val isJudged = spawner.isDone && activeObjects.areAllJudged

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
        gameplayClock.seek(startTime)
        prepareAttempt(null, null, loadBeatmapSkin = false)
        backdrop.apply()
        stat.reset()
        skip(force = true)
    }

    // Removes the skip button once the intro is over, or skips once it's pressed. Returns whether the step ends there.
    private fun updateSkipButton(): Boolean {
        val button = skipButton ?: return false

        if (gameplayClock.time > skipTime - 1f) {
            multiplayer.hideChat()
            removeSkipButton()
            return false
        }

        if (isSkipPressed) {
            isSkipPressed = false
            removeSkipButton()
            skip()
            return true
        }

        // Pressed within 250 pixels of the space from its bottom right corner, in osu!pixels.
        val area = tree.objectPlayfield.visibleArea
        val radius = 250 * area.width / Playfield.SPACE_WIDTH

        for (i in cursors.indices) {
            val position = cursors[i]!!.getLatestNonUpEvent()?.playfieldPosition ?: continue

            if (Utils.squaredDistance(position.x, position.y, area.z, area.w) < radius * radius) {
                if (Multiplayer.isConnected) {
                    multiplayer.requestSkip {
                        SkinSounds.get("menuhit").play()
                        button.isVisible = false
                    }
                } else {
                    removeSkipButton()
                    skip()
                }
                return true
            }
        }

        return false
    }

    private fun removeSkipButton() {
        skipButton?.removeSelf()
        skipButton = null
    }

    /**
     * Skips the intro, to the time before the first object, while the skip button is shown.
     */
    fun skip() {
        skip(force = false)
    }

    private fun skip(force: Boolean) {
        multiplayer.hideChat()

        if (gameplayClock.time > skipTime - 1f && !force) {
            return
        }

        SkinSounds.get("menuhit").play()

        val difference = skipTime - gameplayClock.time
        gameplayClock.seek(skipTime)

        updateThread {
            updateHudAndAnimations(difference)
            video.seekTo(gameplayClock.time)
            removeSkipButton()
        }
    }

    //endregion

    //region Ending

    // Ends the attempt once its objects are judged: its replay is saved and its results are shown.
    private fun finish() {
        stop()

        BeatmapSkinManager.setSkinEnabled(false)
        activeObjects.clear()

        stat.time = currentTimeMillis()

        var replayPath: String? = null
        val recording = if (isReplaying) null else replay

        if (recording != null) {
            replayPath = GameFolders.scorePath + newReplayFilename()
            recording.setStat(stat)
            recording.save(replayPath)
        }
        tree.resetPlayfieldSize()

        val results = gameplay.results

        if (startedFromHUDEditor) {
            Gameplay.returnToPreviousScene()
        } else {
            if (isWatchingRecording) {
                // The replay watched, so it can be watched again.
                results.load(results.replayStat!!, null, OsuGame.music, this.replayPath, null, loaded.beatmapInfo)
            } else {
                // A generated replay's play is shown as its player's.
                replay?.takeIf { it.isGenerated }?.let { stat.playerName = it.getStat()!!.playerName }

                if (Multiplayer.isConnected) {
                    Multiplayer.log("Match ended, moving to results scene.")
                    Multiplayer.roomScene!!.chat.show()

                    async { runSafe { RoomAPI.submitFinalScore(stat.toJson()) } }

                    Toasts.show("Loading room statistics...")
                }
                results.load(stat, loaded.beatmapInfo, OsuGame.music, replayPath, parsedBeatmap.md5, null)
            }
            OsuGame.music.volume = 0.2f
            Gameplay.replaceCurrentScene(results.scene!!)
        }

        // The next attempt loads the beatmap again.
        gameplay.onFinished()

        // Resume difficulty calculation.
        DifficultyCalculationManager.calculateDifficulties()
        Input.dispatchHistoricalMoves = false

        video.release()
    }

    // Stops the attempt: nothing of it is updated nor plays anymore.
    private fun stop() {
        if (!isFinished) {
            logPoolMisses()
        }
        isFinished = true

        activeObjects.stopLoopingSamples()
        video.cancelLoading()
    }

    /**
     * Ends this attempt as the play is left: it's taken out of the scene, and the music goes back to the preview of
     * the selected beatmap. Its video is released by [dispose], once its scene isn't shown anymore.
     */
    internal fun leave() {
        stop()

        backdrop.removeBorder()
        activeObjects.clear()

        if (::hud.isInitialized) {
            hud.removeSelf()
        }
        hudLayer.removeSelf()
        replayControls?.gestureLayer?.removeSelf()
        replayControls?.removeSelf()

        resumePreview()
        tree.resetPlayfieldSize()
    }

    // Plays the preview of the selected beatmap again, from where the music was unless it was about to end.
    private fun resumePreview() {
        val selectedBeatmap = BeatmapSelection.beatmap

        if (selectedBeatmap == null || Multiplayer.isMultiplayer || !Settings[OsuSettings.PlayMusicPreview]) {
            return
        }

        val music = OsuGame.music
        val msPassed = gameplayClock.time * 1000

        // osu!stable restarts the song back to preview time when the player is in the last 10 seconds *or* 2% of the
        // beatmap.
        val continuePreview = msPassed < totalLength - 10000 && msPassed / totalLength < 0.98f
        val position = music.position

        async {
            music.stop()
            music.preLoad(selectedBeatmap.audioPath)

            // Song select starts it over at the preview point whenever it ends.
            val previewPoint = music.previewPoint(selectedBeatmap)
            music.playPreview(if (continuePreview) position else previewPoint, previewPoint, OsuSettings.musicVolume)
        }
    }

    /**
     * Releases what this attempt holds once its scene isn't shown anymore: its video.
     */
    internal fun dispose() {
        video.release()
    }

    /**
     * Lets this attempt go as another one replaces it, from the pause menu: nothing of it plays anymore.
     */
    internal fun release() {
        stop()
        dispose()
        gameplayClock.changeSource(null)
    }

    // What the pools had to create while playing, each a stall: the pools should be filled with it beforehand.
    private fun logPoolMisses() {
        SkinTextures.stopPlayTracking()
        Logger.i(TAG, "Created while playing: " + pools.missSummary() + ", textures: " + SkinTextures.loadsWhilePlaying)
    }

    // The file name of a replay saved now.
    private fun newReplayFilename(): String {
        val time = currentTimeMillis().toString()
        return MD5Calculator.getStringMD5(loaded.beatmapInfo.filename + time) +
            time.substring(0, min(3, time.length)) + Replay.FILE_EXTENSION
    }

    /**
     * Saves the replay of a failed attempt, its objects not judged counted as misses, and its score when it has one.
     *
     * @return Whether it was saved: a replay watched isn't.
     */
    fun saveFailedReplay(): Boolean {
        stat.time = currentTimeMillis()

        val recording = replay

        if (recording == null || isReplaying) {
            Toasts.showLong(Res.string.message_save_replay_failed)
            return false
        }

        // The objects not judged are missed.
        val registerMiss = { id: Int ->
            stat.registerHit(0, false, false)
            recording.addObjectScore(id, ResultType.MISS)
        }
        activeObjects.forEachUnjudged(registerMiss)
        spawner.skipRemaining(registerMiss)

        val replayFilename = newReplayFilename()

        recording.setStat(stat)
        recording.save(GameFolders.scorePath + replayFilename)

        if (stat.totalScoreWithMultiplier > 0) {
            stat.replayFilename = replayFilename
            stat.beatmapMD5 = loaded.beatmapInfo.md5

            val scoreInfo = stat.toScoreInfo()

            async {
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

    override fun pause() {
        if (isPaused) {
            return
        }

        if (isHUDEditorMode) {
            hud.onBackPress()
            return
        }

        if (Multiplayer.isMultiplayer) {
            if (multiplayer.onBackPress()) {
                // Room being null can happen when the player disconnects from socket while playing
                multiplayer.submitFinalScore(stat)

                Multiplayer.log("Player left the match.")
                gameplay.quit()
            }
            return
        }

        if (isGameOver) {
            // Finishes the fail animation now.
            OsuGame.music.setFrequencyForcefully(FailAnimation.MIN_FREQUENCY)
            return
        }

        activeObjects.stopLoopingSamples()

        if (context.aimAutomation == null && !isReplaying) {
            input.releaseAll()
        }

        freeze()
        showPauseMenu(isFail = false)
    }

    fun resume() {
        if (!isPaused) {
            return
        }

        gameplayScene.ignoreUpdate = false
        hud.ignoreUpdate = false

        pauseMenu?.hide()
        pauseMenu = null

        isPaused = false

        if (isGameOver) {
            gameplay.quit()
            return
        }

        if (!gameplayClock.isRunning && replayControls?.isPlaybackPaused != true) {
            gameplayClock.start()
            video.resume()
            activeObjects.playLoopingSamples()
        }
    }

    // Stops the gameplay where it is, as it's paused or failed.
    private fun freeze() {
        video.pause()
        gameplayClock.pause()
        isPaused = true

        gameplayScene.ignoreUpdate = true
        hud.ignoreUpdate = true
    }

    private fun showPauseMenu(isFail: Boolean) {
        pauseMenu = PauseMenu(this, isFail).also { it.show() }
    }

    // Fails the play when a mod's fail condition is met by a judgement, see IModHasFailCondition. A restart happens
    // in the next update, as the objects of this one are judged.
    private fun onFail(behavior: IModHasFailCondition.FailBehavior) {
        failBehavior = behavior

        if (behavior == IModHasFailCondition.FailBehavior.Fail) {
            stat.changeHp(-1.0f)
            gameOver()
        }
    }

    private fun gameOver() {
        if (isGameOver) {
            return
        }
        isGameOver = true

        if (!isReplaying) {
            input.releaseAll()
        }

        if (Multiplayer.isMultiplayer) {
            if (Multiplayer.isConnected) {
                Multiplayer.log("Player has lost, moving to room scene.")
            }
            multiplayer.submitFinalScore(stat)
            gameplay.quit()
            return
        }

        activeObjects.stopLoopingSamples()

        if (failBehavior == IModHasFailCondition.FailBehavior.Restart) {
            freeze()
            return
        }

        SkinSounds.get("failsound").play()
        isDrainingHealth = false

        failAnimation = FailAnimation(
            OsuGame.music, tree.objectPlayfield, tree.behindObjects, context.timing.speedMultiplier,
            onSpeedChanged = video::setPlaybackSpeed,
            onFinished = {
                failAnimation = null
                freeze()
                showPauseMenu(isFail = true)
            }
        )
    }

    //endregion

    //region Seeking

    private fun seekTo(targetTimeSeconds: Float) {
        if (isFinished) {
            return
        }

        val clampedTime = MathUtils.clamp(targetTimeSeconds, firstObjectStartTime, lastObjectEndTime)
        val targetMs = clampedTime * 1000

        // Every object is taken out of the playfield, given back to the pools.
        activeObjects.expireAll()

        val playfield = tree.objectPlayfield

        // The judgements went with their objects, their particles are the playfield's.
        playfield.particles.clear()

        // Remove follow points spawned for objects before the seek point.
        pools.followPoints.clearAll(playfield.underlay)

        isDrainingHealth = false
        leadOut = 0f
        scoreProcessor.resetCombo()
        healthProcessor.reset()
        isGameOver = false
        failBehavior = null
        hasFailed = false

        // Clear pending cursor events.
        for (cursor in cursors) {
            if (cursor != null) {
                cursor.reset(Platform.uptimeMillis, 0f)
                cursor.latestProcessedDownEventIndex = 0
                cursor.latestProcessedEventIndex = 0
            }
        }

        controlPoints.seekTo(targetMs)

        // Objects are spawned again from the first one not judged at the target.
        val reconstruction = scoreReconstruction.reconstruct(targetMs, if (isReplaying) replay!!.objectData else null)
        spawner.seekTo(reconstruction.objectCount)

        if (reconstruction.isStarted) {
            isDrainingHealth = true
        }

        // The break the target is in is shown from there.
        val isInBreak = breaks.seekTo(targetMs)

        if (isInBreak) {
            isDrainingHealth = false
        }

        hud.onBreakStateChange(isInBreak)
        hud.onNoteHit(stat)
        hud.onSeek()

        // The presses up to the target are played again for the HUD elements that depend on them. A replay's cursor
        // movements are played back from the start again.
        replayInput?.seekTo(clampedTime)
        cursorPresenter.seekTo(clampedTime)

        updatePerformance(spawner.objectIndex - 1)

        // The rate of the mods at the target may differ from the current one, and FrameStableClock.seek() subtracts
        // (userGlobalOffset * rate) from the position of the music, so the rate is updated first.
        if (rateAdjustingMods.isNotEmpty()) {
            val speedMultiplier = rateAdjustingMods.calculateRate(targetMs.toDouble()) * (replayControls?.rate ?: 1f)

            if (speedMultiplier != context.timing.speedMultiplier) {
                setSpeedMultiplier(speedMultiplier)
            }
        }

        // Seeks the music with the clock.
        gameplayClock.seek(clampedTime)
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
        get() = gameplayClock.time

    //endregion

    /**
     * The skip button. While a replay is played its press is its own, as the replay's cursors don't take touches;
     * otherwise a press goes through to the cursors, which skip when pressed near it (see updateSkipButton).
     */
    private inner class SkipButton : AnimatedSprite(skinFrames("play-skip", orStatic = true), 60f) {
        override fun onInputEvent(event: InputEvent): Boolean {
            if (isReplaying && !isGameOver && event is PointerEvent && event.action == PointerEvent.Action.Down) {
                isSkipPressed = true
                return true
            }
            return super.onInputEvent(event)
        }
    }

    /**
     * The scene of the attempt, which steps the gameplay as it updates and gives the cursors the input none of its
     * components took.
     */
    private inner class GameplayScene : Scene() {
        val session
            get() = this@GameplaySession

        private val stopwatch = Stopwatch()
        private val profile = UpdateProfile(TAG, "scene update")
        private var lastRootWidth = 0f
        private var lastRootHeight = 0f
        private var areModIconsAnimated = false

        init {
            // The root covers the whole scene instead of keeping its safe area.
            padding = Padding.Zero
            timing.source = gameplayClock
            this += tree.root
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

        override fun onInputEvent(event: InputEvent): Boolean {
            // The replay controls, the HUD, then the cursors' layer (PlayerInput), through Verktex's routing.
            if (super.onInputEvent(event)) {
                return true
            }

            // Back and the menu key pause the play, or resume it, from the update thread, which owns the gameplay
            // state.
            if (event is KeyboardEvent && (event.isBackPress ||
                    event.action == KeyboardEvent.Action.Down && event.key == KeyboardEvent.Key.Menu)) {
                updateThread { if (isPaused) resume() else pause() }
                return true
            }
            return false
        }

        override fun onUpdate(clock: FrameClock) {
            val deltaTime = clock.elapsedFrameTime
            val root = tree.root

            // The playfield follows the size of the window, which is only known after the first layout.
            if (root.bounds.width != lastRootWidth || root.bounds.height != lastRootHeight) {
                lastRootWidth = root.bounds.width
                lastRootHeight = root.bounds.height
                tree.applyPlayfieldSize()
                backdrop.apply()
            }

            if (!areModIconsAnimated) {
                areModIconsAnimated = true
                animateModIcons()
            }

            failAnimation?.update(deltaTime)
            updateReplayMarquee(deltaTime)

            stopwatch.restart()
            profile.start()

            do {
                // The scene's clock only paces the animations, it must be advanced here. Each step moves it at most a
                // frame-stable amount, more steps are taken while it is catching up.
                gameplayClock.processFrame()
                this@GameplaySession.update(gameplayClock.elapsedFrameTime)
                profile.mark("gameplay steps")

                for (i in cursors.indices) {
                    cursors[i]!!.reset(input.lastStepTime, gameplayClock.time * 1000)
                }

                super.onUpdate(clock)
                profile.mark("components")
                // 10ms of allowance when catching up.
            } while (gameplayClock.requiresCatchUp && stopwatch.elapsedSeconds < 0.01f)

            profile.end("end")
        }

        // The mod icons shrink in, then fade out one after the other.
        private fun animateModIcons() {
            for (i in 0 until modIcons.size) {
                val finalTimeOffset = i * 0.25f

                modIcons[i].transformsNow {
                    scaleTo(1f, 0.25f)
                        .delay(2 - finalTimeOffset)
                        .fadeOut(0.5f)
                        .scaleTo(1.5f, 0.5f)
                }
            }

            modIcons.clear()
        }

        private fun updateReplayMarquee(deltaTime: Float) {
            val text = replayMarquee ?: return
            val textWidth = text.bounds.width
            val hudWidth = hud.bounds.width
            val distance = hudWidth + 5 + textWidth
            val x = text.x.resolve(0f) - distance / 40f * deltaTime

            text.setPosition(if (x < -textWidth) hudWidth + 5f else x, REPLAY_MARQUEE_Y)
        }
    }

    companion object {
        const val CursorCount = Replay.CursorCount

        private const val TAG = "GameplaySession"

        // The player of a generated replay, as osu! names Autoplay.
        private const val GENERATED_REPLAY_PLAYER = "osu!"

        // The height the replay marquee scrolls at, in the HUD.
        private const val REPLAY_MARQUEE_Y = 140f

        /**
         * The attempt shown in the current scene, null when gameplay isn't the current scene.
         */
        val current: GameplaySession?
            get() = (Verktex.scene as? GameplayScene)?.session
    }
}
