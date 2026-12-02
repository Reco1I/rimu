package com.osudroid.game.play

import com.osudroid.OsuGame
import com.osudroid.multiplayer.Multiplayer
import com.reco1l.verktex.time.FrameStableClock

/**
 * Pausing and resuming an attempt, and freezing it as it's paused or failed. Its view shows the pause menu.
 *
 * @param isGameOver Whether the game is over, see [FailController.isGameOver].
 */
class PauseController(
    private val attempt: GameplayAttempt,
    private val clock: FrameStableClock,
    private val hitObjects: HitObjectLifetimeController,
    private val view: () -> GameplayView,
    private val multiplayer: () -> MultiplayerSync,
    private val isGameOver: () -> Boolean
) {

    /**
     * Whether the gameplay is paused: by the player, or by the end of the fail animation.
     */
    var isPaused = false
        private set


    /**
     * The state as the attempt starts.
     */
    fun reset() {
        isPaused = false
    }

    fun pause() {
        if (isPaused) {
            return
        }

        if (attempt.isHUDEditorMode) {
            view().hud.onBackPress()
            return
        }

        if (Multiplayer.isMultiplayer) {
            val multiplayer = multiplayer()

            if (multiplayer.onBackPress()) {
                // Room being null can happen when the player disconnects from socket while playing
                multiplayer.submitFinalScore(attempt.stat)

                Multiplayer.log("Player left the match.")
                attempt.session.quit()
            }
            return
        }

        if (isGameOver()) {
            // Finishes the fail animation now.
            OsuGame.music.setFrequencyForcefully(FailAnimationContainer.MIN_FREQUENCY)
            return
        }

        hitObjects.stopLoopingSamples()

        if (attempt.context.aimAutomation == null && !attempt.isReplaying) {
            view().releaseInput()
        }

        freeze()
        view().showPauseMenu(isFail = false)
    }

    fun resume() {
        if (!isPaused) {
            return
        }

        view().unfreeze()
        isPaused = false

        if (isGameOver()) {
            attempt.session.quit()
            return
        }

        if (!clock.isRunning && attempt.replayControls?.isPlaybackPaused != true) {
            clock.start()
            view().video.resume()
            hitObjects.playLoopingSamples()
        }
    }

    /**
     * Stops the gameplay where it is, as it's paused or failed.
     */
    fun freeze() {
        view().video.pause()
        clock.pause()
        isPaused = true
        view().freeze()
    }
}
