package com.osudroid.ui.test

import com.osudroid.game.replay.ReplayInputSource
import com.osudroid.mods.implementations.ModAutoplay
import com.osudroid.mods.ModHashMap
import com.osudroid.beatmaps.hitwindows.HitWindow
import com.reco1l.verktex.time.FrameClock
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.Platform
import com.reco1l.verktex.data.Vec2
import com.osudroid.GameMode
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.sections.BeatmapControlPoints
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.game.Cursor
import com.osudroid.game.CursorEvent
import com.osudroid.game.GameplayContext
import com.osudroid.game.Playfield
import com.osudroid.game.rules.HitJudging
import com.osudroid.ui.game.GameplayPlayfield
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.testing.UITestStage
import com.reco1l.verktex.time.ManualClock
import com.reco1l.verktex.ui.container.Container
import com.osudroid.utils.BitSet
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import com.osudroid.game.objects.GameObject
import com.osudroid.game.objects.HitObjectLifetimeEntry
import com.osudroid.game.objects.GameplayPools
import com.osudroid.replay.Replay
import com.osudroid.game.objects.JudgementListener
import com.osudroid.skinning.SkinTextures
import com.osudroid.skinning.BeatmapSkinManager
import com.osudroid.skinning.config.OsuSkin

/**
 * Plays gameplay objects (circles, sliders, spinners) on a playfield of their own, the way the
 * game scene does, so they can be tried in the UI test browser. Objects are spawned again once they
 * expire, in a loop, and played as [play] says.
 *
 * It judges the objects ([JudgementListener]) and makes their [GameplayContext]: their time is
 * the time of the harness, which also paces their animations, their judgements show the effects the
 * game shows and are written to the log of the test.
 */
class GameplayObjectHarness(private val stage: UITestStage) : JudgementListener {

    /**
     * How the objects are played.
     */
    enum class Play(val label: String) {
        /**
         * Hit perfectly by autoplay.
         */
        Autoplay("Autoplay"),

        /**
         * Not touched, so they're missed.
         */
        Miss("Miss"),

        /**
         * A finger spinning around the center of the playfield, for spinners.
         */
        Spin("Spin"),

        /**
         * Tapped too early to be hit, before each one's hit window, then missed: they shake, as osu!lazer's do.
         */
        EarlyTap("Tapped too early"),
    }

    /**
     * The difficulty the hit objects are created with.
     */
    val difficulty = BeatmapDifficulty(cs = 4f, ar = 9f, od = 8f, hp = 5f)

    val controlPoints = BeatmapControlPoints()

    /**
     * What the objects depend on and share: the difficulty of the harness, autoplay while they're played by it, the
     * playfield, the pools and the cursor. Made again as each loop starts.
     */
    private lateinit var context: GameplayContext

    // The color of the combo of each object, by the index given to prepare.
    private val comboColors = HashMap<HitObject, Color4>()

    /**
     * The pools the objects borrow their pieces from.
     */
    val pools = GameplayPools(SkinTextures.revision)


    // The size of the space gameplay is laid out in, as the game's: 1280 wide, in the proportions of the window.
    private val spaceWidth = Playfield.SPACE_WIDTH
    private val spaceHeight = Verktex.graphics.window.let { spaceWidth * it.windowHeight / it.windowWidth.coerceAtLeast(1) }

    // Holds the layers of the playfield, scaled to fit the stage as the game fits it in the screen. It keeps the
    // size of the game's even when the stage is smaller, as what's in it is laid out for that size. It steps the
    // harness around the update of the objects, which judge themselves, as the player does around its playfield's.
    private val area = object : Container() {
        override fun adjustParentConstraints(constraints: LayoutConstraints): LayoutConstraints {
            return LayoutConstraints(spaceWidth, spaceWidth, spaceHeight, spaceHeight)
        }

        override fun onUpdate(clock: FrameClock) {
            val deltaTime = clock.elapsedFrameTime
            this@GameplayObjectHarness.clock.time += deltaTime

            step(deltaTime)
            super.onUpdate(clock)
            endStep()
        }
    }.apply {
        setSize(spaceWidth, spaceHeight)
        anchor = Anchor.Center
        origin = Anchor.Center
        scaleOrigin = Anchor.Center
    }

