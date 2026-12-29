package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.mods.isInstanceOfAny

/**
 * Represents the Double Time mod.
 */
class ModDoubleTime : ModRateAdjust() {
    override val name = "Double Time"
    override val acronym = "DT"
    override val description = "Zoooooooooom..."
    override val type = ModType.DifficultyIncrease
    override val isRanked = true

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(ModNightCore::class, ModHalfTime::class) && super.isCompatibleWith(other)

    override var trackRateMultiplier = 1.5f
}