package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.mods.isInstanceOfAny
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitwindows.HitWindow
import com.osudroid.game.replay.AutoplayGenerator
import com.osudroid.mods.hooks.IModAutomatesAim
import com.osudroid.mods.hooks.IModPreventsFail

/**
 * Represents the Autopilot mod.
 */
class ModAutopilot : Mod(), IModPreventsFail, IModAutomatesAim {
    override val name = "Autopilot"
    override val acronym = "AP"
    override val description = "Automatic cursor movement - just follow the rhythm."
    override val type = ModType.Automation
    override val iconTextureNameSuffix = "relax2"

    // The cursor moves as Autoplay's does.
    override fun createAimPath(objects: List<HitObject>, reflectsInput: Boolean) =
        AutoplayGenerator(objects, reflectsInput).generate()

    // Within the window of a 50, at least 200 milliseconds, at most the miss window.
    override fun hittableRange(hitWindow: HitWindow) =
        (hitWindow.mehWindow + 100).coerceIn(200.0, HitWindow.MISS_WINDOW)

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(ModRelax::class, ModAutoplay::class, ModNoFail::class) && super.isCompatibleWith(other)
}