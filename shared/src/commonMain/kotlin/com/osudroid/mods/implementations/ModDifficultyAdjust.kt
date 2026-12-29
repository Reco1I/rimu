package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.mods.calculateRate
import com.osudroid.GameMode
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.reco1l.verktex.math.toDecimalString
import com.osudroid.mods.hooks.IModApplicableToDifficultyWithMods
import com.osudroid.mods.hooks.IModApplicableToHitObjectWithMods
import com.osudroid.mods.settings.*
import com.reco1l.verktex.math.toFixed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlin.jvm.JvmOverloads

/**
 * Represents the Difficulty Adjust mod. Serves as a container for forced difficulty statistics.
 */
class ModDifficultyAdjust @JvmOverloads constructor(
    cs: Float? = null,
    ar: Float? = null,
    od: Float? = null,
    hp: Float? = null
) : Mod(), IModApplicableToDifficultyWithMods, IModApplicableToHitObjectWithMods {

    /**
     * The circle size to enforce.
     */
    var cs by DifficultyAdjustModSetting(
        name = "Circle size",
        key = "cs",
        valueFormatter = { (it ?: defaultValue)?.toDecimalString(1) ?: "None" },
        minValue = 0f,
        maxValue = 15f,
        step = 0.1f,
        precision = 1,
        orderPosition = 0
    )

    /**
     * The approach rate to enforce.
     */
    var ar by DifficultyAdjustModSetting(
        name = "Approach rate",
        key = "ar",
        valueFormatter = { (it ?: defaultValue)?.toDecimalString(1) ?: "None" },
        minValue = 0f,
        maxValue = 12.5f,
        step = 0.1f,
        precision = 1,
        orderPosition = 1
    )

    /**
     * The overall difficulty to enforce.
     */
    var od by DifficultyAdjustModSetting(
        name = "Overall difficulty",
        key = "od",
        valueFormatter = { (it ?: defaultValue)?.toDecimalString(1) ?: "None" },
        minValue = 0f,
        maxValue = 11f,
        step = 0.1f,
        precision = 1,
        orderPosition = 2
    )

    /**
     * The health drain rate to enforce.
     */
    var hp by DifficultyAdjustModSetting(
        name = "Health drain",
        key = "hp",
        valueFormatter = { (it ?: defaultValue)?.toDecimalString(1) ?: "None" },
        minValue = 0f,
        maxValue = 11f,
        step = 0.1f,
        precision = 1,
        orderPosition = 3
    )

    init {
        this.cs = cs
        this.ar = ar
        this.od = od
        this.hp = hp
    }

    override val name = "Difficulty Adjust"
    override val acronym = "DA"
    override val description = "Override a beatmap's difficulty settings."
    override val type = ModType.Conversion
    override val requiresConfiguration = true

    // This mod has a different default than others as the default value of settings change based on the beatmap.
    override val usesDefaultSettings
        get() = settings.all { it.value == it.initialValue }

    /**
     * Sets this [ModDifficultyAdjust]'s default difficulty values. This does not change the current values of the
     * settings, but rather the default values that are used when the settings are reset.
     *
     * @param difficulty The [BeatmapDifficulty] to use as the default values.
     */
    fun setDefaultDifficulty(difficulty: BeatmapDifficulty) {
        getModSettingDelegate<DifficultyAdjustModSetting>(::cs).defaultValue = difficulty.gameplayCS
        getModSettingDelegate<DifficultyAdjustModSetting>(::ar).defaultValue = difficulty.ar
        getModSettingDelegate<DifficultyAdjustModSetting>(::od).defaultValue = difficulty.od
        getModSettingDelegate<DifficultyAdjustModSetting>(::hp).defaultValue = difficulty.hp
    }

    override fun isCompatibleWith(other: Mod): Boolean {
        if (!super.isCompatibleWith(other)) {
            return false
        }

        if (other is ModSmallCircle && cs != null) {
            return false
        }

        if (cs != null && ar != null && od != null && hp != null) {
            return other !is ModEasy && other !is ModHardRock && other !is ModReallyEasy
        }

        return true
    }

    override fun applyToDifficulty(mode: GameMode, difficulty: BeatmapDifficulty, mods: Iterable<Mod>) =
        difficulty.let {
            it.difficultyCS = getValue(cs, it.difficultyCS)
            it.gameplayCS = getValue(cs, it.gameplayCS)
            it.ar = getValue(ar, it.ar)
            it.od = getValue(od, it.od)
            it.hp = getValue(hp, it.hp)

            // Special case for force AR in replay version 6 and older, where the AR value is kept constant with respect
            // to game time. This makes the player perceive the AR as is under all speed multipliers.
            if (ar != null && mods.any { m -> m is ModReplayV6 }) {
                val preempt = BeatmapDifficulty.difficultyRange(ar!!.toDouble(), HitObject.PREEMPT_MAX, HitObject.PREEMPT_MID, HitObject.PREEMPT_MIN)
                val trackRate = mods.calculateRate()

                it.ar = BeatmapDifficulty.inverseDifficultyRange(preempt * trackRate, HitObject.PREEMPT_MAX, HitObject.PREEMPT_MID, HitObject.PREEMPT_MIN).toFloat()
            }
        }

    override fun applyToHitObject(mode: GameMode, hitObject: HitObject, mods: Iterable<Mod>, scope: CoroutineScope?) {
        // Special case for force AR in replay version 6 and older, where the AR value is kept constant with respect to
        // game time. This makes the player perceive the fade in animation as is under all speed multipliers.
        if (ar == null || mods.none { it is ModReplayV6 }) {
            return
        }

        applyOldFadeAdjustment(hitObject, mods)

        if (hitObject is Slider) {
            hitObject.nestedHitObjects.forEach {
                scope?.ensureActive()

                applyOldFadeAdjustment(it, mods)
            }
        }
    }

    private fun applyOldFadeAdjustment(hitObject: HitObject, mods: Iterable<Mod>) {
        val initialTrackRate = mods.calculateRate()
        val currentTrackRate = mods.calculateRate(hitObject.startTime)

        // Cancel the rate that was initially applied to timePreempt (via applyToDifficulty above and
        // HitObject.applyDefaults) and apply the current one.
        hitObject.timePreempt *= currentTrackRate / initialTrackRate

        hitObject.timeFadeIn *= currentTrackRate
    }

    private fun getValue(value: Float?, fallback: Float) = value ?: fallback

    override val extraInformation: String
        get() {
            val settings = mutableListOf<String>()

            if (cs != null) {
                settings += "CS" + cs!!.toFixed(1)
            }

            if (ar != null) {
                settings += "AR" + ar!!.toFixed(1)
            }

            if (od != null) {
                settings += "OD" + od!!.toFixed(1)
            }

            if (hp != null) {
                settings += "HP" + hp!!.toFixed(1)
            }

            return settings.joinToString(", ")
        }
}