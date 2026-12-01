package com.osudroid.game.session

import com.osudroid.beatmaps.hitobjects.HitCircle
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.beatmaps.timings.TimingControlPoint
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.ui.v2.game.FollowPointConnection
import com.osudroid.ui.v2.hud.IGameplayEvents
import com.osudroid.utils.BitSet
import kotlin.math.max
import com.osudroid.game.objects.GameObject
import com.osudroid.game.GameplayContext
import com.osudroid.game.objects.GameplayHitCircle
import com.osudroid.game.objects.GameplaySlider
import com.osudroid.game.objects.GameplaySpinner
import ru.nsu.ccfit.zuev.osu.scoring.Replay

/**
 * Adds the objects of a play, and the follow points between them, as their lifetime starts.
 *
 * @param context What the objects depend on and share, which they're made with.
 * @param events Told of each object whose lifetime starts.
 * @param replayObjectData The results a replay recorded for each object, null unless one is watched.
 * @param onAdded Called with each object added, before it's judged for the first time.
 */
class ObjectSpawner(
    private val context: GameplayContext,
    private val loaded: LoadedPlay,
    private val events: IGameplayEvents,
    private val replayObjectData: Array<Replay.ReplayObjectData?>?,
    private val onAdded: (GameObject) -> Unit
) {
    private val playfield = context.playfield
    private val objects = loaded.objects

    // The object whose follow points are added next, as they start to fade in, see FollowPointConnection.fadeInStartTime.
    private var followPointIndex = 0

    // The slider added next, of the paths of the play.
    private var sliderIndex = 0

    /**
     * The objects whose lifetime started, the first ones of the beatmap.
     */
    var objectIndex = 0
        private set

    /**
     * The id of the last object added.
     */
    var lastObjectId = -1
        private set

    /**
     * The time from the last object added to the next, in seconds, which health drains over. 0 after the last one.
     */
    var distanceToNextObject = 0.0
        private set

    /**
     * Whether the lifetime of every object started.
     */
    val isDone: Boolean
        get() = objectIndex >= objects.size


    /**
     * Adds the follow points that start to fade in by [time], in seconds: that can be before the object they start
     * from is added.
     */
    fun spawnFollowPoints(time: Float) {
        while (followPointIndex < objects.size - 1) {
            val start = objects[followPointIndex]

            if (time < FollowPointConnection.fadeInStartTime(start)) {
                break
            }

            val end = objects[++followPointIndex]

            // A seek went past them.
            if (time >= end.startTime.toFloat() / 1000) {
                continue
            }

            if (FollowPointConnection.connects(start, end)) {
                context.pools.followPoints.addConnection(playfield.underlay, start, end)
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
        while (objectIndex < objects.size) {
            val obj = objects[objectIndex]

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

            val nextObj = if (objectIndex < objects.size) objects[objectIndex] else null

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
            onAdded(gameObject)
            gameObject.updateJudgement(lifetimeDt)
        }

        return false
    }

    /**
     * Moves past the first [objectCount] objects, judged before a seek: the next ones are added as their lifetime
     * starts, and the follow points from the start, those a seek went past skipped.
     */
    fun seekTo(objectCount: Int) {
        objectIndex = objectCount
        lastObjectId = objectCount - 1
        sliderIndex = (0 until objectCount).count { objects[it] is Slider }
        followPointIndex = 0
    }

    /**
     * Goes back to the first object, as the attempt starts again.
     */
    fun reset() {
        objectIndex = 0
        followPointIndex = 0
        lastObjectId = -1
        sliderIndex = 0
    }

    /**
     * Moves past the objects left, as a failed play saved: [onSkip] is given the id of each.
     */
    fun skipRemaining(onSkip: (id: Int) -> Unit) {
        while (objectIndex < objects.size) {
            ++objectIndex
            onSkip(++lastObjectId)
        }
    }
}
