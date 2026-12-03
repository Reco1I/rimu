package com.osudroid.ui.scenes.results

import com.osudroid.audio.MusicService
import com.osudroid.data.BeatmapInfo
import com.osudroid.game.play.PlayerLoader
import com.osudroid.scoring.ScoreInfo
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.SkinSounds
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.container.LinearContainer

/**
 * The results of a play, as osu!lazer's `SoloResultsScreen`: the score just played is saved and submitted, with
 * applause, and it can be played again.
 *
 * @param loader The play, which retrying plays again.
 * @param mapMD5 The hash of the beatmap played: the score is only saved and submitted when it's [beatmapInfo]'s.
 */
class SoloResultsScene(
    private val loader: PlayerLoader,
    score: ScoreInfo,
    beatmapInfo: BeatmapInfo,
    music: MusicService?,
    replayPath: String?,
    mapMD5: String?,
) : ResultsScene(
    score = score,
    beatmapInfo = beatmapInfo,
    isFreshPlay = beatmapInfo.md5 == mapMD5,
    showStatistics = Settings[OsuSettings.DisplayScoreStatistics],
    replayPath = replayPath,
    mapMD5 = mapMD5,
    beatmapToReplay = null,
    music = music,
) {

    init {
        if (beatmapInfo.md5 == mapMD5) {
            SkinSounds["applause"]?.play()
            saveAndSubmit(beatmapInfo, canSubmit = true, isRemoveSliderLock = Settings[OsuSettings.RemoveSliderLock])
        }
    }

    override fun LinearContainer.actionButton() {
        retryButton {
            stopMusic()
            leaveAndRun { loader.retry() }
        }
    }

    override fun back() {
        replayMusic()
        leaveAndRun {}
    }
}
