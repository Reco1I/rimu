package com.osudroid.game.rules

/**
 * The judgement an object shows as it's judged: a [result], with how it ends its combo, or a part of a slider.
 *
 * @param textureName The skin's texture for it.
 * @param result The result it shows, null for the parts of a slider.
 */
enum class ShownJudgement(val textureName: String, val result: JudgementResult?) {

    Great("hit300", JudgementResult.Great),

    /**
     * Ends a combo without misses, but not all of it [Great].
     */
    GreatKatu("hit300k", JudgementResult.Great),

    /**
     * Ends a combo all of it [Great].
     */
    GreatGeki("hit300g", JudgementResult.Great),

    Ok("hit100", JudgementResult.Ok),

    /**
     * Ends a combo without misses.
     */
    OkKatu("hit100k", JudgementResult.Ok),

    Meh("hit50", JudgementResult.Meh),

    Miss("hit0", JudgementResult.Miss),

    /**
     * The head or a repeat of a slider.
     */
    SliderPoint("sliderpoint30", null),

    SliderTick("sliderpoint10", null);

    companion object {

        /**
         * The judgement showing [result] in the middle of a combo.
         */
        fun of(result: JudgementResult) = when (result) {
            JudgementResult.Great -> Great
            JudgementResult.Ok -> Ok
            JudgementResult.Meh -> Meh
            JudgementResult.Miss -> Miss
        }
    }
}
