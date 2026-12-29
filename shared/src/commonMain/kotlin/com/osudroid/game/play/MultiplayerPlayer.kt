package com.osudroid.game.play

import com.osudroid.game.play.components.MultiplayerSync
import com.reco1l.verktex.Logger
import com.osudroid.multiplayer.MultiplayerClient

import com.osudroid.multiplayer.logMultiplayer

import com.osudroid.ui.scenes.results.MultiplayerResultsScene
import com.osudroid.ui.scenes.results.ResultsScene

import com.osudroid.OsuGame
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayRequest
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.skinning.SkinSounds
import com.osudroid.ui.scenes.multiplayer.LobbyScene
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.ui.toast.Toasts
import kotlinx.coroutines.launch

/**
 * A play in a multiplayer room, as osu!lazer's `MultiplayerPlayer`: it starts once every player loaded it, sends its
 * live score and its final one through its [MultiplayerSync], shows the room's chat in the breaks, asks the room to
 * skip, leaves on a second back press, goes on once its health ran out and shows the live leaderboard. Leaving it
 * goes back to the room, or to the lobby once disconnected.
 */
class MultiplayerPlayer(
    loader: PlayerLoader,
    loaded: LoadedPlay,
    request: PlayRequest,
    private val client: MultiplayerClient
) : Player(loader, loaded, request) {

    // What the attempt tells the room, made again as it starts.
    private var sync = MultiplayerSync(client)

    override val hasLiveLeaderboard: Boolean
        get() = true

    internal override val keepsPlayingOnFail: Boolean
        get() = true

    internal override val retriesOnFailCondition: Boolean
        get() = false

    // The match goes on to its results with the others.
    override val waitsForStoryboardOutro: Boolean
        get() = false

    // The chat's height is in window pixels.
    override val skipOverlayBottomPadding: Float
        get() = if (client.isConnected) client.roomScene!!.chat.buttonHeight else 0f

    override fun onReset() {
        client.finalData = null
        sync = MultiplayerSync(client)
    }

    // Ready once every player loaded it, as the room tells.
    internal override fun onLoaded() {
        RoomAPI.notifyBeatmapLoaded()
    }

    // The team's name in a team versus room.
    override fun playerName(): String =
        if (client.room?.isTeamVersus == true) client.player!!.team.toString() else super.playerName()

    override fun onStarted() {
        if (!canSkip && client.isConnected) {
            client.roomScene!!.chat.hide()
        }
    }

    override fun onStep(dt: Float) {
        sync.update(dt, context.timing.speedMultiplier, scoreProcessor, playerName, healthProcessor.isAlive)
    }

    override fun onBreakStart() = sync.showChat()

    // Ensures the chat is dismissed if it's still shown.
    override fun onBreakEnd() = sync.hideChat()

    override fun onBreakEnding() {
        client.roomScene?.chat?.hide()
    }

    override fun onSkipEnded() = sync.hideChat()

    // The room skips once every player asked to.
    override fun performSkipRequest() {
        if (!client.isConnected) {
            super.performSkipRequest()
            return
        }

        sync.requestSkip {
            SkinSounds.get("menuhit")?.play()
            hideSkipOverlay()
        }
    }

    // A second back press leaves the match, it's never paused.
    // A match goes on for the others: the play isn't paused, as no attempt of a match can be.
    internal override fun onDeactivated() = Unit

    internal override fun onBackPressed(): Boolean {
        if (sync.onBackPress()) {
            // Room being null can happen when the player disconnects from socket while playing
            sync.submitFinalScore(populateScore())

            logMultiplayer("Player left the match.")
            loader.quit()
        }
        return true
    }

    // A game over ends the match for the player, back to the room.
    internal override fun onGameOver(): Boolean {
        if (client.isConnected) {
            logMultiplayer("Player has lost, moving to room scene.")
        }
        sync.submitFinalScore(populateScore())
        loader.quit()
        return true
    }

    internal override fun showResults(replayPath: String?) {
        if (client.isConnected) {
            logMultiplayer("Match ended, moving to results scene.")
            client.roomScene!!.chat.show()

            val score = this.score
            OsuGame.scope.launch {
                runCatching { RoomAPI.submitFinalScore(score.toJson()) }
                    .onFailure { Logger.e("MultiplayerPlayer", "Failed to submit the final score", it) }
            }

            Toasts.show("Loading room statistics...")
        }
        super.showResults(replayPath)
    }

    // The match's results, beside its scores.
    override fun createResults(replayPath: String?): ResultsScene? = MultiplayerResultsScene(
        client, loader, score, loaded.beatmapInfo, OsuGame.music, replayPath, loaded.parsedBeatmap.md5, hasFailed
    )

    // Back to the room, or to the lobby once disconnected.
    internal override fun performExit() {
        dispose()

        OsuGame.music.stop()

        val roomScene = client.roomScene

        if (client.isConnected && roomScene != null) {
            PlayerLoader.returnToPreviousScene()

            if (Verktex.scene !== roomScene) {
                roomScene.show()
            }
        } else {
            PlayerLoader.replaceCurrentScene(LobbyScene())
        }
    }
}
