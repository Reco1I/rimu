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
 */
sealed interface OnlineError {

    /** What to show the player. */
    val message: String

    /** The server couldn't be reached, or answered an HTTP error of its host ([status]) rather than of its own. */
    class Network(override val message: String, val status: Int? = null) : OnlineError

    /** The server didn't answer in time. */
    class Timeout(override val message: String = "Timed out waiting for a response") : OnlineError

    /** The request was refused, by the server with a [code] or by the game itself before sending it. */
    class Refused(override val message: String, val code: String? = null) : OnlineError

    /** The server's answer can't be read. */
    class InvalidResponse(override val message: String) : OnlineError

    /** Whether the session isn't valid anymore, so the player has to log in again. */
    val isUnauthorized get() = (this as? Refused)?.code == "unauthorized"
}

/**
 * A request's result: its value, or why it failed.
 */
sealed interface ApiResult<out T> {

    class Success<out T>(val value: T) : ApiResult<T>

    class Failure(val error: OnlineError) : ApiResult<Nothing>

    fun getOrNull(): T? = (this as? Success)?.value

    fun errorOrNull(): OnlineError? = (this as? Failure)?.error
}

/**
 * The server's API, see docs/online-api.md. Requests are made once: retrying is for whoever calls them. The ones made
 * as a player take the token of their session.
 */
interface OnlineApi {

    suspend fun login(username: String, password: String): ApiResult<LoginResponse>

    suspend fun logout(token: String): ApiResult<Unit>

    /**
     * The player of the session.
     */
    suspend fun profile(token: String): ApiResult<OnlineProfile>

    suspend fun submitScore(token: String, score: ScoreSubmission, replay: Path): ApiResult<SubmittedScore>

    /**
     * The leaderboard of the beatmap of [md5].
     */
    suspend fun leaderboard(token: String, md5: String, sort: LeaderboardSort): ApiResult<Leaderboard>

    suspend fun score(id: Long): ApiResult<OnlineScore>

    suspend fun banners(): ApiResult<List<Banner>>
}
