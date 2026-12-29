package com.osudroid.game.play.components

import com.osudroid.game.IGameplayEvents
import com.osudroid.beatmaps.hitobjects.HitCircle
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.beatmaps.timings.TimingControlPoint
import com.osudroid.game.GameplayContext
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.objects.GameObject
import com.osudroid.game.objects.GameplayHitCircle
import com.osudroid.game.objects.GameplaySlider
import com.osudroid.game.objects.GameplaySpinner
import com.osudroid.game.objects.HitObjectLifetimeEntry
import com.osudroid.game.objects.PoolSizes
import com.osudroid.game.objects.SliderLifetimeEntry
import com.osudroid.game.objects.StartTimeOrderedHitPolicy
import com.osudroid.ui.game.FollowPointRenderer
import com.reco1l.verktex.ui.lifetime.ComponentPool
import com.reco1l.verktex.ui.lifetime.LifetimeEntryManager
import kotlin.math.max

/**
 * The hit objects of an attempt, as osu!lazer's `HitObjectContainer`: a [HitObjectLifetimeEntry] for each hit object
 * of the beatmap, in a [LifetimeEntryManager], and the pooled [GameObject]s showing those alive, applied to their
 * entry as its lifetime starts and freed as it ends. The objects judge themselves; which can be hit is told by its
 * [hitPolicy], from the objects alive. The follow points between them are a [FollowPointRenderer]'s.
 *
 * It's made with the attempt, as the objects are made with its [hitPolicy], and shows objects once given what
 * they're made with ([attach]).
 *
 */
class HitObjectLifetimeController(private val loaded: LoadedPlay) {

    private val beatmapObjects = loaded.objects

    // What the objects are made with, given by attach().
    private lateinit var context: GameplayContext
    private lateinit var events: IGameplayEvents

    // The entries of the beatmap's objects, by their index.
    private var entries = emptyArray<HitObjectLifetimeEntry>()

    private val manager = LifetimeEntryManager<HitObjectLifetimeEntry>().apply {
        onEntryBecameAlive = ::onEntryBecameAlive
        onEntryBecameDead = ::onEntryBecameDead
    }

    // The objects of each kind, as lazer's playfield pools them, made by attach().
    private lateinit var circles: ComponentPool<GameplayHitCircle>
    private lateinit var sliders: ComponentPool<GameplaySlider>
    private lateinit var spinners: ComponentPool<GameplaySpinner>

    // The most objects of each kind alive at once, which the pools hold.
    private var poolSizes: PoolSizes? = null

    /**
     * The follow points between the objects.
     */
    var followPoints: FollowPointRenderer? = null
        private set

    //region Spawning state

    /**
     * The objects whose lifetime started, the first ones of the beatmap.
     */
    var objectIndex = 0
        private set

    /**
     * The time from the last object added to the next, in seconds, which health drains over. 0 after the last one.
     */
    var distanceToNextObject = 0.0
        private set

    // What the objects whose lifetime starts in the current update are given, see spawn().
    private var spawnTime = 0f
    private var spawnTimingPoint: TimingControlPoint? = null
    private var musicLength = 0
    private var onLifetimeStart: (() -> Unit)? = null
    private var isPastMusic = false

    //endregion

    //region Alive objects

    // The objects alive, in the order of the beatmap.
    private val alive = ArrayList<GameObject>()

    // The object showing each entry alive, freed as it dies, even once the attempt forgot it (clear()).
    private val shown = HashMap<HitObjectLifetimeEntry, GameObject>()

    /**
     * Which objects can be hit: those alive are hit in the order they start.
     */
    val hitPolicy = StartTimeOrderedHitPolicy(alive)

    //endregion

    /**
     * Whether every object of the beatmap was added and got its final judgement, the ones left only showing their
     * effects.
     */
    val areAllJudged: Boolean
        get() {
            if (objectIndex < beatmapObjects.size) {
                return false
            }

            for (i in alive.indices) {
                if (!alive[i].hasFinalJudgement()) {
                    return false
                }
            }
            return true
        }


