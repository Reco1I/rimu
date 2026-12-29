package com.osudroid.online.api.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray

// The JSON the server's API takes and answers, see docs/online-api.md.

/**
 * How a beatmap's leaderboard is ranked, by its [parameter] in the API.
 */
enum class LeaderboardSort(val parameter: String) {
    Score("score"),
    Pp("pp"),
}

@Serializable
class Credentials(val username: String, val password: String)

/**
 * A login: the [token] its requests are made with, and the player.
 */
@Serializable
class LoginResponse(val token: String, val user: OnlineProfile)

/**
 * A player with their statistics.
 *
 * @param accuracy From 0 to 1.
 */
@Serializable
data class OnlineProfile(
    val id: Long,
    val username: String,
    val avatarUrl: String?,
    val rank: Long,
    val pp: Float,
    val rankedScore: Long,
    val accuracy: Float,
)

/**
 * The player of a score.
 */
@Serializable
class ScoreUser(val id: Long, val username: String, val avatarUrl: String? = null)

/**
 * @param great The 300s, the gekis among them.
 * @param ok The 100s, the katus among them.
 */
@Serializable
class ScoreHits(val great: Int, val ok: Int, val meh: Int, val miss: Int, val geki: Int, val katu: Int)

/**
 * The parts of the sliders hit, -1 when unknown.
 */
@Serializable
class ScoreSliderHits(val heads: Int, val ticks: Int, val repeats: Int, val ends: Int)

/**
 * A score of the server.
 *
 * @param position Its position in the leaderboard it was listed by, from 1.
 * @param score The score with the mods' multiplier.
 * @param accuracy From 0 to 1.
 * @param pp Null until the server calculates it.
 * @param playedAt When it was set, in milliseconds since the epoch.
 */
@Serializable
class OnlineScore(
    val id: Long,
    val position: Int? = null,
    val user: ScoreUser,
    val mods: JsonArray,
    val score: Long,
    val maxCombo: Int,
    val mark: String,
    val hits: ScoreHits,
    val sliderHits: ScoreSliderHits,
    val accuracy: Float,
    val pp: Float? = null,
    val playedAt: Long,
)

/**
 * A beatmap's best scores, one per player, and the player's [own], which may be further down than the ones listed.
 */
@Serializable
class Leaderboard(val scores: List<OnlineScore>, val own: OnlineScore? = null)

/**
 * A score to submit.
 *
 * @param rawScore The score before the mods' multiplier, which the server applies.
 */
@Serializable
class ScoreSubmission(
    val beatmap: Beatmap,
    val mods: JsonArray,
    val rawScore: Long,
    val maxCombo: Int,
    val hits: ScoreHits,
    val sliderHits: ScoreSliderHits,
    val playedAt: Long,
) {
    /**
     * @param od The overall difficulty, for the beatmaps the server doesn't know.
     */
    @Serializable
    class Beatmap(val md5: String, val name: String, val od: Float)
}

/**
 * A submitted score, its rank on the beatmap and the player's statistics after it.
 */
@Serializable
class SubmittedScore(val score: OnlineScore, val beatmapRank: Int, val user: OnlineProfile)

/**
 * A banner of the main menu.
 */
@Serializable
class Banner(val url: String, val imageUrl: String)

@Serializable
class BannersResponse(val banners: List<Banner>)

/**
 * Why the server refused a request.
 */
@Serializable
class ErrorResponse(val error: Error) {
    @Serializable
    class Error(val code: String, val message: String)
}
