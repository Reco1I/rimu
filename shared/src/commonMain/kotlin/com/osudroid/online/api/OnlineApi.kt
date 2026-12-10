package com.osudroid.online.api

import com.osudroid.online.api.model.AttestationChallenge
import com.osudroid.online.api.model.Banner
import com.osudroid.online.api.model.LeaderboardEntry
import com.osudroid.online.api.model.LeaderboardRequest
import com.osudroid.online.api.model.LoginRequest
import com.osudroid.online.api.model.LoginResponse
import com.osudroid.online.api.model.ScoreDetails
import com.osudroid.online.api.model.ScoreDetailsRequest
import com.osudroid.online.api.model.SubmitRequest
import com.osudroid.online.api.model.SubmitResponse
import okio.Path

/**
 * Why a request of the game API failed.
 */
sealed interface OnlineError {

    /** What to show the player. */
    val message: String

    /** The server couldn't be reached, or answered with an HTTP error ([status], when it answered). */
    class Network(override val message: String, val status: Int? = null) : OnlineError

    /** The server didn't answer in time. */
    class Timeout(override val message: String = "Timed out waiting for a response") : OnlineError

    /** The server refused the request, with a [hint] of what to do next when it has one. */
    class Server(override val message: String, val hint: String?) : OnlineError

    /** The server's answer can't be read. */
    class InvalidResponse(override val message: String) : OnlineError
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
 * osu!droid's game API, see docs/online-api.md. Requests are made once: retrying is for whoever calls them.
 */
interface OnlineApi {

    suspend fun attestationChallenge(): ApiResult<AttestationChallenge>

    suspend fun login(request: LoginRequest): ApiResult<LoginResponse>

    /**
     * Submits a score with its [replay] and its [sign]ature.
     */
    suspend fun submitScore(request: SubmitRequest, sign: String, replay: Path): ApiResult<SubmitResponse>

    suspend fun leaderboard(request: LeaderboardRequest, sign: String): ApiResult<List<LeaderboardEntry>>

    suspend fun scoreDetails(request: ScoreDetailsRequest, sign: String): ApiResult<ScoreDetails>

    suspend fun banners(): ApiResult<List<Banner>>

    companion object {
        /**
         * The version of the game API the client speaks, sent with the login and each score.
         */
        const val GAME_VERSION = "69"
    }
}
