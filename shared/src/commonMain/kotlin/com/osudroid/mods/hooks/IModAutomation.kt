package com.osudroid.mods.hooks

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitwindows.HitWindow
import com.osudroid.mods.Mod
import com.osudroid.replay.Replay

/**
 * An interface for [Mod]s that play the beatmap themselves: the play is the replay they make, played as one.
 */
interface IModCreatesReplay {

    /**
     * The replay of [objects], the hit objects of the play in order.
     *
     * @param reflectsInput Whether the input is flipped as the playfield is, see [IModReflectsInput]: replays record
     * the positions unflipped.
     */
    fun createReplay(objects: List<HitObject>, reflectsInput: Boolean): Replay
}

/**
 * An interface for [Mod]s that aim for the player: the cursor moves by itself, the objects are hit wherever the player
 * presses, and spinners spin by themselves.
 */
interface IModAutomatesAim {

    /**
     * The movements of the cursor over [objects], the hit objects of the play in order, shown as the player's
     * cursor. Its presses only show.
     *
     * @param reflectsInput Whether the input is flipped as the playfield is, see [IModReflectsInput].
     */
    fun createAimPath(objects: List<HitObject>, reflectsInput: Boolean): Replay

    /**
     * How early an object can be hit, in milliseconds before its start, for its [hitWindow].
     */
    fun hittableRange(hitWindow: HitWindow): Double
}

/**
 * An interface for [Mod]s that press for the player: the objects are hit as the cursor is over them.
 */
interface IModAutomatesPresses {

    /**
     * How early an object is hit when the cursor is over it, in milliseconds before its start.
     */
    val pressLeniency: Double
}
