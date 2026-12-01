package com.osudroid.mods

import com.osudroid.game.GameplayOverlay

/**
 * An interface for [Mod]s that show something over the playfield in gameplay.
 */
interface IModCreatesGameplayOverlay {

    /**
     * Makes what this [Mod] shows over the playfield of a play.
     */
    fun createOverlay(): GameplayOverlay
}
