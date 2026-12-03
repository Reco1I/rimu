package com.osudroid.mods

import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.osudroid.mods.hooks.IModHasFailCondition
import com.osudroid.utils.isInstanceOfAny

/**
 * Represents the Sudden Death mod.
 */
class ModSuddenDeath : Mod(), IModHasFailCondition {
    override val name = "Sudden Death"
    override val acronym = "SD"
    override val description = "Miss and fail."
    override val type = ModType.DifficultyIncrease
    override val isRanked = true

    override val failBehavior = IModHasFailCondition.FailBehavior.Fail

    // A missed part of a slider fails as a missed object does.
    override fun failsOn(result: JudgementResult, sliderPart: SliderPart?) = result == JudgementResult.Miss

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(
            ModNoFail::class,
            ModPerfect::class,
            ModAutoplay::class
        ) && super.isCompatibleWith(other)
}