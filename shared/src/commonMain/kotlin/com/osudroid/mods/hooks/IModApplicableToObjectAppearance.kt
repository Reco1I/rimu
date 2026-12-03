package com.osudroid.mods.hooks

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.game.objects.ObjectAppearance
import com.osudroid.mods.Mod

/**
 * An interface for [Mod]s that change how the hit objects look in gameplay.
 */
interface IModApplicableToObjectAppearance {

    /**
     * Applies this [Mod] to the [appearance] of [hitObject].
     *
     * @param increaseFirstObjectVisibility Whether the first object stays visible, as the player's setting asks.
     */
    fun applyToAppearance(hitObject: HitObject, appearance: ObjectAppearance, increaseFirstObjectVisibility: Boolean)
}
