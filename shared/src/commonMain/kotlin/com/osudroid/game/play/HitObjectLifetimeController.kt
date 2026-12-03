package com.osudroid.game.play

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
import com.osudroid.ui.v2.game.FollowPointRenderer
import com.osudroid.ui.v2.hud.IGameplayEvents
import com.osudroid.utils.BitSet
import com.reco1l.verktex.ui.lifetime.ComponentPool
import com.reco1l.verktex.ui.lifetime.LifetimeEntryManager
import kotlin.math.max
import ru.nsu.ccfit.zuev.osu.scoring.Replay

/**
 * The hit objects of an attempt, as osu!lazer's `HitObjectContainer`: a [HitObjectLifetimeEntry] for each hit object
 * of the beatmap, in a [LifetimeEntryManager], and the pooled [GameObject]s showing those alive, applied to their
 * entry as its lifetime starts and freed as it ends. The objects alive are judged in the order of the beatmap, the
 * one that can be hit being the first not yet judged, and the follow points between them are a
 * [FollowPointRenderer]'s.
 *
 * It's made with the attempt, as the judgements ask it which object can be hit, and shows objects once given what
 * they're made with ([attach]).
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

    // The object that can be hit, the first not yet judged.
    private var judgeable: GameObject? = null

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
     * @param replayObjectData The results a replay recorded for each object, null unless one is played.
     */
    fun attach(context: GameplayContext, events: IGameplayEvents, replayObjectData: Array<Replay.ReplayObjectData?>?) {
        this.context = context
        this.events = events

        circles = ComponentPool { GameplayHitCircle(context) }
        sliders = ComponentPool { GameplaySlider(context) }
        spinners = ComponentPool { GameplaySpinner(context) }
        poolSizes?.let(::preparePools)

        var sliderIndex = 0
        entries = Array(beatmapObjects.size) { id ->
            val obj = beatmapObjects[id]
            val replayData = replayObjectData?.get(id)

            if (obj is Slider) {
                if (replayData != null && replayData.tickSet == null) {
                    replayData.tickSet = BitSet()
                }

                val index = sliderIndex++
                SliderLifetimeEntry(obj, id, replayData, loaded.sliderPaths[index], loaded.sliderRenderPaths[index])
            } else {
                HitObjectLifetimeEntry(obj, id, replayData)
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
        judgeable = null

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
     * Adds the objects whose lifetime starts by [time], in seconds, each judged at once for the time since, and takes
     * out those whose lifetime ended.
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

        val gameObject: GameObject = when (obj) {
            is HitCircle -> circles.get()
            is Spinner -> spinners.get()
            is Slider -> sliders.get()
            else -> return
        }

        gameObject.apply(entry)
        gameObject.addToPlayfield()
        shown[entry] = gameObject
        insertAlive(gameObject)

        gameObject.updateJudgement(spawnTime - entry.lifetimeStart.toFloat())
    }

    private fun onEntryBecameDead(entry: HitObjectLifetimeEntry) {
        val obj = shown.remove(entry) ?: return

        alive.remove(obj)
        if (judgeable === obj) {
            judgeable = null
        }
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

    //region Judging

    /**
     * Whether [obj] is the object that can be hit.
     */
    fun isHittable(obj: GameObject?): Boolean = obj === judgeable

    /**
     * Updates the judgement of the objects alive at [time], in seconds, and the end of their lifetime, which the next
     * [spawn] follows.
     *
     * @param removeSliderLock Whether the next object can be hit as soon as the one before is, as multiplayer allows.
     */
    fun update(deltaTime: Float, time: Float, removeSliderLock: Boolean) {
        judgeable = findJudgeable(0)

        for (i in 0 until alive.size) {
            val obj = alive[i]
            obj.updateJudgement(deltaTime)

            // The next object can be hit once this one is judged, or hit in remove slider lock mode.
            if (isHittable(obj) && (obj.isJudged() || (removeSliderLock && obj.startHit))) {
                judgeable = findJudgeable(i + 1)
            }

            val lifetimeEnd = obj.lifetimeEnd
            obj.entry!!.lifetimeEnd = if (lifetimeEnd == Float.MAX_VALUE) Double.POSITIVE_INFINITY else lifetimeEnd.toDouble()
        }
    }

    //endregion

    //region Seeking and ending

    /**
     * Moves past the first [objectCount] objects, judged before a seek: every object shown is taken out, and the next
     * ones are shown as their lifetime starts.
     */
    fun seekTo(objectCount: Int) {
        addEntriesFrom(objectCount)
    }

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
        judgeable = null
    }

    //endregion

    private fun findJudgeable(startIndex: Int): GameObject? {
        for (i in startIndex until alive.size) {
            val obj = alive[i]

            if (!obj.isJudged()) {
                return obj
            }
        }
        return null
    }

    /**
     * What had to be made while playing, for the log.
     */
    fun missSummary() = if (!::circles.isInitialized) "" else
        "circles: ${circles.misses}, sliders: ${sliders.misses}, spinners: ${spinners.misses}"

    private companion object {
        const val MARGIN = 2
    }
}
