package com.osudroid.game.play.components

import com.osudroid.game.play.MultiplayerPlayer
import com.osudroid.scoring.ScoreBoardItem
import com.reco1l.verktex.Logger
import com.osudroid.multiplayer.MultiplayerClient

import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.multiplayer.toBoardItem
import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.scoring.ScoreInfo
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.math.max
import com.osudroid.OsuGame
import kotlinx.coroutines.launch

/**
 * What an attempt tells the multiplayer room, and asks of it: its live score, skipping, leaving and its final score.
 * Only a [MultiplayerPlayer] has one.
 */
class MultiplayerSync(private val client: MultiplayerClient) {

    // The real time when the player last pressed back, in milliseconds since the start, -1 before.
    private var lastBackPressTime = -1f

    private var isSkipRequested = false

    // The real time elapsed since the attempt started, in milliseconds.
    private var realTimeElapsed = 0L

    // The real time elapsed since the live score was last sent, in milliseconds.
    private var statisticDataTimeElapsed = 0L

    // The live score sent last, to send it again only once it changed.
    private var lastScoreSent: ScoreBoardItem? = null


    /**
     * Sends the live score every 3 seconds, when it changed.
     *
     * @param deltaTime The gameplay time of the frame, in seconds.
     * @param speedMultiplier The rate gameplay goes at, to tell the real time of the frame.
     */
    fun update(deltaTime: Float, speedMultiplier: Float, score: ScoreProcessor, playerName: String, isAlive: Boolean) {
        val mSecElapsed = (deltaTime / speedMultiplier * 1000).toLong()
        realTimeElapsed += mSecElapsed
        statisticDataTimeElapsed += mSecElapsed

        // Sending statistics data every 3000ms if data was changed
        if (statisticDataTimeElapsed > 3000) {
            statisticDataTimeElapsed %= 3000

            if (client.isConnected) {
                val liveScore = context(client) { score.toBoardItem(playerName, isAlive) }

                if (liveScore != lastScoreSent) {
                    lastScoreSent = liveScore
                    OsuGame.scope.launch {
                        runCatching { RoomAPI.submitLiveScore(liveScore.toJson()) }
                            .onFailure { Logger.e("MultiplayerSync", "Failed to submit the live score", it) }
                    }
                }
            }
        }
    }

    /**
     * Called as the player presses back: the second press, once enough time passed, leaves the match.
     *
     * @return Whether the player leaves the match.
     */
    fun onBackPress(): Boolean {
        // Setting a delay of 300ms minimum for the player to tap back button again.
        if (lastBackPressTime > 0 && realTimeElapsed - lastBackPressTime > max(300f, Settings[OsuSettings.BackButtonPressTime] * 1.5f)) {
            return true
        }

        lastBackPressTime = realTimeElapsed.toFloat()
        Toasts.show("Tap twice to exit to room.")
        return false
    }

    /**
     * Asks the room to skip the intro, once: [onRequest] is called then, before it's asked.
     */
    fun requestSkip(onRequest: () -> Unit) {
        if (isSkipRequested) {
            return
        }

        isSkipRequested = true
        onRequest()

        OsuGame.scope.launch { RoomAPI.requestSkip() }
        Toasts.show("Skip requested")
    }

    /**
     * Sends the final score of the attempt, when connected.
     */
    fun submitFinalScore(score: ScoreInfo) {
        if (client.isConnected) {
            OsuGame.scope.launch {
                runCatching { RoomAPI.submitFinalScore(score.toJson()) }
                    .onFailure { Logger.e("MultiplayerSync", "Failed to submit the final score", it) }
            }
        }
    }

    /**
     * Shows the chat of the room, when connected.
     */
    fun showChat() {
        if (client.isConnected) {
            client.roomScene!!.chat.show()
        }
    }

    /**
     * Hides the chat of the room, when connected.
     */
    fun hideChat() {
        if (client.isConnected) {
            client.roomScene!!.chat.hide()
        }
    }
}
