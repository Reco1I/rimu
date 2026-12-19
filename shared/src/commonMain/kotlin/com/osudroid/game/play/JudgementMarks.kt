package com.osudroid.game.play

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.game.replay.HitObjectResult
import com.osudroid.game.rules.HitEvent
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.osudroid.scoring.ResultType

/**
 * The objects of a replay that were missed or broke the combo, which its seek bar marks at their start: from the
 * whole replay judged without playing it ([setSimulated], a [com.osudroid.game.replay.ReplaySimulator]'s results), and
 * for each object judged as it's played, from its own judgements ([onJudgement]), which replace those. Judging an
 * object again, as after a rewind, gives the same mark.
 *
 * @param objects The objects of the beatmap played, by their id.
 */
class JudgementMarks(private val objects: List<HitObject>) {

    /**
     * What an object is marked for.
     */
    enum class Kind {
        /**
         * Missed: no part of it hit, or its circle missed.
         */
        Miss,

        /**
         * Not missed, but a part of it was (a slider's head, a repeat or a tick), which broke the combo.
         */
        ComboBreak
    }

    // The mark of each object, null for none.
    private val kinds = arrayOfNulls<Kind>(objects.size)

    // The objects judged as they're played, whose marks are theirs from then on.
    private val isJudged = BooleanArray(objects.size)

    /**
     * Whether the marks changed since they were last read ([read]).
     */
    var hasChanged = false
        private set

    /**
     * Marks the objects from the results of the whole replay judged without playing it, for those not judged yet.
     */
    fun setSimulated(results: Array<HitObjectResult>) {
        for (id in objects.indices) {
            if (isJudged[id]) {
                continue
            }
            set(id, results.getOrNull(id)?.let { kindOf(objects[id], it) })
        }
    }

    private fun kindOf(obj: HitObject, result: HitObjectResult): Kind? {
        if (obj is Spinner) {
            // Its spins times 4 plus its result, 0 a miss.
            return if (result.accuracy % 4 == 0) Kind.Miss else null
        }

        if (result.result == ResultType.MISS.id) {
            return Kind.Miss
        }

        if (obj !is Slider) {
            return null
        }

        val isHeadMissed = obj.hitWindow?.let { kotlin.math.abs(result.accuracy.toDouble()) > it.mehWindow } == true

        // Its parts after its head, the last its tail, whose miss doesn't break the combo.
        val ticks = result.tickSet
        val parts = obj.nestedHitObjects.size - 1
        val isPartMissed = ticks != null && (0 until parts - 1).any { !ticks[it] }

        return if (isHeadMissed || isPartMissed) Kind.ComboBreak else null
    }

    /**
     * Marks the object of [event], judged as it's played.
     */
    fun onJudgement(event: HitEvent) {
        val id = event.objectId
        if (id !in objects.indices) {
            return
        }

        // Its own judgements replace what the simulation gave.
        if (!isJudged[id]) {
            isJudged[id] = true
            set(id, null)
        }

        val part = event.sliderPart

        when {
            event.result == JudgementResult.Miss && part == null -> set(id, Kind.Miss)
            event.result == JudgementResult.Miss && part != SliderPart.Tail && kinds[id] == null -> set(id, Kind.ComboBreak)
        }
    }

    private fun set(id: Int, kind: Kind?) {
        if (kinds[id] != kind) {
            kinds[id] = kind
            hasChanged = true
        }
    }

    /**
     * How many objects are marked.
     */
    val count: Int
        get() = kinds.count { it != null }

    /**
     * Calls [action] with the time of each mark, in seconds, and its kind, in the order of the objects.
     */
    fun read(action: (time: Float, kind: Kind) -> Unit) {
        hasChanged = false

        for (id in objects.indices) {
            val kind = kinds[id] ?: continue
            action(objects[id].startTime.toFloat() / 1000, kind)
        }
    }
}
