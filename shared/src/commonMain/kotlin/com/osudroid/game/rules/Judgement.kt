package com.osudroid.game.rules

/**
 * The result of judging a hit object as a whole: a circle, the end of a slider or a spinner.
 */
enum class JudgementResult(
    /**
     * The score the result is worth before combo and mods, as the statistic registers it.
     */
    val score: Int
) {
    Great(300),
    Ok(100),
    Meh(50),
    Miss(0);

    companion object {

        /**
         * The result worth [score] (300, 100, 50, anything else being a miss), as the objects report it.
         */
        fun fromScore(score: Int) = when (score) {
            300 -> Great
            100 -> Ok
            50 -> Meh
            else -> Miss
        }
    }
}

/**
 * A part of a slider judged apart from it, worth score and combo of its own.
 */
enum class SliderPart {
    Head,
    Repeat,
    Tick,

    /**
     * The end of the slider, which judges the whole slider.
     */
    Tail
}
