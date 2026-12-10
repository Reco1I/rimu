package com.osudroid.online.model

import com.osudroid.utils.*
import kotlinx.serialization.json.JsonArray
import com.osudroid.online.api.model.LeaderboardEntry

import com.osudroid.data.*

/**
 * A score of a beatmap's leaderboard, as song select lists it.
 *
 * @param accuracy From 0 to 1.
 */
data class BeatmapScoreModel(
    val scoreId: Long,
    val rank: Int,
    val mark: String = "",
    val playerName: String,
    val mods: JsonArray,
    val score: Long,
    val pp: Float,
    val maxCombo: Int,
    val accuracy: Float,
    val avatarUrl: String? = null,
)

/**
 * A score of a beatmap's global leaderboard, at its [position] in the list from 1. The player's own best score
 * outside the scores listed has its rank on the beatmap instead.
 */
fun LeaderboardEntry.toModel(position: Int) = BeatmapScoreModel(
    scoreId = scoreId,
    rank = beatmapRank ?: position,
    mark = mark,
    playerName = username,
    mods = runCatching { LenientJson.parseToJsonElement(mods) as JsonArray }.getOrDefault(JsonArray(emptyList())),
    score = score,
    pp = pp,
    maxCombo = combo,
    accuracy = accuracy,
    avatarUrl = avatarUrl.takeIf { it.isNotBlank() },
)

fun BeatmapScore(info: StoredScore): BeatmapScoreModel {
    return BeatmapScoreModel(
        scoreId = info.id,
        rank = 0,
        mark = info.mark,
        playerName = info.playerName,
        mods = LenientJson.parseToJsonElement(info.mods) as JsonArray,
        score = info.score,
        pp = 0f,
        maxCombo = info.maxCombo,
        accuracy = info.accuracy
    )
}
