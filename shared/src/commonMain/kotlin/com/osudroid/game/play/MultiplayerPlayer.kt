package com.osudroid.game.play

import com.osudroid.ui.v2.results.MultiplayerResultsScene
import com.osudroid.ui.v2.results.ResultsScene

import com.osudroid.OsuGame
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayRequest
import com.osudroid.multiplayer.Multiplayer
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.ui.v2.SkinSounds
import com.osudroid.ui.v2.multi.LobbyScene
import com.osudroid.utils.async
import com.osudroid.utils.runSafe
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.ui.toast.Toasts

/**
 * A play in a multiplayer room, as osu!lazer's `MultiplayerPlayer`: it starts once every player loaded it, sends its
 * live score and its final one through its [MultiplayerSync], shows the room's chat in the breaks, asks the room to
 * skip, leaves on a second back press, goes on once its health ran out and shows the live leaderboard. Leaving it
 * goes back to the room, or to the lobby once disconnected.
 */
class MultiplayerPlayer(loader: PlayerLoader, loaded: LoadedPlay, request: PlayRequest) : Player(loader, loaded, request) {

    // What the attempt tells the room, made again as it starts.
    private var sync = MultiplayerSync()

    override val hasLiveLeaderboard: Boolean
        get() = true

    internal override val keepsPlayingOnFail: Boolean
        get() = true

    internal override val retriesOnFailCondition: Boolean
        get() = false

    // The chat's height is in window pixels.
    override val skipOverlayBottomPadding: Float
        get() = if (Multiplayer.isConnected) Multiplayer.roomScene!!.chat.buttonHeight else 0f

    // The room's setting.
    override fun isRemoveSliderLock() = Multiplayer.isRemoveSliderLock()

    override fun onReset() {
        Multiplayer.finalData = null
        sync = MultiplayerSync()
    }

    // Ready once every player loaded it, as the room tells.
    internal override fun onLoaded() {
        RoomAPI.notifyBeatmapLoaded()
    }

    // The team's name in a team versus room.
    override fun playerName(): String =
        if (Multiplayer.room?.isTeamVersus == true) Multiplayer.player!!.team.toString() else super.playerName()

    override fun onStarted() {
        if (!canSkip && Multiplayer.isConnected) {
            Multiplayer.roomScene!!.chat.hide()
        }
    }

    override fun onStep(dt: Float) {
        sync.update(dt, context.timing.speedMultiplier, stat)
    }

    override fun onBreakStart() = sync.showChat()

    // Ensures the chat is dismissed if it's still shown.
    override fun onBreakEnd() = sync.hideChat()

    override fun onBreakEnding() {
        Multiplayer.roomScene?.chat?.hide()
    }

    override fun onSkipEnded() = sync.hideChat()

    // The room skips once every player asked to.
    override fun performSkipRequest() {
        if (!Multiplayer.isConnected) {
            super.performSkipRequest()
            return
        }

        sync.requestSkip {
            SkinSounds.get("menuhit").play()
            hideSkipOverlay()
        }
    }

    // A second back press leaves the match, it's never paused.
    internal override fun onBackPressed(): Boolean {
        if (sync.onBackPress()) {
            // Room being null can happen when the player disconnects from socket while playing
            sync.submitFinalScore(stat)

            Multiplayer.log("Player left the match.")
            loader.quit()
        }
        return true
    }

    // A game over ends the match for the player, back to the room.
    internal override fun onGameOver(): Boolean {
        if (Multiplayer.isConnected) {
            Multiplayer.log("Player has lost, moving to room scene.")
        }
        sync.submitFinalScore(stat)
        loader.quit()
        return true
    }

    internal override fun showResults(replayPath: String?) {
        if (Multiplayer.isConnected) {
            Multiplayer.log("Match ended, moving to results scene.")
            Multiplayer.roomScene!!.chat.show()

            async { runSafe { RoomAPI.submitFinalScore(stat.toJson()) } }

            Toasts.show("Loading room statistics...")
        }
        super.showResults(replayPath)
    }

    // The match's results, beside its scores.
    override fun createResults(replayPath: String?): ResultsScene? = MultiplayerResultsScene(
        loader, stat, loaded.beatmapInfo, OsuGame.music, replayPath, loaded.parsedBeatmap.md5, hasFailed
    )

    // Back to the room, or to the lobby once disconnected.
    internal override fun performExit() {
        dispose()

        OsuGame.music.stop()

        val roomScene = Multiplayer.roomScene

        if (Multiplayer.isConnected && roomScene != null) {
            PlayerLoader.returnToPreviousScene()

            if (Verktex.scene !== roomScene) {
                roomScene.show()
            }
        } else {
            PlayerLoader.replaceCurrentScene(LobbyScene())
        }
    }
}
