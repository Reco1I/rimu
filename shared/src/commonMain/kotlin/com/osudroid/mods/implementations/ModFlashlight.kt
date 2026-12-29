package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.ModType
import com.reco1l.verktex.math.toDecimalString
import com.osudroid.mods.hooks.IModCreatesGameplayOverlay
import com.osudroid.mods.settings.*
import com.osudroid.ui.game.FlashLightEntity
import kotlin.jvm.JvmName
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Represents the Flashlight mod.
 */
class ModFlashlight : Mod(), IModCreatesGameplayOverlay {
    override val name = "Flashlight"
    override val acronym = "FL"
    override val description = "Restricted view area."
    override val type = ModType.DifficultyIncrease

    override val isRanked
        get() = usesDefaultSettings

    // The area around the cursor that remains visible.
    override fun createOverlay() = FlashLightEntity(this)

    /**
     * The amount of seconds until the flashlight reaches the cursor.
     */
    var followDelay by FloatModSetting(
        name = "Flashlight follow delay",
        key = "areaFollowDelay",
        valueFormatter = { "${round(it * 1000).toInt()}ms" },
        defaultValue = DEFAULT_FOLLOW_DELAY,
        minValue = DEFAULT_FOLLOW_DELAY,
        maxValue = DEFAULT_FOLLOW_DELAY * 10,
        step = DEFAULT_FOLLOW_DELAY,
        precision = 2,
        orderPosition = 0
    )

    /**
     * The multiplier applied to the default Flashlight size.
     */
    var sizeMultiplier by FloatModSetting(
        name = "Flashlight size",
        key = "sizeMultiplier",
        valueFormatter = { "${it.toDecimalString(1)}x" },
        defaultValue = DEFAULT_SIZE_MULTIPLIER,
        minValue = 0.5f,
        maxValue = 2f,
        step = 0.1f,
        precision = 1,
        orderPosition = 1
    )

    /**
     * Whether to decrease the Flashlight size as combo increases.
     */
    @get:JvmName("isComboBasedSize")
    var comboBasedSize by BooleanModSetting(
        name = "Change size based on combo",
        key = "comboBasedSize",
        defaultValue = true,
        orderPosition = 2
    )

    override val extraInformation
        get() = if (usesDefaultSettings) super.extraInformation else buildString {
            if (followDelay != DEFAULT_FOLLOW_DELAY) {
                append("${(followDelay * 1000).roundToInt()}ms, ")
            }

            if (sizeMultiplier != DEFAULT_SIZE_MULTIPLIER) {
                append("${sizeMultiplier.toDecimalString(1)}x, ")
            }
        }.substringBeforeLast(", ")

    companion object {
        /**
         * The default amount of seconds until the flashlight reaches the cursor.
         */
        const val DEFAULT_FOLLOW_DELAY = 0.12f

        /**
         * The default multiplier applied to the default Flashlight size.
         */
        const val DEFAULT_SIZE_MULTIPLIER = 1f
    }
}