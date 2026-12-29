package com.osudroid.game.objects

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.game.GameplaySliderPath
import com.reco1l.verktex.math.Path
import com.reco1l.verktex.ui.lifetime.LifetimeEntry

/**
 * The lifetime of a hit object of the beatmap, as osu!lazer's `HitObjectLifetimeEntry`: it starts as the object
 * starts to show, its preempt before its start, and ends once the object is judged and what it plays ends, which the
 * [GameObject] showing it sets ([GameObject.lifetimeEnd]). Until then it's alive whatever the time.
 *
 * What a judgement leaves on the object is kept here, as lazer keeps the result on the entry, so the pooled
 * [GameObject] applied to it next never carries anything of the object it showed before.
 *
 * @param hitObject The hit object of the beatmap.
 * @param id The index of [hitObject] in the beatmap, which the judgements are given.
 */
open class HitObjectLifetimeEntry(
    val hitObject: HitObject,
    val id: Int
) : LifetimeEntry() {

    /**
     * What the object shows of its judgement.
     */
    var armedState = GameObject.ArmedState.Idle

    /**
     * When the object's start was first judged (a circle hit or missed, a slider's head, a spinner started), in
     * seconds, NaN before: a rewind behind it gives the object back unjudged.
     */
    var firstJudgementTime = Float.NaN

    /**
     * When the object got its final judgement, in seconds, NaN before: a rewind behind it gives the object back
     * unjudged, and one after it leaves the object judged.
     */
    var finalJudgementTime = Float.NaN

    /**
     * When a judgement of the object can first change anything, in seconds: its start, or its first judgement when
     * it was hit early. Before it, the object is as it was before being shown.
     */
    val judgementStartTime: Float
        get() {
            val startTime = hitObject.startTime.toFloat() / 1000
            return if (firstJudgementTime.isNaN()) startTime else minOf(startTime, firstJudgementTime)
        }

    init {
        reset()
    }

    /**
     * Forgets the object's judgement, as a seek does before the object is shown again.
     */
    fun reset() {
        armedState = GameObject.ArmedState.Idle
        firstJudgementTime = Float.NaN
        finalJudgementTime = Float.NaN

        // The casts can be simplified, but it is necessary to prevent floating point errors (see how
        // GameplayHitCircle and GameplaySlider track their passed time, where startTime and timePreempt are cast
        // and converted to seconds individually).
        val start = hitObject.startTime.toFloat() / 1000 - hitObject.timePreempt.toFloat() / 1000
        setLifetime(start.toDouble(), Double.POSITIVE_INFINITY)
    }
}

/**
 * The lifetime of a slider, with the paths it's shown with.
 *
 * @param path The path of the slider, which the ball follows.
 * @param renderPath The path the body of the slider is drawn along.
 */
class SliderLifetimeEntry(
    hitObject: Slider,
    id: Int,
    val path: GameplaySliderPath,
    val renderPath: Path
) : HitObjectLifetimeEntry(hitObject, id)
