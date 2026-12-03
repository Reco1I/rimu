package com.osudroid.mods.hooks

import com.osudroid.beatmaps.sections.BeatmapControlPoints
import com.osudroid.mods.Mod
import com.reco1l.verktex.data.Color4

/**
 * An interface for [Mod]s that color the hit objects instead of their combo.
 */
interface IModApplicableToComboColor {

    /**
     * The color of what's hit at [time], in milliseconds, in a beatmap of [controlPoints]. Null for the combo's.
     */
    fun comboColorAt(time: Double, controlPoints: BeatmapControlPoints): Color4?
}
