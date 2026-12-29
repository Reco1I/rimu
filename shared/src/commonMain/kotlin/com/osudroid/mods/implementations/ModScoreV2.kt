package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.game.rules.JudgementResult
import com.osudroid.mods.hooks.IModApplicableToSliderResult

/**
 * Represents the ScoreV2 mod.
 */
class ModScoreV2 : Mod(), IModApplicableToSliderResult {
    override val name = "Score V2"
    override val acronym = "V2"
    override val description = "A different scoring mode from what you have known."
    override val type = ModType.Conversion
    override val isValidForMultiplayer = false

    // Required so that non-host players keep the mod when they clear mods in multiplayer.
    override val isValidForMultiplayerAsFreeMod = false

    // The accuracy of the head counts: a 300 needs a 300 on the head, a 100 at least a 100.
    override fun applyToSliderResult(result: JudgementResult, headResult: JudgementResult): JudgementResult {
        if (result == JudgementResult.Miss) {
            return result
        }

        val cap = if (headResult.score >= JudgementResult.Meh.score) headResult else JudgementResult.Meh
        return if (cap.score < result.score) cap else result
    }
}