    // The game's playfield.
    private val gameplayPlayfield = GameplayPlayfield().apply {
        setSpaceSize(spaceWidth, spaceHeight)
    }

    /**
     * The playfield the objects are added to, in osu!pixels, as the game's.
     */
    val playfield
        get() = gameplayPlayfield

    /**
     * How the objects are played. Changing it starts the loop again.
     */
    var play = Play.Autoplay
        set(value) {
            field = value
            restart()
        }

    private val clock = ManualClock()

    /**
     * The time on the clock of the harness, in seconds.
     */
    val elapsedTime
        get() = clock.time

    private var cursor = Cursor()

    // The cursors the objects are hit with: the one above.
    private val cursors = arrayOf<Cursor?>(cursor)

    // Plays the replay of the loop into the cursor, when a mod plays the objects (Autoplay).
    private var replayInput: ReplayInputSource? = null

    private var spinAngle = 0.0

    // The objects tapped too early so far, and whether the cursor is to be released.
    private val tappedEarly = HashSet<HitObject>()
    private var releaseEarlyTap = false

    private var current = emptyList<Spawned>()

    private var spawn: ((Double) -> List<Spawn>)? = null

    /**
     * An object of the loop: its [hitObject], how its gameplay object is made, with what the objects share, and its
     * lifetime entry, with its id.
     */
    class Spawn(
        val hitObject: HitObject,
        val createEntry: (id: Int) -> HitObjectLifetimeEntry = { id -> HitObjectLifetimeEntry(hitObject, id) },
        val create: (context: GameplayContext) -> GameObject
    )


    init {
        area.timing.source = clock
        area += gameplayPlayfield
        stage += area

        effectSteps()

        stage.onEachFrame {
            // Fits the playfield in the stage, as the game fits it in the screen.
            val bounds = stage.bounds
            area.scale = min(bounds.width / spaceWidth, bounds.height / spaceHeight)
        }

        stage.onDispose {
            expireAll()
        }
    }


    /**
     * Plays the object [factory] creates in a loop. The factory is given the time the object should
     * start at, in milliseconds on the clock of the harness, and returns the object, which the harness
     * makes and adds to the playfield.
     */
    fun loop(factory: (startTime: Double) -> Spawn) = loopAll { listOf(factory(it)) }

    /**
     * Plays the objects [factory] creates together in a loop, as [loop] plays one: each is updated
     * until its own lifetime ends, and the loop starts again once all of them have expired. The
     * factory is given the time the first object should start at.
     */
    fun loopAll(factory: (startTime: Double) -> List<Spawn>) {
        spawn = factory
        restart()
    }

    /**
     * Called as the loop starts again, before the objects are created, to clear what the previous
     * objects left on the playfield (e.g. their follow points).
     */
    var onRestart: (() -> Unit)? = null

    /**
     * Adds steps turning the effects of the hits on and off, which are settings of the game.
     */
    private fun effectSteps() {
        stage.stepLabel("Effects")
        stage.toggleStep("Bursts", Settings[OsuSettings.BurstEffects]) { Settings[OsuSettings.BurstEffects] = it }
        stage.toggleStep("Hit lighting", Settings[OsuSettings.HitLighting]) { Settings[OsuSettings.HitLighting] = it }
    }

    /**
     * Adds a step choosing how the objects are played, among [plays].
     */
    fun playStep(vararg plays: Play) {
        stage.stepLabel("Play")
        stage.optionStep("Played by", plays.toList(), play, label = { it.label }) {
            if (play != it) {
                play = it
                stage.log("Playing with ${it.label}")
            }
        }
    }

    /**
     * Applies the difficulty and control points of the harness to [hitObject], shown in the combo color of the
     * [colorIndex]-th object of the loop.
     */
    fun <T : HitObject> prepare(hitObject: T, colorIndex: Int = 0): T {
        hitObject.applyDefaults(controlPoints, difficulty, GameMode.Droid)
        hitObject.applySamples(controlPoints)
        comboColors[hitObject] = COMBO_COLORS[colorIndex % COMBO_COLORS.size]
        return hitObject
    }


