package com.osudroid.online

import com.osudroid.data.BeatmapInfo
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.exceptions.OnlineException
import com.osudroid.online.api.exceptions.RequestRefusedException
import com.osudroid.online.api.model.SubmittedScore
import com.osudroid.scoring.ScoreInfo
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import okio.Path.Companion.toPath

/**
 * Submits scores with their replays, each once: a submission that failed isn't sent again by itself. The player's
 * profile follows the answer.
 */
class ScoreSubmitter(private val session: OnlineSession, private val api: () -> OnlineApi) {

    /**
     * @throws OnlineException If the score isn't submitted.
     */
    suspend fun submit(beatmap: BeatmapInfo, score: ScoreInfo, replayPath: String): SubmittedScore {
        if (!score.isValid) {
            Logger.e(TAG, "The score was changed outside of its processor, it isn't submitted")
            throw RequestRefusedException("Invalid record data")
        }

        val replay = replayPath.toPath()
        if (!Platform.fileSystem.exists(replay)) {
            throw RequestRefusedException("Replay file not found")
        }

        val submission = score.toSubmission(beatmap.md5, beatmap.fullBeatmapName.trim(), beatmap.overallDifficulty)
        val submitted = session.request { token -> api().submitScore(token, submission, replay) }
        session.updateProfile(submitted.user)
        return submitted
    }

    private companion object {
        const val TAG = "ScoreSubmitter"
    }
}
