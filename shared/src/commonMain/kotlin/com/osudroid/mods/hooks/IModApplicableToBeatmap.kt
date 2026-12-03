package com.osudroid.mods.hooks

import com.osudroid.beatmaps.Beatmap
import com.osudroid.mods.Mod
import kotlinx.coroutines.CoroutineScope

/**
 * An interface for [Mod]s that applies changes to a [Beatmap] after conversion and post-processing has completed.
 */
interface IModApplicableToBeatmap {
    /**
     * Applies this [IModApplicableToBeatmap] to a [Beatmap].
     *
     * @param beatmap The [Beatmap] to apply to.
     * @param scope The [CoroutineScope] to use for the operation.
     */
    fun applyToBeatmap(beatmap: Beatmap, scope: CoroutineScope? = null)
}
