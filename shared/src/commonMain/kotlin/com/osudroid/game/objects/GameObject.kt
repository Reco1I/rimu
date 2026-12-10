package com.osudroid.game.objects

import com.reco1l.verktex.time.FrameClock
import com.osudroid.game.GameplayContext
import com.reco1l.verktex.ui.clearTransforms
import com.osudroid.beatmaps.hitwindows.HitWindow
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.HitSampleInfo
import com.osudroid.game.samples.GameplayHitSampleInfo
import com.osudroid.game.CursorEvent
import com.reco1l.verktex.data.Vec2
import com.osudroid.game.HitResult
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.skin.MainCirclePiece
import com.osudroid.ui.skin.SkinComponent
import com.osudroid.ui.skin.HitLightingPiece
import com.osudroid.ui.skin.legacy.LegacySkin
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.ui.TimedStates
import com.reco1l.verktex.ui.latestTransformEndTime
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.Proxy
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.lifetime.ComponentPool
import com.reco1l.verktex.ui.lifetime.PoolableContainerWithLifetime
import kotlin.math.max

/**
 * A hit object of gameplay, as osu!lazer's `DrawableHitObject`: a container filling the layer it's added to, at its
 * origin, so its pieces keep the positions of the layer (osu!pixels in the playfield). Pieces that draw in another
 * layer than the object's (approach circles above every object, for example) are drawn there through a [Proxy], see
 * [drawIn].
 *
 * It's pooled, as lazer's: one is made for each hit object alive at once, kept in a [ComponentPool] of its kind, and
 * applied to the [HitObjectLifetimeEntry] of each hit object it shows as its lifetime starts ([apply]), setting
 * itself up from it ([onApply]); it gives its pieces back and goes back to its pool as the lifetime ends ([free],
 * [onFree]).
 *
 * It judges itself in its own update ([updateJudgement]), as lazer's do, asking the context's
 * [com.osudroid.game.GameplayContext.hitPolicy] whether it can be hit, then sets the end of its entry's lifetime. The
 * layer of the objects updates them in the order they start. Its pieces are updated, animated and drawn as the
 * children of any container.
 */
