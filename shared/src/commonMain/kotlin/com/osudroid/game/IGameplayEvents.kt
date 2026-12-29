package com.osudroid.game

import com.osudroid.ui.hud.HUDElement
import com.osudroid.beatmaps.hitobjects.HitObject

/**
 * What the HUD is told of a play that isn't its score: the score and the health are the processors' bindables, which
 * elements bind to ([HUDElement.bindTo]).
 */
interface IGameplayEvents {

    fun onGameplayUpdate(game: GameplayState, secondsElapsed: Float)

    /**
     * Called when a pointer down event occurs in gameplay.
     *
     * @param time The time in seconds when the event occurred with respect to gameplay time.
     */
    fun onGameplayTouchDown(time: Float)

    fun onHitObjectLifetimeStart(obj: HitObject)

    fun onBreakStateChange(isBreak: Boolean)

    /**
     * Called when the gameplay is seeked to a new position.
     */
    fun onSeek()

}