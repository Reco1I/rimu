package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.mods.isInstanceOfAny
import com.osudroid.game.objects.ObjectAppearance
import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.mods.settings.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlin.jvm.JvmName

/**
 * Represents the Hidden mod.
 */
class ModHidden : ModWithVisibilityAdjustment() {
    override val name = "Hidden"
    override val acronym = "HD"
    override val description = "Play with no approach circles and fading circles/sliders."
    override val type = ModType.DifficultyIncrease

    override val isRanked
        get() = usesDefaultSettings

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(
            ModApproachDifferent::class,
            ModTraceable::class,
            ModFreezeFrame::class
        ) && super.isCompatibleWith(other)

    /**
     * Whether to only fade approach circles.
     *
     * The main object body will not fade when enabled.
     */
    @get:JvmName("isOnlyFadeApproachCircles")
    var onlyFadeApproachCircles by BooleanModSetting(
        name = "Only fade approach circles",
        key = "onlyFadeApproachCircles",
        defaultValue = false
    )

    override fun isFirstAdjustableObject(hitObject: HitObject) = hitObject !is Spinner

    // No approach circles but the first object's when it's kept visible, and the objects fade out before they're hit.
    override fun applyToAppearance(hitObject: HitObject, appearance: ObjectAppearance, increaseFirstObjectVisibility: Boolean) {
        if (!onlyFadeApproachCircles) {
            appearance.fadeOutDurationMultiplier = FADE_OUT_DURATION_MULTIPLIER.toFloat()
            appearance.showsHitExplosions = false
        }

        if (!isIncreasedVisibility(hitObject, increaseFirstObjectVisibility)) {
            appearance.isApproachCircleVisible = false
        }
    }

    override fun applyToBeatmap(beatmap: Beatmap, scope: CoroutineScope?) {
        super.applyToBeatmap(beatmap, scope)

        fun applyFadeInAdjustment(hitObject: HitObject) {
            scope?.ensureActive()

            // Sliders keep their default fade-in time to match osu!stable.
            if (hitObject !is Slider) {
                hitObject.timeFadeIn = hitObject.timePreempt * FADE_IN_DURATION_MULTIPLIER
            }

            if (hitObject is Slider) {
                hitObject.nestedHitObjects.forEach { applyFadeInAdjustment(it) }
            }
        }

        beatmap.hitObjects.objects.forEach { applyFadeInAdjustment(it) }
    }

    companion object {
        const val FADE_IN_DURATION_MULTIPLIER = 0.4
        const val FADE_OUT_DURATION_MULTIPLIER = 0.3
    }
}