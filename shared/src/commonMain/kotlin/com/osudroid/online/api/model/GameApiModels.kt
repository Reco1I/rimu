package com.osudroid.online.api.model

import com.osudroid.online.format.LineRest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The game API's requests and responses, as docs/online-api.md describes them. Responses are records of the line format
// (their properties in the order the server writes them); requests are form fields (in the order they're sent).

/**
 * How a beatmap's leaderboard is ranked.
 */
@Serializable
enum class LeaderboardType {
    @SerialName("pp") Pp,
    @SerialName("score") Score,
}

//region Requests

@Serializable
class LoginRequest(
    val username: String,
    val password: String,
    val version: String,
    val deviceManufacturer: String,
    val deviceModel: String,
    val androidSdk: Int,
    val keygenMs: Long? = null,
    val attestationAttempt: Int,
    val attestationChain: String? = null,
    val attestationToken: String? = null,
    val attestationError: String? = null,
    val sessionPublicKey: String? = null,
)

/**
 * A score's submission, but its signature and replay file, which are added to the form after it.
 */
@Serializable
class SubmitRequest(
    val userID: Long,
    val ssid: String,
    val filename: String,
    val hash: String,
    val data: String,
    val version: String,
    val cs: Float,
    val ar: Float,
    val od: Float,
    val hp: Float,
    val replayFileChecksum: String,
)

@Serializable
class LeaderboardRequest(
    val hash: String,
    val uid: Long,
    val ssid: String,
    val type: LeaderboardType,
)

@Serializable
class ScoreDetailsRequest(
    val playID: Long,
    val uid: Long,
    val ssid: String,
    val type: LeaderboardType,
)

//endregion

//region Responses

@Serializable
class AttestationChallenge(val challenge: String, val token: String)

/**
 * A successful login: the player and their session.
 */
@Serializable
class LoginResponse(
    val userId: Long,
    val sessionId: String,
    val rank: Long,
    val score: Long,
    val pp: Float,
    val accuracy: Float,
    val username: String,
    val avatarUrl: String? = null,
)

/**
 * A submitted score: the player's statistics after it, and its rank on the beatmap.
 */
@Serializable
class SubmitResponse(
    val rank: Long,
    val score: Long,
    val accuracy: Float,
    val beatmapRank: Int,
    val pp: Float,
)

/**
 * A score of a beatmap's leaderboard. [beatmapRank] is only given for the player's own best when it's outside the scores
 * listed; the others' rank is their position.
 */
@Serializable
class LeaderboardEntry(
    val scoreId: Long,
    val username: String,
    val score: Long,
    val pp: Float,
    val combo: Int,
    val mark: String,
    val mods: String,
    val accuracy: Float,
    val avatarUrl: String,
    val beatmapRank: Int? = null,
)

/**
 * A score's statistics. Older scores don't have the fields from [time] on.
 */
@Serializable
class ScoreDetails(
    val mods: String,
    val score: Long,
    val maxCombo: Int,
    val mark: String,
    val geki: Int,
    val perfect: Int,
    val katu: Int,
    val good: Int,
    val bad: Int,
    val misses: Int,
    val hasReplay: Boolean,
    val time: Long = 0,
    val sliderHeadHits: Int = -1,
    val sliderTickHits: Int = -1,
    val sliderRepeatHits: Int = -1,
    val sliderEndHits: Int = -1,
)

/**
 * A banner of the main menu.
 */
@Serializable
class Banner(
    @SerialName("Url") val url: String,
    @SerialName("ImageLink") val imageLink: String,
)

//endregion

/**
 * A submission's `data`: the score, as a record of the line format.
 */
@Serializable
class ScoreLine(
    val mods: String,
    val score: Long,
    val maxCombo: Int,
    val mark: String,
    val geki: Int,
    val perfect: Int,
    val katu: Int,
    val good: Int,
    val bad: Int,
    val misses: Int,
    val sliderHeadHits: Int,
    val sliderTickHits: Int,
    val sliderRepeatHits: Int,
    val sliderEndHits: Int,
    val accuracy: Float,
    val time: Long,
    val isPerfect: Boolean,
    @LineRest val playerName: String,
)
