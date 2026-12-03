package com.osudroid.game.rules

import com.osudroid.beatmaps.hitwindows.HitWindow
import kotlin.math.abs

/**
 * Judges hits by their timing.
 */
object HitJudging {

    /**
     * Judges a hit [error] seconds away from its object, early or late.
     */
    fun judge(error: Float, hitWindow: HitWindow): JudgementResult {
        val accuracy = abs(error)

        // In seconds, as the game always compared them.
        return when {
            accuracy > hitWindow.mehWindow / 1000 -> JudgementResult.Miss
            accuracy <= hitWindow.greatWindow / 1000 -> JudgementResult.Great
            accuracy <= hitWindow.okWindow / 1000 -> JudgementResult.Ok
            else -> JudgementResult.Meh
        }
    }

    /**
     * Judges a slider as a whole, from its parts: [hitParts] of its [totalParts] (head, ticks, repeats and end) hit.
     * The mods can change it further, see [com.osudroid.game.GameplayContext.applyToSliderResult].
     */
    fun judgeSlider(hitParts: Int, totalParts: Int): JudgementResult = when {
        hitParts >= totalParts -> JudgementResult.Great
        hitParts >= totalParts / 2 -> JudgementResult.Ok
        hitParts > 0 -> JudgementResult.Meh
        else -> JudgementResult.Miss
    }
}
