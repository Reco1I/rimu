package com.osudroid.game.session

import com.osudroid.OsuGame
import com.osudroid.mods.IModHasFailCondition
import com.osudroid.multiplayer.Multiplayer
import com.osudroid.ui.v2.SkinSounds
import com.osudroid.ui.v2.game.PauseMenu
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.ui.toast.Toasts

/**
 * Pausing and failing an attempt: the pause menu, the game over, mods' fail conditions and the fail animation.
 */
class PauseAndFail(
    private val scene: GameplayScene,
    private val clock: FrameStableClock,
    private val video: VideoController,
    private val activeObjects: ActiveObjects,
    private val tree: GameplaySceneTree,
    private val multiplayer: () -> MultiplayerSync,
    private val releaseInput: () -> Unit,
    private val onGameOver: () -> Unit
) {

    /**
     * Whether the gameplay is paused: by the player, or by the end of the fail animation.
     */
    var isPaused = false
        private set

    /**
     * Whether the game is over: failed, or a mod's fail condition restarts it.
     */
    var isGameOver = false
        private set

    /**
     * Whether the player failed but kept playing, as in multiplayer: the score isn't submitted.
     */
    var hasFailed = false
        private set

    // What failed the attempt, when a mod's fail condition did, see onFail.
    private var failBehavior: IModHasFailCondition.FailBehavior? = null

    private var pauseMenu: PauseMenu? = null
    private var failAnimation: FailAnimation? = null


    /**
     * The state as the attempt starts.
     */
    fun reset() {
        isPaused = false
        clearFailure()
    }

    /**
     * Forgets the attempt failed, as a replay is seeked.
     */
    fun clearFailure() {
        isGameOver = false
        failBehavior = null
        hasFailed = false
    }

    /**
     * Updates the fail animation, with the scene.
     */
    fun update(deltaTime: Float) {
        failAnimation?.update(deltaTime)
    }

    fun pause() {
        if (isPaused) {
            return
        }

        if (scene.isHUDEditorMode) {
            scene.hud.onBackPress()
            return
        }

        if (Multiplayer.isMultiplayer) {
            val multiplayer = multiplayer()

            if (multiplayer.onBackPress()) {
                // Room being null can happen when the player disconnects from socket while playing
                multiplayer.submitFinalScore(scene.stat)

                Multiplayer.log("Player left the match.")
                scene.gameplay.quit()
            }
            return
        }

        if (isGameOver) {
            // Finishes the fail animation now.
            OsuGame.music.setFrequencyForcefully(FailAnimation.MIN_FREQUENCY)
            return
        }

        activeObjects.stopLoopingSamples()

        if (scene.context.aimAutomation == null && !scene.isReplaying) {
            releaseInput()
        }

        freeze()
        showPauseMenu(isFail = false)
    }

    fun resume() {
        if (!isPaused) {
            return
        }

        scene.ignoreUpdate = false
        scene.hud.ignoreUpdate = false

        pauseMenu?.hide()
        pauseMenu = null

        isPaused = false

        if (isGameOver) {
            scene.gameplay.quit()
            return
        }

        if (!clock.isRunning && scene.replayControls?.isPlaybackPaused != true) {
            clock.start()
            video.resume()
            activeObjects.playLoopingSamples()
        }
    }

    /**
     * Called once health ran out and no life is left: the play fails, though it goes on in multiplayer.
     *
     * @return Whether the step ends there.
     */
    fun onHealthDepleted(): Boolean {
        if (Multiplayer.isMultiplayer) {
            if (!hasFailed) {
                Toasts.show("You failed but you can continue playing.")
            }
            hasFailed = true
            return false
        }

        gameOver()
        return true
    }

    /**
     * Fails the play when a mod's fail condition is met by a judgement, see [IModHasFailCondition]. A restart happens
     * in the next step ([updateRestart]), as the objects of this one are judged.
     */
    fun onFail(behavior: IModHasFailCondition.FailBehavior) {
        failBehavior = behavior

        if (behavior == IModHasFailCondition.FailBehavior.Fail) {
            scene.stat.changeHp(-1.0f)
            gameOver()
        }
    }

    /**
     * Starts the play again when a mod's fail condition asked for it, see [onFail].
     */
    fun updateRestart() {
        if (failBehavior != IModHasFailCondition.FailBehavior.Restart || isGameOver) {
            return
        }

        gameOver()

        if (!Multiplayer.isMultiplayer) {
            scene.gameplay.retry()
        }
    }

    // Stops the gameplay where it is, as it's paused or failed.
    private fun freeze() {
        video.pause()
        clock.pause()
        isPaused = true

        scene.ignoreUpdate = true
        scene.hud.ignoreUpdate = true
    }

    private fun showPauseMenu(isFail: Boolean) {
        pauseMenu = PauseMenu(scene, isFail).also { it.show() }
    }

    private fun gameOver() {
        if (isGameOver) {
            return
        }
        isGameOver = true

        if (!scene.isReplaying) {
            releaseInput()
        }

        if (Multiplayer.isMultiplayer) {
            if (Multiplayer.isConnected) {
                Multiplayer.log("Player has lost, moving to room scene.")
            }
            multiplayer().submitFinalScore(scene.stat)
            scene.gameplay.quit()
            return
        }

        activeObjects.stopLoopingSamples()

        if (failBehavior == IModHasFailCondition.FailBehavior.Restart) {
            freeze()
            return
        }

        SkinSounds.get("failsound").play()
        onGameOver()

        failAnimation = FailAnimation(
            OsuGame.music, tree.objectPlayfield, tree.behindObjects, scene.context.timing.speedMultiplier,
            onSpeedChanged = video::setPlaybackSpeed,
            onFinished = {
                failAnimation = null
                freeze()
                showPauseMenu(isFail = true)
            }
        )
    }
}