    /**
     * Gives what the objects are made with, once the attempt has it.
     *
     * @param context What the objects depend on and share.
     * @param events Told of each object whose lifetime starts.
     */
    fun attach(context: GameplayContext, events: IGameplayEvents) {
        this.context = context
        this.events = events

        circles = ComponentPool { GameplayHitCircle(context) }
        sliders = ComponentPool { GameplaySlider(context) }
        spinners = ComponentPool { GameplaySpinner(context) }
        poolSizes?.let(::preparePools)

        var sliderIndex = 0
        entries = Array(beatmapObjects.size) { id ->
            val obj = beatmapObjects[id]

            if (obj is Slider) {
                val index = sliderIndex++
                SliderLifetimeEntry(obj, id, loaded.sliderPaths[index], loaded.sliderRenderPaths[index])
            } else {
                HitObjectLifetimeEntry(obj, id)
            }
        }

        followPoints = FollowPointRenderer(context.pools.followPoints).also {
            context.playfield.underlay.add(0, it)
        }

        addEntriesFrom(0)
    }

    /**
     * Goes back to the first object, with pools holding the objects of each kind alive at once, given by [sizes], as
     * an attempt starts.
     */
    fun reset(sizes: PoolSizes) {
        clear()
        alive.ensureCapacity(max(10, sizes.activeObjects))

        poolSizes = sizes
        if (::circles.isInitialized) {
            preparePools(sizes)
        }

        addEntriesFrom(0)
    }

    private fun preparePools(sizes: PoolSizes) {
        circles.prepare(sizes.circles + MARGIN)
        sliders.prepare(sizes.sliders + MARGIN)
        spinners.prepare(max(1, sizes.spinners))
    }

    // Shows the objects from the one at index on, as their lifetime starts, forgetting the others.
    private fun addEntriesFrom(index: Int) {
        manager.clearEntries()
        alive.clear()

        objectIndex = index

        for (i in index until entries.size) {
            val entry = entries[i]
            entry.reset()
            manager.addEntry(entry)
        }

        followPoints?.setObjects(beatmapObjects)
    }

    //region Spawning

    /**
     * Shows the follow points alive at [time], in seconds.
     */
    fun updateFollowPoints(time: Float) {
        followPoints?.updateLifetimes(time.toDouble())
    }

    /**
     * Adds the objects whose lifetime starts by [time], in seconds, each judging itself for the time since in its next
     * update, and takes out those whose lifetime ended.
     *
     * @param timingPoint The timing point the play is in, which sets the least time health drains over.
     * @param musicLength The length of the music, in milliseconds.
     * @param onLifetimeStart Called as the lifetime of an object starts, before it's added.
     * @return Whether an object starts after the end of the music, which ends the play.
     */
    fun spawn(time: Float, timingPoint: TimingControlPoint, musicLength: Int, onLifetimeStart: () -> Unit): Boolean {
        spawnTime = time
        spawnTimingPoint = timingPoint
        this.musicLength = musicLength
        this.onLifetimeStart = onLifetimeStart
        isPastMusic = false

        manager.update(time.toDouble())

        this.onLifetimeStart = null
        spawnTimingPoint = null
        return isPastMusic
    }

    private fun onEntryBecameAlive(entry: HitObjectLifetimeEntry) {
        val obj = entry.hitObject
        objectIndex = max(objectIndex, entry.id + 1)

        // Back before its judgement, the object is shown as it was before being judged, without judging itself
        // until the rewind ends.
        if (isRewinding) {
            if (entry.armedState != GameObject.ArmedState.Idle || !entry.firstJudgementTime.isNaN() ||
                !entry.finalJudgementTime.isNaN()) {
                entry.reset()
            }
            show(entry)
            return
        }

        // The clock went back past the end of an object judged without a rewind (a jump of the music): it isn't shown
        // again, as it would judge itself again without the presses it was judged with.
        if (!entry.finalJudgementTime.isNaN()) {
            return
        }

        if (isPastMusic) {
            return
        }

        onLifetimeStart?.invoke()

        if (obj.startTime > musicLength) {
            isPastMusic = true
            return
        }

        val nextObj = beatmapObjects.getOrNull(entry.id + 1)

        distanceToNextObject = if (nextObj != null)
            max(nextObj.startTime - obj.startTime, spawnTimingPoint!!.msPerBeat / 2) / 1000
        else
            0.0

        events.onHitObjectLifetimeStart(obj)

        show(entry)?.judgeFirstOver(spawnTime - entry.lifetimeStart.toFloat())
    }

    // Shows entry with an object of its kind from the pools.
    private fun show(entry: HitObjectLifetimeEntry): GameObject? {
        val gameObject: GameObject = when (entry.hitObject) {
            is HitCircle -> circles.get()
            is Spinner -> spinners.get()
            is Slider -> sliders.get()
            else -> return null
        }

        gameObject.apply(entry)
        gameObject.addToPlayfield()
        shown[entry] = gameObject
        insertAlive(gameObject)
        return gameObject
    }