    private fun restart() {
        expireAll()
        current = emptyList()
        onRestart?.invoke()

        val spawn = spawn ?: return

        // Autoplay plays the objects through its mod.
        context = createContext(isAutoplay = play == Play.Autoplay)
        cursor = Cursor()
        cursors[0] = cursor
        tappedEarly.clear()
        releaseEarlyTap = false

        // The clock only goes forward, effects of the previous objects are timed on it.
        val spawns = spawn(clock.time * 1000.0 + SPAWN_DELAY)

        // A mod playing the objects plays them through its replay, as the game does.
        val replay = context.replayCreator?.createReplay(spawns.map { it.hitObject }, context.reflectsInput)
        replayInput = replay?.let { ReplayInputSource(it, cursors, context.reflectsInput) {} }

        current = spawns.mapIndexed { id, spawned ->
            val gameObject = spawned.create(context)
            gameObject.apply(spawned.createEntry(id))
            gameObject.addToPlayfield()
            Spawned(spawned.hitObject, gameObject)
        }
    }

    private fun createContext(isAutoplay: Boolean = false) = GameplayContext(
        mods = ModHashMap().apply { if (isAutoplay) put(ModAutoplay::class) },
        healthDrain = difficulty.hp,
        originalTimePreempt = BeatmapDifficulty.difficultyRange(
            difficulty.ar.toDouble(), HitObject.PREEMPT_MAX, HitObject.PREEMPT_MID, HitObject.PREEMPT_MIN
        ).toFloat(),
        controlPoints = controlPoints,
        comboColor = { comboColors[it] ?: COMBO_COLORS[0] },
        sliderBorderColor = OsuSkin.current.slider.borderColor ?: BeatmapSkinManager.getInstance().sliderColor,
        spinnerRotationsPerSecond = GameplayContext.spinnerRotationsPerSecond(difficulty.od),
        playfieldOrNull = playfield,
        pools = pools,
        judgements = this,
        cursors = cursors,
        playsHitSamples = false
    ).also {
        it.timing.beatLength = 0.5
    }

    // Before the objects judge themselves: the presses of the frame.
    private fun step(deltaTime: Float) {
        if (current.isEmpty()) return

        if (play == Play.Spin) {
            moveSpinningCursor(deltaTime)
        } else if (play == Play.EarlyTap) {
            tapEarly()
        }

        replayInput?.update(clock.time, deltaTime)
    }

    // Once the objects judged themselves: they're freed as their lifetime ends, as the player does.
    private fun endStep() {
        val current = current
        if (current.isEmpty()) return

        var lifetimeEnd = 0f

        for (spawned in current) {
            if (!spawned.isExpired && clock.time >= spawned.gameObject.lifetimeEnd) {
                expire(spawned)
            }
            lifetimeEnd = max(lifetimeEnd, spawned.gameObject.lifetimeEnd)
        }

        // As the player does once the objects of the frame were updated.
        cursor.reset(Platform.uptimeMillis, clock.time * 1000)

        // A pause between objects.
        if (clock.time >= lifetimeEnd + 0.5f) {
            restart()
        }
    }

    private fun expireAll() {
        for (spawned in current) expire(spawned)
    }

    // A finger pressing at the start, then going around the center of the playfield.
    private fun moveSpinningCursor(deltaTime: Float) {
        spinAngle += deltaTime * SPIN_ROTATIONS_PER_SECOND * 2 * PI

        val event = CursorEvent.obtain()
        event.action = if (cursor.latestEvent == null) PointerEvent.Action.Down else PointerEvent.Action.Move
        event.systemTime = Platform.uptimeMillis
        event.trackTime = clock.time * 1000
        event.playfieldPosition = Vec2(
            Playfield.WIDTH / 2 + SPIN_RADIUS * cos(spinAngle).toFloat(),
            Playfield.HEIGHT / 2 + SPIN_RADIUS * sin(spinAngle).toFloat()
        )
        event.trackPosition = event.playfieldPosition
        cursor.addEvent(event)
    }

