package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.mods.isInstanceOfAny
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.osudroid.mods.hooks.IModHasFailCondition

/**
 * Represents the Perfect mod.
 */
class ModPerfect : Mod(), IModHasFailCondition {
    override val name = "Perfect"
    override val acronym = "PF"
    override val description = "SS or quit."
    override val type = ModType.DifficultyIncrease
    override val isRanked = true

    // SS or quit: the play starts again.
    override val failBehavior = IModHasFailCondition.FailBehavior.Restart

    // Anything but a 300 on a whole object: the parts of sliders only break the combo.
    override fun failsOn(result: JudgementResult, sliderPart: SliderPart?) =
        sliderPart == null && result != JudgementResult.Great

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(
            ModNoFail::class,
            ModSuddenDeath::class,
            ModAutoplay::class
        ) && super.isCompatibleWith(other)
}