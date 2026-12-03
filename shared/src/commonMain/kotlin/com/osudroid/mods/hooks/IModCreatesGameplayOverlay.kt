package com.osudroid.mods.hooks

import com.osudroid.game.GameplayOverlay
import com.osudroid.mods.Mod

/**
 * An interface for [Mod]s that show something over the playfield in gameplay.
 */
interface IModCreatesGameplayOverlay {

    /**
     * Makes what this [Mod] shows over the playfield of a play.
     */
    fun createOverlay(): GameplayOverlay
}