abstract class GameObject(

    /**
     * What the objects of the attempt depend on and share: the mods, the playfield, the pools, the cursors and the
     * judgement.
     */
    protected val context: GameplayContext

) : PoolableContainerWithLifetime<HitObjectLifetimeEntry>() {

    /**
     * The hit object of the beatmap this object plays, of the type of its subclass.
     */
    abstract val hitObject: HitObject

    /**
     * The index of [hitObject] in the beatmap, which the judgements are given.
     */
    var id = -1
        private set

    /**
     * The time the object is hit at, in seconds since the start of the beatmap.
     */
    var hitTime = 0f
        private set

    /**
     * The position of this object in the playfield, in osu!pixels.
     */
    var position = Vec2.Zero
        protected set

    /**
     * How this object looks under the mods of the play.
     */
    protected lateinit var appearance: ObjectAppearance
        private set

    /**
     * Judges this object.
     */
    protected val judgements = context.judgements

    /**
     * Whether the object ends its combo.
     */
    protected open val endsCombo: Boolean
        get() = hitObject.isLastInCombo

    /**
     * Whether the start of this object was judged.
     */
    var startHit = false
        protected set

    init {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    /**
     * Sets the object up to show the hit object of [entry]: subclasses set up their own state and pieces after this.
     */
    override fun onApply(entry: HitObjectLifetimeEntry) {
        super.onApply(entry)

        val hitObject = entry.hitObject
        id = entry.id
        hitTime = hitObject.startTime.toFloat() / 1000
        position = hitObject.gameplayStackedPosition
        appearance = context.appearanceOf(hitObject)

        startHit = false
        firstJudgementTime = Float.NaN
        judgedLifetimeEnd = Float.NaN
        isLightingLookedUp = false
        lighting = null
        alpha = 1f
    }

    /**
     * Gives back the pieces the object borrowed, as it's freed: subclasses give back the rest of what they hold
     * first.
     */
    override fun onFree(entry: HitObjectLifetimeEntry) {
        super.onFree(entry)
        releasePieces()
        clearTransforms()
    }

    /**
     * Adds this object to the playfield, in the layer it's drawn in, as its lifetime starts. Newer objects are below
     * older ones.
     */
    open fun addToPlayfield() {
        context.playfield.objects.add(0, this)
    }

    // The time the first judgement is given since the lifetime started, as the object is added in the middle of a
    // step; NaN once judged.
    private var firstJudgementTime = Float.NaN

    /**
     * Has the first judgement of the object, in its next update, cover [time] seconds, the time since its lifetime
     * started, instead of the update's.
     */
    fun judgeFirstOver(time: Float) {
        firstJudgementTime = time
    }

    /**
     * Judges the object and updates what follows its judgement, [dt] seconds after the previous update.
     */
    protected abstract fun updateJudgement(dt: Float)

    override fun onUpdate(clock: FrameClock) {
        val entry = entry

        if (entry != null && judgements.isJudging) {
            val dt = if (firstJudgementTime.isNaN()) clock.elapsedFrameTime else firstJudgementTime
            firstJudgementTime = Float.NaN

            updateJudgement(dt)

            val lifetimeEnd = lifetimeEnd
            entry.lifetimeEnd = if (lifetimeEnd == Float.MAX_VALUE) Double.POSITIVE_INFINITY else lifetimeEnd.toDouble()
        }

        super.onUpdate(clock)
    }

    open fun playLoopingSamples() {}

    open fun stopLoopingSamples() {}

    /**
     * The samples of gameplay that play [samples], at the rate of the music when the beatmap asks it, added to
     * [created]. They're given back with [releaseHitSamples].
     */
    protected fun addHitSamples(created: MutableList<GameplayHitSampleInfo>, samples: List<HitSampleInfo>) {

        for (i in samples.indices) {
            val sample = GameplayHitSampleInfo.obtain()
            sample.init(samples[i])

            if (context.samplesMatchPlaybackRate) {
                sample.frequency = context.timing.speedMultiplier
            }

            created.add(sample)
        }
    }

    /**
     * Gives back the samples [addHitSamples] made, emptying [samples].
     */
    protected fun releaseHitSamples(samples: MutableList<GameplayHitSampleInfo>) {
        for (i in samples.size - 1 downTo 0) {
            samples[i].release()
        }
        samples.clear()
    }

    // The results checkPresses returns, reused so that judging allocates nothing.
    private val hitResult = PressResult.Hit()
    private val shakeResult = PressResult.Shake()

    /**
     * Checks the presses of the current frame against this [GameObject].
     *
     * While the object can be hit (the context's [com.osudroid.game.GameplayContext.hitPolicy]), it consumes the
     * presses not processed yet, even those that don't hit it, which enforces the start time ordered hit policy
     * (notelock). Otherwise it consumes nothing and only looks at the presses on it, which shake it, as osu!lazer's
     * objects do. A press that hits the object or shakes it is claimed ([CursorEvent.isClaimed]), so that the objects
     * under it, locked behind it and updated after it, don't shake for it.
     *
     * @param hitObject The [HitObject] hit: this object's, or a part of it (the head of a slider).
     * @param objectElapsedTime The elapsed time since the start of this [GameObject], in seconds.
     * @return What the presses do: a [PressResult.Hit] or [PressResult.Shake] is only valid until the next check.
     */
    protected fun checkPresses(hitObject: HitObject, objectElapsedTime: Double): PressResult {
        if (!context.hitPolicy.isHittable(this)) {
            return checkNotelockedPresses(hitObject)
        }

        val cursorCount = context.cursors.size

        // When the aim is automated, we only need to check if a cursor is pressed.
        if (context.aimAutomation != null) {
            for (i in 0 until cursorCount) {
                val cursor = context.cursor(i)
                val events = cursor.downEvents
                val size = events.size

                while (cursor.latestProcessedDownEventIndex < size) {
                    val event = events[cursor.latestProcessedDownEventIndex++]

                    if (canHit(event, hitObject.hitWindow!!)) {
                        return hitResult.with(event)
                    }
                }
            }

            return PressResult.Ignore
        }

        // When the presses are automated, we need to check two cases:
        // 1. If a cursor flows over the object when it is hittable.
        // 2. If a cursor is pressed while it is over the object when it is hittable.
        val pressAutomation = context.pressAutomation
        if (pressAutomation != null) {
            val leniency = pressAutomation.pressLeniency / 1000

            for (i in 0 until cursorCount) {
                val cursor = context.cursor(i)
                val events = cursor.events
                val size = events.size

                if (size > 0) {
                    while (cursor.latestProcessedEventIndex < size) {
                        val event = events[cursor.latestProcessedEventIndex++]

                        if (event.isActionUp) {
                            continue
                        }

                        val isHit = isHit(hitObject, event)

                        // Case 1
                        if (event.isActionDown && isHit && canHit(event, hitObject.hitWindow!!)) {
                            return hitResult.with(event)
                        }

                        // Case 2
                        if (objectElapsedTime >= -leniency && isHit) {
                            return hitResult.with(event)
                        }
                    }
                } else {
                    // If there are no new events, check the latest event.
                    val event = cursor.latestEvent

                    // Only consider case 2 in this scenario, as the event should logically be marked as a move event
                    // even if it's a down event (no new events mean the user keeps pressing on the same spot).
                    if (event != null && !event.isActionUp && objectElapsedTime >= -leniency && isHit(hitObject, event)) {
                        return hitResult.with(event)
                    }
                }
            }

            return PressResult.Ignore
        }

        // In regular gameplay, we need to iteratively check whether one or more cursors is on the object while a cursor
        // is being pressed.
        var earlyPressTime = Float.NaN

        for (i in 0 until cursorCount) {
            val cursor = context.cursor(i)
            val downEvents = cursor.downEvents
            val downEventsSize = downEvents.size

            // Consume down events that have not been processed yet, even those that are already past the hit threshold.
            // This ensures that start time ordered hit policy (aka "notelock") is enforced correctly.
            while (cursor.latestProcessedDownEventIndex < downEventsSize) {
                val downEvent = downEvents[cursor.latestProcessedDownEventIndex++]

                if (!canHit(downEvent, hitObject.hitWindow!!)) {
                    // Too early to hit the object, but it shakes it if it landed on it.
                    if (!downEvent.isClaimed && isPressOnObject(hitObject, i, downEvent)) {
                        downEvent.isClaimed = true
                        earlyPressTime = pressTime(downEvent)
                    }
                    continue
                }

                if (isPressOnObject(hitObject, i, downEvent)) {
                    downEvent.isClaimed = true
                    return hitResult.with(downEvent)
                }
            }
        }

        return if (earlyPressTime.isNaN()) PressResult.Ignore else shakeResult.at(earlyPressTime)
    }

    /**
     * Checks the presses of the current frame against this [GameObject] while it's locked behind an earlier one
     * (notelock): those that landed on it, whether or not they're in its hit window, shake it. It consumes none
     * ([com.osudroid.game.Cursor.latestProcessedDownEventIndex] is left alone) but claims those.
     */
    private fun checkNotelockedPresses(hitObject: HitObject): PressResult {
        // Automated aim or presses never shake objects.
        if (context.aimAutomation != null || context.pressAutomation != null || hitObject.hitWindow == null) {
            return PressResult.Ignore
        }

        var pressTime = Float.NaN

        for (i in 0 until context.cursors.size) {
            // The down events are the frame's: they're cleared as each frame starts (Cursor.reset).
            val downEvents = context.cursor(i).downEvents

            for (j in downEvents.indices) {
                val downEvent = downEvents[j]

                if (!downEvent.isClaimed && isPressOnObject(hitObject, i, downEvent)) {
                    downEvent.isClaimed = true
                    pressTime = pressTime(downEvent)
                }
            }
        }

        return if (pressTime.isNaN()) PressResult.Ignore else shakeResult.at(pressTime)
    }

    /**
     * Whether a press landed on this [GameObject]: the press itself, or another cursor held down at its time.
     *
     * @param hitObject The [HitObject] associated with this [GameObject].
     * @param cursorIndex The index of the cursor that pressed.
     * @param downEvent The press.
     */
    private fun isPressOnObject(hitObject: HitObject, cursorIndex: Int, downEvent: CursorEvent): Boolean {
        for (j in 0 until context.cursors.size) {
            if (cursorIndex == j) {
                // For the cursor that generated the down event, check if the event position is on the object.
                if (isHit(hitObject, downEvent)) {
                    return true
                }
            } else {
                // For the other case, we need to check the event closest to the down event and check if it is
                // on the object.
                val closestEvent = context.cursor(j).getClosestEventBefore(downEvent.systemTime)

                if (closestEvent != null && !closestEvent.isActionUp && isHit(hitObject, closestEvent)) {
                    return true
                }
            }
        }

        return false
    }

    // The time of a press, in seconds since the start of the beatmap.
    private fun pressTime(event: CursorEvent) = (event.hitTime / 1000).toFloat()

    /**
     * Determines whether a [CursorEvent] can hit this [GameObject].
     *
     * @param cursorEvent The [CursorEvent] to check.
     * @param hitWindow The [HitWindow] of this [GameObject].
     * @return `true` if the [CursorEvent] can hit this [GameObject], `false` otherwise.
     */
    private fun canHit(cursorEvent: CursorEvent, hitWindow: HitWindow): Boolean {
        if (cursorEvent.isActionUp) {
            return false
        }

        val hittableRange = (context.aimAutomation?.hittableRange(hitWindow) ?: HitWindow.MISS_WINDOW).toFloat() / 1000

        return cursorEvent.hitTime / 1000 >= (hitTime - hittableRange).toDouble()
    }

    /**
     * Determines whether a [CursorEvent] hits this [GameObject]. The determination is solely based on
     * distance, not considering timing.
     *
     * @param hitObject The [HitObject] associated with this [GameObject].
     * @param cursorEvent The [CursorEvent] to check.
     * @return `true` if the [CursorEvent] hits this [GameObject], `false` otherwise.
     */
    private fun isHit(hitObject: HitObject, cursorEvent: CursorEvent): Boolean {
        if (cursorEvent.isActionUp) {
            return false
        }

        return position.distanceSquared(cursorEvent.playfieldPosition) <= hitObject.gameplayRadius.toFloat().let { it * it }
    }

    //region Proxies

    private val proxies = ArrayList<Proxy>()
    private val freeProxies = ArrayList<Proxy>()

    /**
     * Draws [piece], one of this object's, in [layer] instead of in this object, through a [Proxy] added on top of
     * the layer. It's removed by [removeProxies].
     */
    protected fun drawIn(layer: Container, piece: Component) {
        val proxy = freeProxies.removeLastOrNull() ?: Proxy()
        proxy.target = piece
        layer += proxy
        proxies += proxy
    }

    /**
     * Removes the proxies [drawIn] added, giving the pieces back to this object.
     */
    private fun removeProxies() {
        for (i in proxies.indices) {
            val proxy = proxies[i]
            proxy.removeSelf()
            proxy.target = null
            freeProxies += proxy
        }
        proxies.clear()
    }

    //endregion

    //region Pieces

    // The pieces borrowed from the pool, given back as the object expires, and the component each is of.
    private val ownedComponents = ArrayList<SkinComponent<*>>()
    private val ownedPieces = ArrayList<Any>()

    /**
     * A piece of [component] for this object, borrowed from the [PiecePool] until it expires: it's given back with
     * the others, taken out of its parent, by [releasePieces].
     */
    protected fun <T : Any> obtain(component: SkinComponent<T>): T = own(component, context.pools.pieces.obtain(component))

    /**
     * The approach circle of this object, in the style of its [appearance], borrowed as [obtain] borrows it.
     */
    protected fun obtainApproachCircle(): Component = obtain(
        if (appearance.approachCircleStyle == ObjectAppearance.ApproachCircleStyle.Traceable) SkinComponent.TraceableApproachCircle
        else SkinComponent.ApproachCircle
    )

    /**
     * The size the approach circle starts at, relative to the object: the [appearance]'s, otherwise 3, adjusted by how
     * much the mods changed the time the object is shown before its start.
     */
    protected val approachCircleStartScale: Float
        get() = appearance.approachCircleScale ?: (3 * (hitObject.timePreempt / context.originalTimePreempt).toFloat())

    /**
     * Same as [obtain], null if no skin draws [component].
     */
    protected fun <T : Any> obtainOrNull(component: SkinComponent<T>): T? =
        context.pools.pieces.obtainOrNull(component)?.let { own(component, it) }

    private fun <T : Any> own(component: SkinComponent<T>, piece: T): T {
        ownedComponents += component
        ownedPieces += piece
        return piece
    }

    /**
     * Gives back every piece this object borrowed, its judgements' included, and the proxies drawing them, as it's
     * freed.
     */
    private fun releasePieces() {
        removeProxies()

        val pool = context.pools.pieces
        for (i in ownedPieces.indices) {
            pool.release(ownedComponents[i], ownedPieces[i])
        }
        ownedComponents.clear()
        ownedPieces.clear()
        lighting = null
    }

    //endregion

    //region Judgement effects

    private var lighting: HitLightingPiece? = null
    private var isLightingLookedUp = false

    /**
     * Shows the judgement with the texture [textureName] (`hit300`, `hit0`, `sliderpoint30`…) at ([x], [y]) in this
     * object, for an object of the given [scale], now: the judgement, drawn above every object, its particles and its
     * hit lighting, in [color]. The particles are thrown in the playfield, at ([particleX], [particleY]) and the
     * given [particleScale]. A [spinnerMiss] only fades. This object lives until they end.
     */
    protected fun showJudgement(
        textureName: String,
        x: Float,
        y: Float,
        scale: Float,
        color: Color4?,
        particleX: Float = x,
        particleY: Float = y,
        particleScale: Float = scale,
        spinnerMiss: Boolean = false
    ) {
        val playfield = context.playfield
        val time = timing.time
        val result = HitResult.fromTexture(textureName)

        playfield.particles.emit(particleX, particleY, textureName, particleScale)

        if (result != HitResult.Miss && result != HitResult.SliderPoint && result != HitResult.Tick &&
            Settings[OsuSettings.HitLighting]) {

            if (!isLightingLookedUp) {
                // Only texture skins have it.
                lighting = obtainOrNull(SkinComponent.HitLighting)
                isLightingLookedUp = true
            }

            val lighting = lighting
            if (lighting != null) {
                if (lighting.parent == null) {
                    this += lighting
                    drawIn(playfield.underlay, lighting)
                }
                lighting.play(x, y, color, scale, time)
            }
        }

        val piece = obtain(context.pools.pieces.judgement(textureName))
        this += piece
        drawIn(playfield.judgements, piece)

        piece.play(x, y, result, scale, time, spinnerMiss)
    }

    /**
     * Whether hit circles, slider ends and reverse arrows burst when they're hit: the setting, unless the mods
     * hide them (see [ObjectAppearance.showsBursts]).
     */
    protected fun areBurstsShown(): Boolean {
        return Settings[OsuSettings.BurstEffects] && appearance.showsBursts
    }

    /**
     * Plays [piece], one of this object's, being hit at the given [scale] now, drawn above every object as the
     * judgements are: a circle as its skin plays it ([MainCirclePiece.playHit]), any other piece (a reverse arrow)
     * bursting as osu!stable's do. This object lives until it ends.
     */
    protected fun burst(piece: Component, scale: Float) {
        if (piece.parent == null) {
            this += piece
        }
        drawIn(context.playfield.judgements, piece)

        piece.clearTransforms()
        piece.scale = scale
        piece.alpha = 1f

        val time = timing.time
        if (piece is MainCirclePiece) piece.playHit(scale, time) else LegacySkin.burst(piece, scale, time)
    }

    //endregion

    //region State

    /**
     * What a hit object shows of its judgement, as osu!lazer's `ArmedState`.
     */
    enum class ArmedState {
        /**
         * Not judged yet.
         */
        Idle,

        /**
         * Hit, with any result but a miss.
         */
        Hit,

        /**
         * Missed.
         */
        Miss
    }

    /**
     * The state of this object, set as it's judged, see [applyState]. It's kept on the [entry].
     */
    val state: ArmedState
        get() = entry?.armedState ?: ArmedState.Idle

    /**
     * Plays what this object shows in [state] from [time], see [TimedStates]. Called by [applyState].
     */
    protected open fun playState(state: ArmedState, time: Float) {}

    /**
     * Sets the [state] of this object and plays it from [time], now by default.
     */
    protected fun applyState(state: ArmedState, time: Float = timing.time) {
        entry!!.armedState = state
        playState(state, time)
    }

    //endregion

    //region Lifetime management

    /**
     * Whether the underlying [HitObject] of this [GameObject] has been judged in its entirety, including
     * nested [HitObject]s.
     */
    open fun isJudged(): Boolean {
        return false
    }

    /**
     * Whether the underlying [HitObject] got its final judgement. The object can stay alive afterwards, until its
     * effects end.
     */
    open fun hasFinalJudgement(): Boolean {
        return isJudged()
    }

    // The least time the lifetime ends at, set once the object is judged. NaN before.
    private var judgedLifetimeEnd = Float.NaN

    /**
     * Ends the lifetime of this object at [time] or once everything it and its pieces play ends, whichever is
     * later, see [lifetimeEnd].
     */
    protected fun endLifetime(time: Float) {
        judgedLifetimeEnd = time
    }

    /**
     * The time in seconds since the beatmap started at which this [GameObject]'s lifetime ends: never before it's
     * judged ([endLifetime]), then once what it and its pieces play in their choreographies ends, as osu!lazer's
     * `LatestTransformEndTime`.
     */
    val lifetimeEnd: Float
        get() = if (judgedLifetimeEnd.isNaN()) Float.MAX_VALUE else max(judgedLifetimeEnd, latestTransformEndTime())

    //endregion
}
