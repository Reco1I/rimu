package com.osudroid.mods.hooks

import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.osudroid.mods.Mod

/**
 * An interface for [Mod]s that keep the player from failing.
 */
interface IModPreventsFail

/**
 * An interface for [Mod]s that fail the play on some judgements, whatever the health.
 */
interface IModHasFailCondition {

    /**
     * What happens when the condition is met.
     */
    enum class FailBehavior {
        /**
         * The play fails.
         */
        Fail,

        /**
         * The play stops and starts again, outside of multiplayer.
         */
        Restart
    }

    val failBehavior: FailBehavior

    /**
     * Whether a judgement fails the play.
     *
     * @param result The result of the judgement: [JudgementResult.Miss] for a missed part of a slider.
     * @param sliderPart The part of a slider judged, null for a whole object.
     */
    fun failsOn(result: JudgementResult, sliderPart: SliderPart?): Boolean
}

/**
 * An interface for [Mod]s that give the player lives: failing takes one and restores the health instead.
 */
interface IModApplicableToHealth {

    val lives: Int
}
