package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.GameMode
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.beatmaps.hitwindows.PreciseDroidHitWindow
import com.osudroid.mods.hooks.IModApplicableToHitObject
import com.osudroid.mods.hooks.IModFacilitatesAdjustment
import kotlinx.coroutines.CoroutineScope

/**
 * Represents the Precise mod.
 */
class ModPrecise : Mod(), IModApplicableToHitObject {
    override val name = "Precise"
    override val acronym = "PR"
    override val description = "Ultimate rhythm gamer timing."
    override val type = ModType.DifficultyIncrease
    override val isRanked = true

    override fun applyToHitObject(
        mode: GameMode,
        hitObject: HitObject,
        adjustmentMods: Iterable<IModFacilitatesAdjustment>,
        scope: CoroutineScope?
    ) {
        if (mode == GameMode.Standard || hitObject is Spinner) {
            return
        }

        // For sliders, the hit window is enforced in the head - everything else is an instant hit or miss.
        val obj = if (hitObject is Slider) hitObject.head else hitObject

        obj.hitWindow = PreciseDroidHitWindow(obj.hitWindow?.overallDifficulty)
    }
}