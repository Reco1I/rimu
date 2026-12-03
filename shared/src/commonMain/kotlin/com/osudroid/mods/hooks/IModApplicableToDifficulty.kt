package com.osudroid.mods.hooks

import com.osudroid.GameMode
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.mods.Mod

/**
 * An interface for [Mod]s that make general adjustments to difficulty.
 */
interface IModApplicableToDifficulty {
    /**
     * Applies this [IModApplicableToDifficulty] to a [BeatmapDifficulty].
     *
     * This is typically called post beatmap conversion.
     *
     * @param mode The [GameMode] to apply for.
     * @param difficulty The [BeatmapDifficulty] to mutate.
     * @param adjustmentMods [Mod]s that apply [IModFacilitatesAdjustment].
     */
    fun applyToDifficulty(
        mode: GameMode,
        difficulty: BeatmapDifficulty,
        adjustmentMods: Iterable<IModFacilitatesAdjustment>
    )
}