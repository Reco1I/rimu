package com.osudroid.online

import com.osudroid.data.BeatmapInfo
import com.osudroid.online.api.ApiResult
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.OnlineError
import com.osudroid.online.api.SignPayloads
import com.osudroid.online.api.model.ScoreLine
import com.osudroid.online.api.model.SubmitRequest
import com.osudroid.online.api.model.SubmitResponse
import com.osudroid.online.format.LineFormat
import com.osudroid.scoring.ScoreInfo
import com.osudroid.utils.sha256Checksum
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import okio.Path.Companion.toPath

/**
 * Submits scores with their replays, each once: a submission that failed isn't sent again by itself, since the server
 * may have stored it (see `submit.php` in docs/online-api.md). The player's profile follows the answer.
 */
class ScoreSubmitter(private val session: OnlineSession, private val api: () -> OnlineApi) {

    suspend fun submit(beatmap: BeatmapInfo, score: ScoreInfo, replayPath: String): ApiResult<SubmitResponse> {
        if (!score.isValid) {
            Logger.e(TAG, "The score was changed outside of its processor, it isn't submitted")
            return ApiResult.Failure(OnlineError.Server("Invalid record data", null))
        }

        val replay = replayPath.toPath()
        if (!Platform.fileSystem.exists(replay)) {
            return ApiResult.Failure(OnlineError.Server("Replay file not found", null))
        }

        val logged = session.authorized() ?: return ApiResult.Failure(OnlineError.Server("Not logged in", null))

        val request = SubmitRequest(
            userID = logged.userId,
            ssid = logged.sessionId,
            filename = beatmap.fullBeatmapName.trim(),
            hash = beatmap.md5,
            data = LineFormat.encodeToString(ScoreLine.serializer(), score.toScoreLine()),
            version = OnlineApi.GAME_VERSION,
            cs = beatmap.circleSize,
            ar = beatmap.approachRate,
            od = beatmap.overallDifficulty,
            hp = beatmap.hpDrainRate,
            replayFileChecksum = sha256Checksum(replayPath),
        )

        val result = api().submitScore(request, logged.sign(SignPayloads.submit(request)), replay)
        result.getOrNull()?.let(session::updateProfile)
        return result
    }

    private companion object {
        const val TAG = "ScoreSubmitter"
    }
}
