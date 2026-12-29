package com.osudroid.online.api

import com.osudroid.online.NetworkJson
import com.osudroid.online.OnlineServer
import com.osudroid.online.api.exceptions.InvalidResponseException
import com.osudroid.online.api.exceptions.OnlineException
import com.osudroid.online.api.exceptions.RequestRefusedException
import com.osudroid.online.api.exceptions.ServerTimeoutException
import com.osudroid.online.api.exceptions.ServerUnreachableException
import com.osudroid.online.api.exceptions.UnauthorizedException
import com.osudroid.online.api.model.Banner
import com.osudroid.online.api.model.BannersResponse
import com.osudroid.online.api.model.Credentials
import com.osudroid.online.api.model.ErrorResponse
import com.osudroid.online.api.model.Leaderboard
import com.osudroid.online.api.model.LeaderboardSort
import com.osudroid.online.api.model.LoginResponse
import com.osudroid.online.api.model.OnlineProfile
import com.osudroid.online.api.model.OnlineScore
import com.osudroid.online.api.model.ScoreSubmission
import com.osudroid.online.api.model.SubmittedScore
import com.osudroid.online.httpClient
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CancellationException
import okio.Path

/**
 * The API of [server], see docs/online-api.md. Requests are made once: retrying is for whoever calls them. The ones
 * made as a player take the token of their session.
 *
 * Every request throws an [OnlineException] when it fails, and nothing else but the cancellation of its coroutine:
 * catch that one, as an uncaught failure ends as an error of the game.
 */
class OnlineApi(private val server: OnlineServer, private val client: HttpClient = httpClient) {

    //region Session

    suspend fun login(username: String, password: String): LoginResponse =
        request(HttpMethod.Post, "sessions") {
            contentType(ContentType.Application.Json)
            setBody(NetworkJson.encodeToString(Credentials(username, password)))
        }

    suspend fun logout(token: String) {
        send(HttpMethod.Delete, "sessions/current", token)
    }

    /**
     * The player of the session.
     */
    suspend fun profile(token: String): OnlineProfile = request(HttpMethod.Get, "users/me", token)

    //endregion

    //region Scores

    /**
     * Submits [score] with its [replay], which alone is the body: the server stores it as it comes, checking its digest.
     */
    suspend fun submitScore(token: String, score: ScoreSubmission, replay: Path): SubmittedScore =
        request(HttpMethod.Post, "scores", token) {
            val bytes = Platform.fileSystem.read(replay) { readByteString() }

            header("Rimu-Score", Base64.encode(NetworkJson.encodeToString(score).encodeToByteArray()))
            header("Content-Digest", "sha-256=:${bytes.sha256().base64()}:")
            contentType(ContentType.Application.OctetStream)
            setBody(bytes.toByteArray())
            timeout { requestTimeoutMillis = SUBMISSION_TIMEOUT_MILLIS }
        }

    /**
     * The leaderboard of the beatmap of [md5].
     */
    suspend fun leaderboard(token: String, md5: String, sort: LeaderboardSort): Leaderboard =
        request(HttpMethod.Get, "beatmaps/$md5/scores", token) { parameter("sort", sort.parameter) }

    suspend fun score(id: Long): OnlineScore = request(HttpMethod.Get, "scores/$id")

    //endregion

    suspend fun banners(): List<Banner> = request<BannersResponse>(HttpMethod.Get, "banners").banners

    //region Requests

    /**
     * Makes a request, see [send], and reads the JSON of its answer.
     */
    private suspend inline fun <reified T> request(
        method: HttpMethod,
        path: String,
        token: String? = null,
        noinline configure: HttpRequestBuilder.() -> Unit = {},
    ): T {
        val answer = send(method, path, token, configure)

        // What a SerializationException is too.
        return try {
            NetworkJson.decodeFromString<T>(answer)
        } catch (e: IllegalArgumentException) {
            Logger.e(TAG, "${method.value} $path answered something unreadable", e)
            throw InvalidResponseException("Invalid server response", e)
        }
    }

    /**
     * Makes a request to the API's [path], as the player of [token] if there's one, and returns the text of its answer.
     */
    private suspend fun send(method: HttpMethod, path: String, token: String? = null, configure: HttpRequestBuilder.() -> Unit = {}): String {
        if (!server.isAvailable) {
            throw RequestRefusedException("This version of the game has no server")
        }

        try {
            return client.request(server.api + path) {
                this.method = method
                token?.let { bearerAuth(it) }
                configure()
            }.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw e.toOnlineException().also { Logger.w(TAG, "${method.value} $path failed: ${it.message} ($e)") }
        }
    }

    private suspend fun Exception.toOnlineException() = when (this) {
        is ResponseException -> readRefusal()
        is HttpRequestTimeoutException -> ServerTimeoutException(this)
        else -> ServerUnreachableException("Cannot connect to server", cause = this)
    }

    // An unsuccessful answer without the API's JSON isn't the server's own, e.g. its host's while it's down.
    private suspend fun ResponseException.readRefusal(): OnlineException = try {
        val error = NetworkJson.decodeFromString<ErrorResponse>(response.bodyAsText()).error

        when (error.code) {
            UnauthorizedException.CODE -> UnauthorizedException(error.message, this)
            else -> RequestRefusedException(error.message, error.code, this)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        ServerUnreachableException("The server answered ${response.status.value}", response.status.value, this)
    }

    //endregion

    private companion object {
        const val TAG = "OnlineApi"

        /**
         * How long a score's submission waits for its answer: it's sent once, so a stalled one has to end.
         */
        const val SUBMISSION_TIMEOUT_MILLIS = 60_000L
    }
}
