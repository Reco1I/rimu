package com.osudroid.mods.hooks

import com.osudroid.mods.Mod

/**
 * An interface for [Mod]s that change the volume of the music and the hit sounds in gameplay.
 */
interface IModApplicableToVolume {

    /**
     * The volume of the music at [combo], null to leave it.
     */
    fun musicVolumeAt(combo: Int): Float?

    /**
     * The volume of the hit sounds at [combo], null to leave it.
     */
    fun hitSoundVolumeAt(combo: Int): Float?
}

/**
 * An interface for [Mod]s that play a metronome.
 */
interface IModEnablesMetronome {

    /**
     * Whether the metronome plays, given the player's metronome setting ([metronomeSwitch]: 0 never, 1 with the mods
     * asking it, 2 always).
     */
    fun enablesMetronome(metronomeSwitch: Int): Boolean
}

/**
 * An interface for [Mod]s whose change of rate changes the pitch of the music.
 */
interface IModShiftsPitch
