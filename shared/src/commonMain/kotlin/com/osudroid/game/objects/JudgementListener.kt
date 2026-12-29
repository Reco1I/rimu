package com.osudroid.game.objects

import com.osudroid.game.rules.ShownJudgement
import com.osudroid.game.samples.GameplayHitSampleInfo

import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.reco1l.verktex.data.Vec2

/**
 * Judges the gameplay objects of a play: what they tell the play, see [com.osudroid.game.GameplayContext.judgements]. The play's session implements
 * it, and so does the harness of the UI tests.
 *
 * Positions are in the playfield, in osu!pixels, as hit objects are placed (see
 * [com.osudroid.ui.game.GameplayPlayfield]). The judgements return the one the object shows, null for
 * none.
 */
interface JudgementListener {

    /**
     * Judges a hit circle hit [hitOffset] seconds from its start, early or late (above the hit window for a miss).
     */
    fun onCircleJudged(id: Int, hitOffset: Float, position: Vec2, endCombo: Boolean): ShownJudgement?

    /**
     * Judges the head, a repeat or a tick of a slider, hit or missed. A missed part only breaks the combo.
     */
    fun onSliderPartJudged(id: Int, part: SliderPart, isHit: Boolean, position: Vec2): ShownJudgement?

    /**
     * Judges a slider as a whole, as its end is reached.
     *
     * @param isTracked Whether its end was tracked, which adds to the combo.
     */
    fun onSliderJudged(id: Int, result: JudgementResult, position: Vec2, endCombo: Boolean, isTracked: Boolean): ShownJudgement?

    /**
     * Called once a slider ended.
     */
    fun onSliderEnd(id: Int)

    fun onSpinnerStart(id: Int)

    /**
     * Gives a spin of a spinner not cleared yet, which gives [health].
     */
    fun onSpinnerSpin(health: Float)

    /**
     * Judges a spinner, spun [spins] times.
     */
    fun onSpinnerJudged(id: Int, result: JudgementResult, endCombo: Boolean, spins: Int): ShownJudgement?

    /**
     * Gives a bonus spin of a cleared spinner, which gives [health].
     */
    fun onSpinnerBonus(health: Float)

    /**
     * Registers the offset of a hit, in seconds, for the hit error.
     */
    fun registerAccuracy(type: HitObjectType?, acc: Double)

    /**
     * Whether the objects judge themselves in their updates: not before the play starts nor once it's over.
     */
    val isJudging: Boolean

    /**
     * Whether the play is fast-forwarded to the target of a seek: what's judged meanwhile isn't heard.
     */
    val isFastForwarding: Boolean

    fun onTrackingSliders(isTrackingSliders: Boolean)

    /**
     * An object played [samples] (or would have, when the play isn't heard), for the storyboard's `HitSound`
     * triggers.
     */
    fun onHitSamplesPlayed(samples: List<GameplayHitSampleInfo>) = Unit

    /**
     * The combo of the play, which the mods can set the volume of the hit sounds by.
     */
    val combo: Int

    companion object {

        /**
         * Judges nothing, for contexts without objects (the HUD's tests).
         */
        val None: JudgementListener = object : JudgementListener {
            override fun onCircleJudged(id: Int, hitOffset: Float, position: Vec2, endCombo: Boolean) = null
            override fun onSliderPartJudged(id: Int, part: SliderPart, isHit: Boolean, position: Vec2) = null
            override fun onSliderJudged(id: Int, result: JudgementResult, position: Vec2, endCombo: Boolean, isTracked: Boolean) = null
            override fun onSliderEnd(id: Int) = Unit
            override fun onSpinnerStart(id: Int) = Unit
            override fun onSpinnerSpin(health: Float) = Unit
            override fun onSpinnerJudged(id: Int, result: JudgementResult, endCombo: Boolean, spins: Int) = null
            override fun onSpinnerBonus(health: Float) = Unit
            override fun registerAccuracy(type: HitObjectType?, acc: Double) = Unit
            override val isJudging = false
            override val isFastForwarding = false
            override fun onTrackingSliders(isTrackingSliders: Boolean) = Unit
            override val combo = 0
        }
    }
}
