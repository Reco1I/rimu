package com.osudroid.mods.hooks

import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.mods.Mod

/**
 * An interface for [Mod]s that are no longer available to be selected by the user, but can be migrated into a new [Mod].
 */
interface IMigratableMod {
    /**
     * Migrates this [IMigratableMod] to a new [Mod].
     *
     * @param difficulty The [BeatmapDifficulty] to migrate this [IMigratableMod] against.
     * @return The new [Mod].
     */
    fun migrate(difficulty: BeatmapDifficulty): Mod
}