    private fun onEntryBecameDead(entry: HitObjectLifetimeEntry) {
        val obj = shown.remove(entry) ?: return

        alive.remove(obj)
        obj.free()
    }

    // In the order of the beatmap: almost always the last.
    private fun insertAlive(obj: GameObject) {
        var index = alive.size
        while (index > 0 && alive[index - 1].id > obj.id) {
            index--
        }
        alive.add(index, obj)
    }

    //endregion

    //region Rewinding

    // Whether the objects are being rewound, see beginRewind().
    private var isRewinding = false

    /**
     * How far back a rewind to [time], in seconds, must go for the objects to be judged again from there as they were:
     * before every object whose judgement started by [time] and wasn't over, as a slider being followed or a spinner
     * being spun, whose state can't be taken back halfway. The play is then played forward to [time].
     */
    fun rewindTimeFor(time: Float): Float {
        var rewindTime = time
        var changed: Boolean

        do {
            changed = false

            for (i in 0 until objectIndex) {
                val entry = entries[i]
                val startTime = entry.judgementStartTime
                val endTime = entry.finalJudgementTime

                if (startTime < rewindTime && (endTime.isNaN() || endTime > rewindTime)) {
                    rewindTime = startTime
                    changed = true
                }
            }
        } while (changed)

        return rewindTime
    }

    /**
     * Starts rewinding the objects, as osu!lazer's objects revert their judgements as the time goes back past them:
     * those judged end their lifetime at their judgement, which a rewind past gives them back unjudged, and those
     * alive and not judged entirely are shown again unjudged. Until [endRewind], the objects shown don't judge
     * themselves.
     */
    fun beginRewind() {
        isRewinding = true

        for (i in 0 until objectIndex) {
            val entry = entries[i]
            val finalJudgementTime = entry.finalJudgementTime

            if (!finalJudgementTime.isNaN()) {
                entry.lifetimeEnd = finalJudgementTime.toDouble()
            }
        }

        val partial = alive.mapNotNull { obj -> obj.entry?.takeIf { it.finalJudgementTime.isNaN() } }

        for (entry in partial) {
            manager.removeEntry(entry)
            entry.reset()
            manager.addEntry(entry)
        }
    }

    /**
     * Shows the objects as the time goes back to [time], in seconds, while rewinding.
     */
    fun rewindTo(time: Float) {
        manager.update(time.toDouble())
    }

    /**
     * Ends the rewind at [time], in seconds: the objects shown judge themselves again from there.
     *
     * @param timingPoint The timing point at [time], which sets the least time health drains over.
     */
    fun endRewind(time: Float, timingPoint: TimingControlPoint) {
        manager.update(time.toDouble())
        isRewinding = false

        // The objects whose lifetime started by then.
        var index = 0
        while (index < entries.size && entries[index].lifetimeStart <= time) {
            index++
        }
        objectIndex = index

        val obj = beatmapObjects.getOrNull(index - 1)
        val nextObj = beatmapObjects.getOrNull(index)

        distanceToNextObject = if (obj != null && nextObj != null)
            max(nextObj.startTime - obj.startTime, timingPoint.msPerBeat / 2) / 1000
        else
            0.0
    }

    //endregion

    //region Ending

    /**
     * Calls [action] with the id of each object not judged: those alive, then those whose lifetime didn't start yet,
     * moved past, as a failed play is saved.
     */
    fun skipUnjudged(action: (id: Int) -> Unit) {
        for (i in alive.indices) {
            val obj = alive[i]

            if (!obj.hasFinalJudgement()) {
                action(obj.id)
            }
        }

        while (objectIndex < entries.size) {
            manager.removeEntry(entries[objectIndex])
            action(objectIndex++)
        }
    }

    fun playLoopingSamples() = alive.forEach { it.playLoopingSamples() }

    fun stopLoopingSamples() = alive.forEach { it.stopLoopingSamples() }

    /**
     * Forgets every object alive, without taking them out of the playfield, as the attempt ends: they're freed as it
     * starts again.
     */
    fun clear() {
        alive.clear()
    }

    //endregion

    /**
     * What had to be made while playing, for the log.
     */
    fun missSummary() = if (!::circles.isInitialized) "" else
        "circles: ${circles.misses}, sliders: ${sliders.misses}, spinners: ${spinners.misses}"

    private companion object {
        const val MARGIN = 2
    }
}
