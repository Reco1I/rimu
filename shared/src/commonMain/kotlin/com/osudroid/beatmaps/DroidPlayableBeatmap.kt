package com.osudroid.beatmaps

import com.osudroid.mods.implementations.ModPrecise
import com.osudroid.GameMode
import com.osudroid.beatmaps.hitwindows.DroidHitWindow
import com.osudroid.beatmaps.hitwindows.PreciseDroidHitWindow
import com.osudroid.mods.Mod
import kotlin.jvm.JvmOverloads

/**
 * Represents a [PlayableBeatmap] for [GameMode.Droid] game mode.
 */
class DroidPlayableBeatmap @JvmOverloads constructor(
    baseBeatmap: IBeatmap,
    mods: Iterable<Mod>? = null
) : PlayableBeatmap(baseBeatmap, mods) {
    override fun createHitWindow() =
        if (ModPrecise::class in mods) PreciseDroidHitWindow(difficulty.od)
        else DroidHitWindow(difficulty.od)
}