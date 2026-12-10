package com.osudroid.mods

import com.osudroid.mods.hooks.IModEnablesMetronome
import com.osudroid.mods.hooks.IModShiftsPitch
import com.osudroid.settings.MetronomeMode
import com.osudroid.utils.isInstanceOfAny

/**
 * Represents the Night Core mod.
 */
open class ModNightCore : ModRateAdjust(), IModShiftsPitch, IModEnablesMetronome {

    // The metronome plays with Nightcore when the player's setting asks for it.
    override fun enablesMetronome(mode: MetronomeMode) = mode == MetronomeMode.WithMods

    override var trackRateMultiplier = 1.5f

    override val name = "Nightcore"
    override val acronym = "NC"
    override val description = "Uguuuuuuuu..."
    override val type = ModType.DifficultyIncrease
    override val isRanked = true

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(ModDoubleTime::class, ModHalfTime::class) && super.isCompatibleWith(other)
}