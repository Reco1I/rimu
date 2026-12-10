package com.osudroid.online.api

import com.osudroid.online.NetworkJson
import com.osudroid.online.OnlineServer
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
import com.osudroid.online.format.FormFormat
import com.osudroid.online.format.LineResponseFormat
import com.osudroid.online.format.ResponseFormat
import com.osudroid.online.format.ServerResponse
import com.osudroid.online.httpClient
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.parameters
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import okio.Path

private const val TAG = "HttpOnlineApi"

/**
 * The game API over HTTP: requests posted as forms (see [FormFormat]) to [server] and their answers read with [format].
 */
class HttpOnlineApi(
    private val server: OnlineServer,
    private val client: HttpClient = httpClient,
    private val format: ResponseFormat = LineResponseFormat,
) : OnlineApi {

    override suspend fun attestationChallenge(): ApiResult<AttestationChallenge> {
        // Asked a second time when the server is briefly unavailable.
        var result: ApiResult<AttestationChallenge> = ApiResult.Failure(OnlineError.Network("Cannot obtain attestation challenge"))
        repeat(2) {
            result = request("attestation_challenge.php") {
                NetworkJson.decodeFromString(AttestationChallenge.serializer(), client.get(server.api + "attestation_challenge.php").bodyAsText())
            }
            val error = result.errorOrNull() as? OnlineError.Network
            if (error?.status == null || (error.status != 429 && error.status !in 500..599)) return result
        }
        return result
    }

    override suspend fun login(request: LoginRequest) =
        post("login.php", FormFormat.encode(request), LoginResponse.serializer())

    override suspend fun submitScore(request: SubmitRequest, sign: String, replay: Path) = request("submit.php") {
        val fields = FormFormat.encode(request) + ("sign" to sign)
        val bytes = Platform.fileSystem.read(replay) { readByteArray() }

        val response = client.submitFormWithBinaryData(server.api + "submit.php", formData {
            fields.forEach { (name, value) -> append(name, value) }
            append("replayFile", bytes, Headers.build {
                append(HttpHeaders.ContentType, "application/octet-stream")
                append(HttpHeaders.ContentDisposition, "filename=\"${replay.name}\"")
            })
        }) {
            timeout { requestTimeoutMillis = SUBMISSION_TIMEOUT_MILLIS }
        }
        decode(response, SubmitResponse.serializer())
    }.flatten()

    override suspend fun leaderboard(request: LeaderboardRequest, sign: String) =
        post("getrank.php", FormFormat.encode(request) + ("sign" to sign), ListSerializer(LeaderboardEntry.serializer()))

    override suspend fun scoreDetails(request: ScoreDetailsRequest, sign: String) =
        post("gettop.php", FormFormat.encode(request) + ("sign" to sign), ScoreDetails.serializer())

    override suspend fun banners() = request("game/banner.php") {
        NetworkJson.decodeFromString(ListSerializer(Banner.serializer()), client.get(server.api + "game/banner.php").bodyAsText())
    }

    private suspend fun <T> post(endpoint: String, fields: List<Pair<String, String>>, deserializer: DeserializationStrategy<T>) =
        request(endpoint) {
            decode(client.submitForm(server.api + endpoint, parameters { fields.forEach { (name, value) -> append(name, value) } }), deserializer)
        }.flatten()

    private suspend fun <T> decode(response: HttpResponse, deserializer: DeserializationStrategy<T>): ApiResult<T> =
        when (val answer = format.decode(deserializer, response.bodyAsText())) {
            is ServerResponse.Success -> ApiResult.Success(answer.value)
            is ServerResponse.Failure -> ApiResult.Failure(OnlineError.Server(answer.message, answer.hint))
        }

    /**
     * Runs a request to [endpoint], turning its exceptions into failures.
     */
    private suspend fun <T> request(endpoint: String, block: suspend () -> T): ApiResult<T> = try {
        ApiResult.Success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpRequestTimeoutException) {
        Logger.w(TAG, "$endpoint timed out")
        ApiResult.Failure(OnlineError.Timeout())
    } catch (e: ConnectTimeoutException) {
        ApiResult.Failure(OnlineError.Network("Cannot connect to server"))
    } catch (e: ResponseException) {
        Logger.w(TAG, "$endpoint answered ${e.response.status}")
        ApiResult.Failure(OnlineError.Network("The server answered ${e.response.status.value}", e.response.status.value))
    } catch (e: SerializationException) {
        Logger.e(TAG, "$endpoint answered something unreadable", e)
        ApiResult.Failure(OnlineError.InvalidResponse("Invalid server response"))
    } catch (e: Exception) {
        Logger.e(TAG, "$endpoint failed", e)
        ApiResult.Failure(OnlineError.Network("Cannot connect to server"))
    }

    private fun <T> ApiResult<ApiResult<T>>.flatten(): ApiResult<T> = when (this) {
        is ApiResult.Success -> value
        is ApiResult.Failure -> this
    }

    companion object {
        /**
         * How long a score's submission waits for its answer: it's sent once, so a stalled one has to end.
         */
        const val SUBMISSION_TIMEOUT_MILLIS = 60_000L
    }
}
