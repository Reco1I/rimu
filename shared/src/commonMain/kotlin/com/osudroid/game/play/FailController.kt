package com.osudroid.game.play

import com.osudroid.mods.IModHasFailCondition
import com.osudroid.multiplayer.Multiplayer
import com.osudroid.ui.v2.SkinSounds
import com.reco1l.verktex.ui.toast.Toasts

/**
 * Failing a [Player]'s attempt: running out of health, mods' fail conditions, which fail it or start it again, and the
 * game over. The player plays the fail animation, then is frozen ([PauseController.freeze]) under the fail menu.
 *
 * @param onGameOver Called as the attempt fails, before the fail animation.
 */
class FailController(
    private val player: Player,
    private val hitObjects: HitObjectLifetimeController,
    private val pauses: PauseController,
    private val multiplayer: () -> MultiplayerSync,
    private val onGameOver: () -> Unit
) {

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


    /**
     * The state as the attempt starts, or as a replay is seeked: not failed.
     */
    fun reset() {
        isGameOver = false
        failBehavior = null
        hasFailed = false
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
            player.stat.changeHp(-1.0f)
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
            player.loader.retry()
        }
    }

    private fun gameOver() {
        if (isGameOver) {
            return
        }
        isGameOver = true

        if (!player.isReplaying) {
            player.releaseInput()
        }

        if (Multiplayer.isMultiplayer) {
            if (Multiplayer.isConnected) {
                Multiplayer.log("Player has lost, moving to room scene.")
            }
            multiplayer().submitFinalScore(player.stat)
            player.loader.quit()
            return
        }

        hitObjects.stopLoopingSamples()

        if (failBehavior == IModHasFailCondition.FailBehavior.Restart) {
            pauses.freeze()
            return
        }

        SkinSounds.get("failsound").play()
        onGameOver()

        player.playFailAnimation {
            pauses.freeze()
            player.showPauseMenu(isFail = true)
        }
    }
}
