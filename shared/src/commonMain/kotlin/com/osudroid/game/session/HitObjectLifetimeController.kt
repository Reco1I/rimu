package com.osudroid.game.session

import com.osudroid.beatmaps.hitobjects.HitCircle
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.beatmaps.timings.TimingControlPoint
import com.osudroid.game.GameplayContext
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.objects.GameObject
import com.osudroid.game.objects.GameplayHitCircle
import com.osudroid.game.objects.GameplaySlider
import com.osudroid.game.objects.GameplaySpinner
import com.osudroid.ui.v2.game.FollowPointConnection
import com.osudroid.ui.v2.hud.IGameplayEvents
import com.osudroid.utils.BitSet
import kotlin.math.max
import ru.nsu.ccfit.zuev.osu.scoring.Replay

/**
 * The lifetime of the hit objects of an attempt: each is added to the playfield as its lifetime starts, with the
 * follow points between them, judged in the order they were added (the one that can be hit being the first not yet
 * judged), and taken out once its judgement and its effects end.
 *
 * It's made with the attempt, as the judgements ask it which object can be hit, and spawns objects once given what
 * they're made with ([attach]).
 */
class HitObjectLifetimeController(private val loaded: LoadedPlay) {

    private val beatmapObjects = loaded.objects

    // What the objects are made with, given by attach().
    private lateinit var context: GameplayContext
    private lateinit var events: IGameplayEvents
    private var replayObjectData: Array<Replay.ReplayObjectData?>? = null

    //region Spawning state

    // The object whose follow points are added next, as they start to fade in, see FollowPointConnection.fadeInStartTime.
    private var followPointIndex = 0

    // The slider added next, of the paths of the play.
    private var sliderIndex = 0

    /**
     * The objects whose lifetime started, the first ones of the beatmap.
     */
    var objectIndex = 0
        private set

    // The id of the last object added.
    private var lastObjectId = -1

    /**
     * The time from the last object added to the next, in seconds, which health drains over. 0 after the last one.
     */
    var distanceToNextObject = 0.0
        private set

    //endregion

    //region Alive objects

    private val alive = ArrayList<GameObject>()
    private val expired = ArrayList<GameObject>()

