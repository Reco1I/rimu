package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.mods.isInstanceOfAny
import com.osudroid.game.objects.ObjectAppearance
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Spinner

/**
 * Represents the Traceable mod.
 */
class ModTraceable : ModWithVisibilityAdjustment() {
    override val name = "Traceable"
    override val acronym = "TC"
    override val description = "Put your faith in the approach circles..."
    override val type = ModType.DifficultyIncrease

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(ModHidden::class) && super.isCompatibleWith(other)

    override fun isFirstAdjustableObject(hitObject: HitObject) = hitObject !is Spinner

    // Only the approach circles show, the first object's circles too when it's kept visible.
    override fun applyToAppearance(hitObject: HitObject, appearance: ObjectAppearance, increaseFirstObjectVisibility: Boolean) {
        appearance.approachCircleStyle = ObjectAppearance.ApproachCircleStyle.Traceable
        appearance.showsHitExplosions = false

        if (!isIncreasedVisibility(hitObject, increaseFirstObjectVisibility)) {
            appearance.isCircleVisible = false
        }
    }
}