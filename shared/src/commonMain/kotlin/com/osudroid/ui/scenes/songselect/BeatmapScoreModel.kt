package com.osudroid.ui.scenes.songselect

import com.osudroid.utils.*
import kotlinx.serialization.json.JsonArray
import com.osudroid.online.api.model.Leaderboard
import com.osudroid.online.api.model.OnlineScore

import com.osudroid.data.*

/**
 * A score of a beatmap's leaderboard, as song select lists it.
 *
 * @param accuracy From 0 to 1.
 * @param pp Null when it isn't known: the server hasn't calculated it yet, or the score is a local one.
 */
data class BeatmapScoreModel(
    val scoreId: Long,
    val rank: Int,
    val mark: String = "",
    val playerName: String,
    val mods: JsonArray,
    val score: Long,
    val pp: Float?,
    val maxCombo: Int,
    val accuracy: Float,
    val avatarUrl: String? = null,
)

/**
 * The scores song select lists of a global leaderboard: the best ones, then the player's own when it's further down.
 */
fun Leaderboard.toModels(): List<BeatmapScoreModel> {
    val own = own?.takeIf { own -> scores.none { it.id == own.id } }
    return (scores + listOfNotNull(own)).map { it.toModel() }
}

private fun OnlineScore.toModel() = BeatmapScoreModel(
    scoreId = id,
    rank = position ?: 0,
    mark = mark,
    playerName = user.username,
    mods = mods,
    score = score,
    pp = pp,
    maxCombo = maxCombo,
    accuracy = accuracy,
    avatarUrl = user.avatarUrl,
)

fun BeatmapScore(info: StoredScore): BeatmapScoreModel {
    return BeatmapScoreModel(
        scoreId = info.id,
        rank = 0,
        mark = info.mark,
        playerName = info.playerName,
        mods = LenientJson.parseToJsonElement(info.mods) as JsonArray,
        score = info.score,
        pp = null,
        maxCombo = info.maxCombo,
        accuracy = info.accuracy
    )
}
