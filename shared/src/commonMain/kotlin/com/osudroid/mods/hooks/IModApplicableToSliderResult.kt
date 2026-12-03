package com.osudroid.mods.hooks

import com.osudroid.game.rules.JudgementResult
import com.osudroid.mods.Mod

/**
 * An interface for [Mod]s that change how a slider is judged as a whole.
 */
interface IModApplicableToSliderResult {

    /**
     * The result of a slider judged [result] from its parts, whose head was judged [headResult].
     */
    fun applyToSliderResult(result: JudgementResult, headResult: JudgementResult): JudgementResult
}
