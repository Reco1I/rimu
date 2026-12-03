package com.osudroid.ui.scenes.results

import com.osudroid.multiplayer.MultiplayerClient

import com.osudroid.audio.MusicService
import com.osudroid.data.BeatmapInfo
import com.osudroid.game.play.PlayerLoader
import com.osudroid.multiplayer.isTeamStatistic
import com.osudroid.scoring.ScoreInfo
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.SkinSounds
import com.osudroid.ui.scenes.multi.LobbyScene
import com.osudroid.utils.updateThread
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.settings.Settings

/**
 * The results of a match, as osu!lazer's multiplayer results: the player's score beside the match's scores once
 * they arrive ([updateLeaderboard]), any of which can be shown. The score is saved, unless the player failed or the
 * match is in teams, and only submitted as the settings allow. Back leaves for the room, or the lobby once
 * disconnected.
 *
 * @param loader The match's play, which knows the results shown.
 * @param hasFailed Whether the player failed and kept playing: the score isn't saved.
 */
class MultiplayerResultsScene(
    private val client: MultiplayerClient,
    private val loader: PlayerLoader,
    score: ScoreInfo,
    beatmapInfo: BeatmapInfo,
    music: MusicService?,
    replayPath: String?,
    mapMD5: String?,
    private val hasFailed: Boolean,
) : ResultsScene(
    score = score,
    beatmapInfo = beatmapInfo,
    isFreshPlay = beatmapInfo.md5 == mapMD5,
    showStatistics = Settings[OsuSettings.DisplayScoreStatistics] && context(client) { !score.isTeamStatistic() },
    replayPath = replayPath,
    mapMD5 = mapMD5,
    beatmapToReplay = null,
    music = music,
) {

    override val heroWidth: Dimension
        get() = 260f.dip

    override val bottomInset: Float
        get() = if (client.isConnected) client.roomScene?.chat?.buttonHeight ?: 0f else 0f


    init {
        // The match's scores may have arrived already, as another of them is shown.
        showMatchScores()

        if (beatmapInfo.md5 == mapMD5) {
            SkinSounds["applause"]?.play()

            if (client.room?.isTeamVersus != true && !hasFailed) {
                saveAndSubmit(
                    beatmapInfo,
                    canSubmit = Settings[OsuSettings.SubmitScoreOnMultiplayer],
                    isRemoveSliderLock = client.isRemoveSliderLock()
                )
            }
        }
    }

    /**
     * Shows the scores of the match once they arrive, see [MultiplayerClient.finalData].
     */
    fun updateLeaderboard() {
        updateThread { showMatchScores() }
    }

    private fun showMatchScores() {
        val stats = client.finalData ?: return

        showLeaderboard(ResultsLeaderboard(stats, score) { selected -> showStatistic(selected) })
    }

    // Shows another score of the match in place of this one.
    private fun showStatistic(selected: ScoreInfo) {
        val scene = MultiplayerResultsScene(client, loader, selected, beatmapInfo, music, null, null, hasFailed)
        loader.resultsScene = scene

        Verktex.withTreeLock {
            if (Verktex.scene === this) {
                Verktex.popScene()
                Verktex.pushScene(scene)
            }
        }
    }

    override fun back() {
        client.finalData = null

        // Preventing NPEs when player gets disconnected while playing
        if (!client.isConnected) {
            leaveAndRun { Verktex.pushScene(LobbyScene()) }
            return
        }

        leaveAndRun {
            if (Verktex.scene !== client.roomScene) {
                client.roomScene!!.show()
            }
        }
    }
}
