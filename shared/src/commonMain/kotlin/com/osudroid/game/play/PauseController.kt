package com.osudroid.game.play

import com.osudroid.OsuGame
import com.reco1l.verktex.time.FrameStableClock

/**
 * Pausing and resuming a [Player], and freezing it as it's paused or failed, under its pause menu.
 *
 * @param isGameOver Whether the game is over, see [FailController.isGameOver].
 */
class PauseController(
    private val player: Player,
    private val clock: FrameStableClock,
    private val hitObjects: HitObjectLifetimeController,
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

        // The HUD editor's menu, or leaving a match.
        if (player.onBackPressed()) {
            return
        }

        if (isGameOver()) {
            // Finishes the fail animation now.
            OsuGame.music.setFrequencyForcefully(FailAnimationContainer.MIN_FREQUENCY)
            return
        }

        hitObjects.stopLoopingSamples()

        if (player.context.aimAutomation == null && player.hasPlayerInput) {
            player.releaseInput()
        }

        freeze()
        player.showPauseMenu(isFail = false)
    }

    fun resume() {
        if (!isPaused) {
            return
        }

        player.unfreeze()
        isPaused = false

        if (isGameOver()) {
            player.loader.quit()
            return
        }

        if (!clock.isRunning && player.replayControls?.isPlaybackPaused != true) {
            clock.start()
            player.video.resume()
            hitObjects.playLoopingSamples()
        }
    }

    /**
     * Stops the gameplay where it is, as it's paused or failed.
     */
    fun freeze() {
        player.video.pause()
        clock.pause()
        isPaused = true
        player.freeze()
    }
}
