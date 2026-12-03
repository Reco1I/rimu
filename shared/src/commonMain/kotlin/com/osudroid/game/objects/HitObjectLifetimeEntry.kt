package com.osudroid.game.objects

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.game.SliderPath
import com.reco1l.verktex.math.Path
import com.reco1l.verktex.ui.lifetime.LifetimeEntry
import ru.nsu.ccfit.zuev.osu.scoring.Replay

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
 * @param replayObjectData The result a replay recorded for the object, null unless one is watched.
 */
open class HitObjectLifetimeEntry(
    val hitObject: HitObject,
    val id: Int,
    val replayObjectData: Replay.ReplayObjectData?
) : LifetimeEntry() {

    /**
     * What the object shows of its judgement.
     */
    var armedState = GameObject.ArmedState.Idle

    init {
        reset()
    }

    /**
     * Forgets the object's judgement, as a seek does before the object is shown again.
     */
    fun reset() {
        armedState = GameObject.ArmedState.Idle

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
    replayObjectData: Replay.ReplayObjectData?,
    val path: SliderPath,
    val renderPath: Path
) : HitObjectLifetimeEntry(hitObject, id, replayObjectData)
