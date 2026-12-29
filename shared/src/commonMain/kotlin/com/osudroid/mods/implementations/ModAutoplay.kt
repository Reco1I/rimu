package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.mods.isInstanceOfAny
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.game.replay.AutoplayGenerator
import com.osudroid.mods.hooks.IModCreatesReplay
import com.osudroid.mods.hooks.IModPreventsFail

/**
 * Represents the Autoplay mod.
 */
class ModAutoplay : Mod(), IModPreventsFail, IModCreatesReplay {
    override val name = "Autoplay"
    override val acronym = "AT"
    override val description = "Watch a perfect automated play through the song."
    override val type = ModType.Automation
    override val isValidForMultiplayer = false
    override val isValidForMultiplayerAsFreeMod = false

    // A perfect play.
    override fun createReplay(objects: List<HitObject>, reflectsInput: Boolean) =
        AutoplayGenerator(objects, reflectsInput).generate()

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(
            ModRelax::class,
            ModAutopilot::class,
            ModPerfect::class,
            ModSuddenDeath::class
        ) && super.isCompatibleWith(other)
}
