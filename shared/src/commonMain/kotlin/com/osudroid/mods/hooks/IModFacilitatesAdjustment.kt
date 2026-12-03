package com.osudroid.mods.hooks

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.mods.Mod

/**
 * An interface for [Mod]s that aids in adjustments to a [HitObject] or [BeatmapDifficulty].
 *
 * [Mod]s marked by this interface will be passed into [IModApplicableToDifficulty]s and [IModApplicableToHitObject]s.
 */
interface IModFacilitatesAdjustment