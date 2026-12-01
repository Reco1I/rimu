package com.osudroid.game.objects

import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.osudroid.math.Vector2
import com.osudroid.utils.BitSet
import ru.nsu.ccfit.zuev.osu.scoring.ResultType

/**
 * Judges the gameplay objects of a play: what they tell the play, see [com.osudroid.game.GameplayContext.judgements]. The play's session implements
 * it, and so does the harness of the UI tests.
 *
 * Positions are in the playfield, in osu!pixels, as hit objects are placed (see
 * [com.osudroid.ui.v2.game.GameplayPlayfield]). The judgements return the texture of the judgement the object shows
 * (`hit300g`, `sliderpoint30`, `hit0`…), null for none.
 */
interface JudgementListener {

    /**
     * Judges a hit circle hit [hitOffset] seconds from its start, early or late (above the hit window for a miss).
     *
     * @param forcedResult The result a replay recorded for the circle, which is its result whatever the offset, null
     * to judge the offset.
     */
    fun onCircleJudged(id: Int, hitOffset: Float, position: Vector2, endCombo: Boolean, forcedResult: ResultType?): String?

    /**
     * Judges the head, a repeat or a tick of a slider, hit or missed. A missed part only breaks the combo.
     */
    fun onSliderPartJudged(id: Int, part: SliderPart, isHit: Boolean, position: Vector2): String?

    /**
     * Judges a slider as a whole, as its end is reached.
     *
     * @param isTracked Whether its end was tracked, which adds to the combo.
     */
    fun onSliderJudged(id: Int, result: JudgementResult, position: Vector2, endCombo: Boolean, isTracked: Boolean): String?

    /**
     * Called once a slider ended, with the accuracy of its head and the parts hit, as replays record them.
     */
    fun onSliderEnd(id: Int, accuracy: Int, tickSet: BitSet?)

    fun onSpinnerStart(id: Int)

    /**
     * Gives a spin of a spinner not cleared yet, which gives [health].
     */
    fun onSpinnerSpin(health: Float)

    /**
     * Judges a spinner, spun [spins] times.
     */
    fun onSpinnerJudged(id: Int, result: JudgementResult, endCombo: Boolean, spins: Int): String?

    /**
     * Gives a bonus spin of a cleared spinner, which gives [health].
     */
    fun onSpinnerBonus(health: Float)

    /**
     * Registers the offset of a hit, in seconds, for the hit error.
     */
    fun registerAccuracy(type: HitObjectType?, acc: Double)

    /**
     * Whether [object] is the one that can be hit now: the objects are hit in order.
     */
    fun isObjectHittable(`object`: GameObject?): Boolean

    /**
     * Whether the game has recently seeked and active objects are still in the catch-up frames.
     * Used to suppress hitsounds for slider objects (head, ticks, repeats) that were already passed at the seek target.
     */
    fun isAfterSeek(): Boolean

    /**
     * Whether sliders and spinners count as judged once their start is hit, so the objects after them
     * can be hit while they're still active.
     */
    fun isRemoveSliderLock(): Boolean

    fun onTrackingSliders(isTrackingSliders: Boolean)

    /**
     * The combo of the play, which the mods can set the volume of the hit sounds by.
     */
    val combo: Int

    companion object {

        /**
         * Judges nothing, for contexts without objects (the HUD's tests).
         */
        val None: JudgementListener = object : JudgementListener {
            override fun onCircleJudged(id: Int, hitOffset: Float, position: Vector2, endCombo: Boolean, forcedResult: ResultType?) = null
            override fun onSliderPartJudged(id: Int, part: SliderPart, isHit: Boolean, position: Vector2) = null
            override fun onSliderJudged(id: Int, result: JudgementResult, position: Vector2, endCombo: Boolean, isTracked: Boolean) = null
            override fun onSliderEnd(id: Int, accuracy: Int, tickSet: BitSet?) = Unit
            override fun onSpinnerStart(id: Int) = Unit
            override fun onSpinnerSpin(health: Float) = Unit
            override fun onSpinnerJudged(id: Int, result: JudgementResult, endCombo: Boolean, spins: Int) = null
            override fun onSpinnerBonus(health: Float) = Unit
            override fun registerAccuracy(type: HitObjectType?, acc: Double) = Unit
            override fun isObjectHittable(`object`: GameObject?) = false
            override fun isAfterSeek() = false
            override fun isRemoveSliderLock() = false
            override fun onTrackingSliders(isTrackingSliders: Boolean) = Unit
            override val combo = 0
        }
    }
}
