package com.osudroid.game.session

import com.osudroid.game.replay.ReplayControls
import com.osudroid.ui.v2.game.BreakAnimator
import com.osudroid.ui.v2.game.GameplayPlayfield
import com.osudroid.ui.v2.hud.GameplayHUD
import com.reco1l.verktex.ui.Scene

/**
 * What a [GameplayAttempt] is shown with: [GameplayScene]. The attempt simulates the play, and tells its view what
 * changed for it to show.
 */
interface GameplayView {

    /**
     * The scene the attempt is shown in.
     */
    val scene: Scene

    /**
     * The playfield the hit objects and the cursors are in, in osu!pixels.
     */
    val playfield: GameplayPlayfield

    /**
     * The video of the beatmap, kept in time with the attempt.
     */
    val video: VideoController

    /**
     * The HUD, which the judgements are reported to. Made by [build].
     */
    val hud: GameplayHUD

    /**
     * The break screen, which the breaks are shown with. Made by [build].
     */
    val breakAnimator: BreakAnimator

    /**
     * The controls of a replay watched, null otherwise. Made by [build].
     */
    val replayControls: ReplayControls?

    /**
     * Loads the background, early, as the attempt starts loading.
     */
    fun loadBackground()

    /**
     * Makes what's shown over the gameplay (the HUD, the break screen, the skip button...), once the attempt has its
     * statistics.
     */
    fun build()

    /**
     * Shows the attempt as it starts.
     */
    fun show()

    /**
     * Called as the attempt starts again in place, as the HUD editor plays it in a loop.
     */
    fun onRestart()

    /**
     * Updates what follows the gameplay, by [deltaTime] seconds of it.
     */
    fun onStep(deltaTime: Float)

    /**
     * Called as an object starts showing.
     */
    fun onObjectLifetimeStart()

    /**
     * Shows the part of the time to skip that's left, from 1 to 0, or takes the skip button away when null.
     */
    fun setSkipRemaining(remaining: Float?)

    /**
     * Called once the intro was skipped [difference] seconds ahead.
     */
    fun onSkipped(difference: Float)

    /**
     * Releases the player's cursors, as the gameplay stops taking them.
     */
    fun releaseInput()

    /**
     * Stops updating with the gameplay, frozen.
     */
    fun freeze()

    /**
     * Shows the pause menu, or the fail one.
     */
    fun showPauseMenu(isFail: Boolean)

    /**
     * Updates with the gameplay again, the pause menu gone.
     */
    fun unfreeze()

    /**
     * Plays the fail animation, then calls [onFinished].
     */
    fun playFailAnimation(onFinished: () -> Unit)

    /**
     * Called as the attempt ends with its objects judged, before the results show.
     */
    fun onFinished()
}
