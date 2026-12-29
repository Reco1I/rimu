package com.osudroid.mods.implementations

import com.osudroid.mods.Mod
import com.osudroid.mods.isInstanceOfAny
import com.osudroid.beatmaps.Beatmap
import com.osudroid.math.Interpolation
import com.osudroid.mods.hooks.IModApplicableToBeatmap
import com.osudroid.mods.hooks.IModApplicableToTrackRate
import com.reco1l.verktex.math.toFixed
import kotlinx.coroutines.CoroutineScope
import kotlin.math.max

/**
 * Represents a [Mod] that gradually adjusts the track's playback rate over time.
 */
abstract class ModTimeRamp : Mod(), IModApplicableToBeatmap, IModApplicableToTrackRate {
    /**
     * The starting speed of the track.
     */
    abstract var initialRate: Float

    /**
     * The final speed to ramp to.
     */
    abstract var finalRate: Float

    final override val isValidForMultiplayerAsFreeMod = false

    override fun isCompatibleWith(other: Mod) =
        !other.isInstanceOfAny(ModTimeRamp::class) && super.isCompatibleWith(other)

    private var initialRateTime = 0.0
    private var finalRateTime = 0.0

    override fun applyToBeatmap(beatmap: Beatmap, scope: CoroutineScope?) {
        initialRateTime = beatmap.hitObjects.objects.firstOrNull()?.startTime ?: 0.0

        finalRateTime = Interpolation.linear(
            initialRateTime,
            beatmap.hitObjects.objects.lastOrNull()?.endTime ?: 0.0,
            FINAL_RATE_PROGRESS
        )
    }

    override fun applyToRate(time: Double, rate: Float): Float {
        val amount = (time - initialRateTime) / max(1.0, finalRateTime - initialRateTime)

        return rate * Interpolation.linear(initialRate, finalRate, amount.toFloat().coerceIn(0f, 1f))
    }

    override val extraInformation
        get() = initialRate.toFixed(2) + "x - " + finalRate.toFixed(2) + "x"

    companion object {
        /**
         * The point in the beatmap at which the final rate should be reached.
         */
        const val FINAL_RATE_PROGRESS = 0.75
    }
}