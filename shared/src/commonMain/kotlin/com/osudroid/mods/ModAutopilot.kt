package com.osudroid.mods

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitwindows.HitWindow
import com.osudroid.game.replay.AutoplayGenerator
import com.osudroid.math.MathUtils
import com.osudroid.mods.hooks.IModAutomatesAim
import com.osudroid.mods.hooks.IModPreventsFail
import com.osudroid.utils.isInstanceOfAny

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
        MathUtils.clamp(hitWindow.mehWindow + 100, 200.0, HitWindow.MISS_WINDOW)

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(ModRelax::class, ModAutoplay::class, ModNoFail::class) && super.isCompatibleWith(other)
}