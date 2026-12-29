package com.osudroid.online.api

import com.osudroid.online.api.model.Banner
import com.osudroid.online.api.model.Leaderboard
import com.osudroid.online.api.model.LeaderboardSort
import com.osudroid.online.api.model.LoginResponse
import com.osudroid.online.api.model.OnlineProfile
import com.osudroid.online.api.model.OnlineScore
import com.osudroid.online.api.model.ScoreSubmission
import com.osudroid.online.api.model.SubmittedScore
import okio.Path

/**
 * Why a request to the server failed.
 *
 * @param message What to show the player.
 */
sealed class OnlineException(override val message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** The server couldn't be reached, or answered an HTTP error of its host ([status]) rather than of its own. */
    class Network(message: String, val status: Int? = null, cause: Throwable? = null) : OnlineException(message, cause)

    /** The server didn't answer in time. */
    class Timeout(cause: Throwable? = null) : OnlineException("Timed out waiting for a response", cause)

    /** The request was refused, by the server with a [code] or by the game itself before sending it. */
    class Refused(message: String, val code: String? = null, cause: Throwable? = null) : OnlineException(message, cause)

    /** The server's answer can't be read. */
    class InvalidResponse(message: String, cause: Throwable? = null) : OnlineException(message, cause)

    /** Whether the session isn't valid anymore, so the player has to log in again. */
    val isUnauthorized get() = (this as? Refused)?.code == "unauthorized"
}

/**
 * The server's API, see docs/online-api.md. Requests are made once: retrying is for whoever calls them. The ones made
 * as a player take the token of their session.
 *
 * Every request throws an [OnlineException] when it fails, and nothing else but the cancellation of its coroutine:
 * catch that one, as an uncaught failure ends as an error of the game.
 */
interface OnlineApi {

    suspend fun login(username: String, password: String): LoginResponse

    suspend fun logout(token: String)

    /**
     * The player of the session.
     */
    suspend fun profile(token: String): OnlineProfile

    suspend fun submitScore(token: String, score: ScoreSubmission, replay: Path): SubmittedScore

    /**
     * The leaderboard of the beatmap of [md5].
     */
    suspend fun leaderboard(token: String, md5: String, sort: LeaderboardSort): Leaderboard

    suspend fun score(id: Long): OnlineScore

    suspend fun banners(): List<Banner>
}
