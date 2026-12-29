package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.mods.hooks.IModApplicableToBeatmap
import com.osudroid.mods.hooks.IModApplicableToObjectAppearance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive

/**
 * A [Mod] which applies visibility adjustments to [HitObject]s with an optional increased visibility adjustment
 * depending on the user's "increase first object visibility" setting.
 */
sealed class ModWithVisibilityAdjustment : Mod(), IModApplicableToBeatmap, IModApplicableToObjectAppearance {
    /**
     * The first adjustable [HitObject].
     */
    var firstObject: HitObject? = null
        private set

    /**
     * Checks whether the provided [HitObject] should be considered as the "first" adjustable object. Can be used to
     * skip spinners, for instance.
     *
     * @param hitObject The [HitObject] to check.
     * @return `true` if the [HitObject] is the first adjustable object, `false` otherwise.
     */
    protected open fun isFirstAdjustableObject(hitObject: HitObject) = true

    /**
     * Whether [hitObject] is kept visible: the first adjustable object, when [increaseFirstObjectVisibility].
     */
    protected fun isIncreasedVisibility(hitObject: HitObject, increaseFirstObjectVisibility: Boolean) =
        increaseFirstObjectVisibility && hitObject === firstObject

    override fun applyToBeatmap(beatmap: Beatmap, scope: CoroutineScope?) {
        firstObject = getFirstAdjustableObject(beatmap.hitObjects, scope)
    }

    private fun getFirstAdjustableObject(hitObjects: Iterable<HitObject>, scope: CoroutineScope?): HitObject? {
        for (hitObject in hitObjects) {
            scope?.ensureActive()

            if (isFirstAdjustableObject(hitObject)) {
                return hitObject
            }

            if (hitObject is Slider) {
                val nestedResult = getFirstAdjustableObject(hitObject.nestedHitObjects, scope)

                if (nestedResult != null) {
                    return nestedResult
                }
            }
        }

        return null
    }
}