    // By identity: GameObject doesn't override equals or hashCode.
    private val processedExpired: MutableSet<GameObject> = HashSet()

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
        this.replayObjectData = replayObjectData
    }

    /**
     * Goes back to the first object, with room for [capacity] objects alive at once, as an attempt starts.
     */
    fun reset(capacity: Int) {
        clear()
        alive.ensureCapacity(capacity)
        expired.ensureCapacity(capacity)

        objectIndex = 0
        followPointIndex = 0
        lastObjectId = -1
        sliderIndex = 0
    }

    //region Spawning

    /**
     * Adds the follow points that start to fade in by [time], in seconds: that can be before the object they start
     * from is added.
     */
    fun spawnFollowPoints(time: Float) {
        while (followPointIndex < beatmapObjects.size - 1) {
            val start = beatmapObjects[followPointIndex]

            if (time < FollowPointConnection.fadeInStartTime(start)) {
                break
            }

            val end = beatmapObjects[++followPointIndex]

            // A seek went past them.
            if (time >= end.startTime.toFloat() / 1000) {
                continue
            }

            if (FollowPointConnection.connects(start, end)) {
                context.pools.followPoints.addConnection(context.playfield.underlay, start, end)
            }
        }
    }

    /**
     * Adds the objects whose lifetime starts by [time], in seconds, each judged at once for the time since.
     *
     * @param timingPoint The timing point the play is in, which sets the least time health drains over.
     * @param musicLength The length of the music, in milliseconds.
     * @param onLifetimeStart Called as the lifetime of an object starts, before it's added.
     * @return Whether an object starts after the end of the music, which ends the play.
     */
    fun spawn(time: Float, timingPoint: TimingControlPoint, musicLength: Int, onLifetimeStart: () -> Unit): Boolean {
        while (objectIndex < beatmapObjects.size) {
            val obj = beatmapObjects[objectIndex]

            // The casts can be simplified, but it is necessary to prevent floating point errors (see how
            // GameplayHitCircle and GameplaySlider track their passed time, where startTime and timePreempt
            // are cast and converted to seconds individually).
            val lifetimeStart = obj.startTime.toFloat() / 1000 - obj.timePreempt.toFloat() / 1000
            val lifetimeDt = time - lifetimeStart

            if (lifetimeDt < 0) {
                break
            }

            ++objectIndex
            onLifetimeStart()

            if (obj.startTime > musicLength) {
                return true
            }

            val nextObj = if (objectIndex < beatmapObjects.size) beatmapObjects[objectIndex] else null

            distanceToNextObject = if (nextObj != null)
                max(nextObj.startTime - obj.startTime, timingPoint.msPerBeat / 2) / 1000
            else
                0.0

            events.onHitObjectLifetimeStart(obj)

            val id = ++lastObjectId
            val replayData = replayObjectData?.get(id)

            val gameObject = when (obj) {
                is HitCircle -> GameplayHitCircle(context, obj, id, replayData)
                is Spinner -> GameplaySpinner(context, obj, id, replayData)
                is Slider -> {
                    if (replayData != null && replayData.tickSet == null) {
                        replayData.tickSet = BitSet()
                    }

                    val index = sliderIndex++
                    GameplaySlider(context, obj, id, replayData, loaded.sliderPaths[index], loaded.sliderRenderPaths[index])
                }
                else -> continue
            }

            gameObject.addToPlayfield()
            alive.add(gameObject)
            gameObject.updateJudgement(lifetimeDt)
        }

        return false
    }

    //endregion

    //region Judging and expiring

    /**
     * Whether [obj] is the object that can be hit.
     */
    fun isHittable(obj: GameObject?): Boolean = obj === judgeable

    /**
     * Updates the judgement of the objects alive at [time], in seconds, and finds the ones that expired, taken out in
     * the next [removeExpired].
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

            if (time >= obj.lifetimeEnd) {
                expired.add(obj)
            }
        }
    }

    /**
     * Takes the objects that expired in the last [update] out of the playfield.
     */
    fun removeExpired() {
        processedExpired.clear()

        if (expired.isEmpty()) {
            return
        }

        expire(expired)
        alive.removeAll(expired)
        expired.clear()
    }

    //endregion

    //region Seeking and ending

    /**
     * Takes every object out of the playfield, as a seek does.
     */
    fun expireAll() {
        expire(alive)
        expire(expired)
        clear()
    }

    /**
     * Moves past the first [objectCount] objects, judged before a seek: the next ones are added as their lifetime
     * starts, and the follow points from the start, those a seek went past skipped.
     */
    fun seekTo(objectCount: Int) {
        objectIndex = objectCount
        lastObjectId = objectCount - 1
        sliderIndex = (0 until objectCount).count { beatmapObjects[it] is Slider }
        followPointIndex = 0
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

        while (objectIndex < beatmapObjects.size) {
            ++objectIndex
            action(++lastObjectId)
        }
    }

    fun playLoopingSamples() = alive.forEach { it.playLoopingSamples() }

    fun stopLoopingSamples() = alive.forEach { it.stopLoopingSamples() }

    /**
     * Forgets every object alive, without taking them out of the playfield.
     */
    fun clear() {
        alive.clear()
        expired.clear()
        processedExpired.clear()
        judgeable = null
    }

    //endregion

    private fun expire(list: List<GameObject>) {
        for (i in list.indices) {
            val obj = list[i]

            if (processedExpired.add(obj)) {
                obj.onExpire()
            }
        }
    }

    private fun findJudgeable(startIndex: Int): GameObject? {
        for (i in startIndex until alive.size) {
            val obj = alive[i]

            if (!obj.isJudged()) {
                return obj
            }
        }
        return null
    }
}
