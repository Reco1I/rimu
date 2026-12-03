package com.osudroid.ui.scenes.results

import com.osudroid.audio.MusicService
import com.osudroid.data.BeatmapInfo
import com.osudroid.game.play.PlayerLoader
import com.osudroid.scoring.ScoreInfo
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.container.LinearContainer

/**
 * The results of a replay's score, as osu!lazer's results of a score opened: shown once a replay watched ends, from
 * the song select's leaderboard and for a replay opened. Nothing is saved, and the replay, when there's one, can be
 * watched (again).
 *
 * @param loader The play watching the replay; a new one for results shown outside a play.
 * @param beatmapInfo The beatmap of the replay.
 * @param replayPath The replay, which [watch] plays, null for a score without one.
 */
class ReplayResultsScene(
    private val loader: PlayerLoader,
    score: ScoreInfo,
    beatmapInfo: BeatmapInfo,
    music: MusicService?,
    replayPath: String?,
) : ResultsScene(
    score = score,
    beatmapInfo = beatmapInfo,
    isFreshPlay = false,
    showStatistics = Settings[OsuSettings.DisplayScoreStatistics],
    replayPath = replayPath,
    mapMD5 = null,
    beatmapToReplay = beatmapInfo,
    music = music,
) {

    override fun LinearContainer.actionButton() {
        if (replayPath != null) {
            watchReplayButton(::watch)
        }
    }

    /**
     * Watches the replay.
     */
    fun watch() {
        val path = replayPath ?: return
        stopMusic()
        leaveAndRun { loader.watchReplay(beatmapInfo, path, score.mods, score) }
    }

    override fun back() {
        replayMusic()
        leaveAndRun {}
    }
}