    // A tap on each object before its hit window, released in the next frame.
    private fun tapEarly() {
        val time = clock.time * 1000

        if (releaseEarlyTap) {
            releaseEarlyTap = false
            addEvent(PointerEvent.Action.Up, cursor.latestEvent?.playfieldPosition ?: Vec2.Zero)
        }

        for (spawned in current) {
            val hitObject = spawned.hitObject

            if (hitObject !in tappedEarly && time >= hitObject.startTime - EARLY_TAP_OFFSET) {
                tappedEarly += hitObject
                releaseEarlyTap = true
                addEvent(PointerEvent.Action.Down, hitObject.gameplayStackedPosition)
                stage.log("Tapped too early")
                return
            }
        }
    }

    private fun addEvent(action: PointerEvent.Action, position: Vec2) {
        val event = CursorEvent.obtain()
        event.action = action
        event.systemTime = Platform.uptimeMillis
        event.trackTime = clock.time * 1000
        event.playfieldPosition = position
        event.trackPosition = position
        cursor.addEvent(event)
    }

    private fun expire(spawned: Spawned) {
        if (spawned.isExpired) {
            return
        }
        spawned.isExpired = true

        spawned.gameObject.free()
    }

    private fun scoreName(score: Int) = when (score) {
        300 -> "hit300"
        100 -> "hit100"
        50 -> "hit50"
        else -> "hit0"
    }


    //region JudgementListener

    override fun onCircleJudged(id: Int, hitOffset: Float, position: Vec2, endCombo: Boolean): String? {
        // The objects of a loop share their difficulty, and so their hit window.
        val hitWindow = current.firstOrNull()?.hitObject?.hitWindow ?: return null
        val score = HitJudging.judge(hitOffset, hitWindow).score

        stage.log(if (score == 0) "Circle missed" else "Circle hit $score, offset ${(hitOffset * 1000).toInt()}ms")
        return scoreName(score)
    }

    override fun onSliderPartJudged(id: Int, part: SliderPart, isHit: Boolean, position: Vec2): String? {
        val name = part.name.lowercase()

        // A missed part only breaks the combo.
        if (!isHit) {
            stage.log("Slider $name missed")
            return null
        }

        stage.log("Slider $name hit")
        return if (part == SliderPart.Tick) "sliderpoint10" else "sliderpoint30"
    }

    override fun onSliderJudged(id: Int, result: JudgementResult, position: Vec2, endCombo: Boolean, isTracked: Boolean): String? {
        stage.log(if (result == JudgementResult.Miss) "Slider missed" else "Slider end, score ${result.score}")
        return scoreName(result.score)
    }

    override fun onSliderEnd(id: Int) = Unit

    override fun onSpinnerStart(id: Int) = stage.log("Spinner started")

    override fun onSpinnerBonus(health: Float) = Unit

    override fun onSpinnerSpin(health: Float) = Unit

    override val combo
        get() = 0

    override fun onSpinnerJudged(id: Int, result: JudgementResult, endCombo: Boolean, spins: Int): String? {
        stage.log(if (result == JudgementResult.Miss) "Spinner missed" else "Spinner judged ${result.score}")
        return scoreName(result.score)
    }

    override val isJudging = true

    override fun registerAccuracy(type: HitObjectType?, acc: Double) = Unit

    override fun onTrackingSliders(isTrackingSliders: Boolean) = Unit

    override val isFastForwarding = false


    //endregion



    private class Spawned(val hitObject: HitObject, val gameObject: GameObject) {
        var isExpired = false
    }


    companion object {
        // Longer than the time the objects are shown before their start, so they appear in a moment.
        private const val SPAWN_DELAY = 1000.0

        private const val SPIN_RADIUS = 80f

        // How long before an object starts it's tapped too early, in milliseconds: before its hit window.
        private const val EARLY_TAP_OFFSET = HitWindow.MISS_WINDOW + 100

        private const val SPIN_ROTATIONS_PER_SECOND = 3.0

        private val COMBO_COLORS = listOf(
            Color4(1f, 0.75f, 0f),
            Color4(0f, 0.8f, 0f),
            Color4(0.07f, 0.49f, 1f),
            Color4(0.95f, 0.1f, 0.22f),
        )
    }
}
