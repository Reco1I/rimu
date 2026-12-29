package com.osudroid.online.api

import com.osudroid.online.api.exceptions.InvalidResponseException
import com.osudroid.online.api.exceptions.OnlineException
import com.osudroid.online.api.exceptions.RequestRefusedException
import com.osudroid.online.api.exceptions.ServerTimeoutException
import com.osudroid.online.api.exceptions.ServerUnreachableException
import com.osudroid.online.api.exceptions.UnauthorizedException
import com.osudroid.online.NetworkJson
import com.osudroid.online.OnlineServer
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
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import okio.Path

private const val TAG = "HttpOnlineApi"

/**
 * The API of [server] over HTTP.
 */
class HttpOnlineApi(private val server: OnlineServer, private val client: HttpClient = httpClient) : OnlineApi {

    override suspend fun login(username: String, password: String) = request("login") {
        client.post(server.api + "sessions") {
            contentType(ContentType.Application.Json)
            setBody(NetworkJson.encodeToString(Credentials(username, password)))
        }.decode<LoginResponse>()
    }

    override suspend fun logout(token: String) = request("logout") {
        client.delete(server.api + "sessions/current") { bearerAuth(token) }
        Unit
    }

    override suspend fun profile(token: String) = request("profile") {
        client.get(server.api + "users/me") { bearerAuth(token) }.decode<OnlineProfile>()
    }

    override suspend fun submitScore(token: String, score: ScoreSubmission, replay: Path) = request("score submission") {
        val bytes = Platform.fileSystem.read(replay) { readByteString() }

        // The replay alone is the body, which the server stores as it comes, checking its digest.
        client.post(server.api + "scores") {
            bearerAuth(token)
            header("Rimu-Score", Base64.encode(NetworkJson.encodeToString(score).encodeToByteArray()))
            header("Content-Digest", "sha-256=:${bytes.sha256().base64()}:")
            contentType(ContentType.Application.OctetStream)
            setBody(bytes.toByteArray())
            timeout { requestTimeoutMillis = SUBMISSION_TIMEOUT_MILLIS }
        }.decode<SubmittedScore>()
    }

    override suspend fun leaderboard(token: String, md5: String, sort: LeaderboardSort) = request("leaderboard") {
        client.get(server.api + "beatmaps/$md5/scores") {
            bearerAuth(token)
            parameter("sort", sort.parameter)
        }.decode<Leaderboard>()
    }

    override suspend fun score(id: Long) = request("score") {
        client.get(server.api + "scores/$id").decode<OnlineScore>()
    }

    override suspend fun banners() = request("banners") {
        client.get(server.api + "banners").decode<BannersResponse>().banners
    }

    private suspend inline fun <reified T> HttpResponse.decode(): T = NetworkJson.decodeFromString<T>(bodyAsText())

    /**
     * Runs the request [name], its failures thrown as [OnlineException]s.
     */
    private suspend fun <T> request(name: String, block: suspend () -> T): T {
        if (!server.isAvailable) {
            throw RequestRefusedException("This version of the game has no server")
        }

        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpRequestTimeoutException) {
            Logger.w(TAG, "$name timed out")
            throw ServerTimeoutException(e)
        } catch (e: ConnectTimeoutException) {
            throw ServerUnreachableException("Cannot connect to server", cause = e)
        } catch (e: ResponseException) {
            throw readError(e).also { Logger.w(TAG, "$name answered ${e.response.status}: ${it.message}") }
        } catch (e: SerializationException) {
            Logger.e(TAG, "$name answered something unreadable", e)
            throw InvalidResponseException("Invalid server response", e)
        } catch (e: Exception) {
            Logger.e(TAG, "$name failed", e)
            throw ServerUnreachableException("Cannot connect to server", cause = e)
        }
    }

    // An unsuccessful answer without the API's JSON isn't the server's own, e.g. its host's while it's down.
    private suspend fun readError(e: ResponseException): OnlineException = try {
        val error = e.response.decode<ErrorResponse>().error
        when (error.code) {
            UnauthorizedException.CODE -> UnauthorizedException(error.message, e)
            else -> RequestRefusedException(error.message, error.code, e)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        ServerUnreachableException("The server answered ${e.response.status.value}", e.response.status.value, e)
    }

    companion object {
        /**
         * How long a score's submission waits for its answer: it's sent once, so a stalled one has to end.
         */
        const val SUBMISSION_TIMEOUT_MILLIS = 60_000L
    }
}
