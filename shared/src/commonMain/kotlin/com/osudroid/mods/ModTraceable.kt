package com.osudroid.mods

import com.osudroid.game.objects.ObjectAppearance
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.utils.isInstanceOfAny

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
        appearance.showsBursts = false

        if (!isIncreasedVisibility(hitObject, increaseFirstObjectVisibility)) {
            appearance.isCircleVisible = false
        }
    }
}