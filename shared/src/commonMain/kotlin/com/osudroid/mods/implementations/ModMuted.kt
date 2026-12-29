package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.osudroid.settings.MetronomeMode
import com.osudroid.mods.hooks.IModApplicableToVolume
import com.osudroid.mods.hooks.IModEnablesMetronome
import com.osudroid.mods.settings.*
import kotlin.jvm.JvmName
import kotlin.math.max
import kotlin.reflect.KProperty

/**
 * Represents the Muted mod.
 */
class ModMuted : Mod(), IModApplicableToVolume, IModEnablesMetronome {
    override val name = "Muted"
    override val acronym = "MU"
    override val description = "Can you still feel the rhythm without music?"
    override val type = ModType.Fun

    /**
     * Increase volume as combo builds.
     */
    @get:JvmName("isInverseMuting")
    var inverseMuting by object : BooleanModSetting(
        name = "Start muted",
        key = "inverseMuting",
        defaultValue = false
    ) {
        override var value
            get() = super.value
            set(value) {
                super.value = value
                onValueChange(value)
            }

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            super.setValue(thisRef, property, value)
            onValueChange(value)
        }

        private fun onValueChange(newValue: Boolean) {
            getModSettingDelegate<IntegerModSetting>(::muteComboCount).minValue = if (newValue) 1 else 0
        }
    }

    /**
     * Add a metronome beat to help the player keep track of the rhythm.
     */
    @get:JvmName("isEnableMetronome")
    var enableMetronome by BooleanModSetting(
        name = "Enable metronome",
        key = "enableMetronome",
        defaultValue = true
    )

    /**
     * The combo count at which point the track reaches its final volume.
     */
    var muteComboCount by IntegerModSetting(
        name = "Final volume at combo",
        key = "muteComboCount",
        defaultValue = 100,
        minValue = 0,
        maxValue = 500
    )

    /**
     * Hit sounds are also muted alongside the track.
     */
    @get:JvmName("affectsHitSounds")
    var affectsHitSounds by BooleanModSetting(
        name = "Mute hit sounds",
        key = "affectsHitSounds",
        defaultValue = true
    )

    /**
     * Obtains the volume at a given combo.
     *
     * @param combo The combo.
     * @return The volume at [combo], where 0 is muted and 1 is full volume.
     */
    override fun musicVolumeAt(combo: Int) = volumeAt(combo)

    override fun hitSoundVolumeAt(combo: Int) = if (affectsHitSounds) volumeAt(combo) else null

    override fun enablesMetronome(mode: MetronomeMode) = enableMetronome

    fun volumeAt(combo: Int): Float {
        val volume = (combo / max(1f, muteComboCount.toFloat())).coerceIn(0f, 1f)

        return if (inverseMuting) volume else 1 - volume
    }
}