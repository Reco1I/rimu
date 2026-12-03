package com.osudroid.beatmaps

import com.osudroid.GameMode
import com.osudroid.beatmaps.hitwindows.StandardHitWindow
import com.osudroid.mods.Mod
import kotlin.jvm.JvmOverloads

/**
 * Represents a [PlayableBeatmap] for [GameMode.Standard] game mode.
 */
class StandardPlayableBeatmap @JvmOverloads constructor(
    baseBeatmap: IBeatmap,
    mods: Iterable<Mod>? = null
) : PlayableBeatmap(baseBeatmap, mods) {
    override fun createHitWindow() = StandardHitWindow(difficulty.od)
}