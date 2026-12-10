package com.osudroid.online

import com.osudroid.online.api.ApiResult
import com.osudroid.online.api.HttpOnlineApi
import com.osudroid.online.api.OnlineError
import com.osudroid.online.api.model.LeaderboardRequest
import com.osudroid.online.api.model.LeaderboardType
import com.osudroid.online.api.model.LoginRequest
import com.osudroid.online.api.model.SubmitRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import io.ktor.http.parseQueryString
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How [HttpOnlineApi] posts to the game API and reads its answers, over the fixtures.
 */
class HttpOnlineApiTest {

    private fun fixture(name: String) = javaClass.classLoader.getResource("online/$name")!!.readText()

    private val requests = mutableListOf<Pair<HttpRequestData, String>>()

    private fun api(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): HttpOnlineApi {
        val client = HttpClient(MockEngine { request ->
            requests += request to request.body.toByteArray().decodeToString()
            handler(request)
        }) {
            expectSuccess = true
            install(HttpTimeout)
        }
        return HttpOnlineApi(OnlineServer.at("http://mock"), client)
    }

    private val login = LoginRequest(
        username = "Rhythm_Cat", password = "hash", version = "69", deviceManufacturer = "Linux", deviceModel = "Desktop",
        androidSdk = 0, attestationAttempt = 1, attestationError = "unavailable", sessionPublicKey = "PEM",
    )

    @Test
    fun `the login is posted as a form and its answer read`() = runBlocking {
        val result = api { respond(fixture("login_success.txt")) }.login(login)

        assertEquals(1042L, result.getOrNull()!!.userId)

        val (request, body) = requests.single()
        assertEquals("http://mock/api/login.php", request.url.toString())
        val fields = parseQueryString(body)
        assertEquals("Rhythm_Cat", fields["username"])
        assertEquals("0", fields["androidSdk"])
        assertEquals("PEM", fields["sessionPublicKey"])
        // Absent fields aren't sent.
        assertEquals(null, fields["attestationChain"])
        assertEquals(null, fields["keygenMs"])
    }

    @Test
    fun `a refusal keeps its message and hint`() = runBlocking {
        val error = api { respond(fixture("login_fail_retry.txt")) }.login(login).errorOrNull() as OnlineError.Server
        assertEquals("Server is busy", error.message)
        assertEquals("RETRY after=5", error.hint)
    }

    @Test
    fun `unreadable answers and HTTP errors are failures`() = runBlocking {
        assertTrue(api { respond("SUCCESS\nnot a login") }.login(login).errorOrNull() is OnlineError.InvalidResponse)
        assertTrue(api { respond("<html>") }.login(login).errorOrNull() is OnlineError.InvalidResponse)

        val error = api { respond("", HttpStatusCode.BadGateway) }.login(login).errorOrNull() as OnlineError.Network
        assertEquals(502, error.status)
    }

    @Test
    fun `the challenge is asked again once when the server is briefly unavailable`() = runBlocking {
        var calls = 0
        val result = api {
            if (calls++ == 0) respond("", HttpStatusCode.ServiceUnavailable) else respond(fixture("attestation_challenge.json"))
        }.attestationChallenge()

        assertTrue(result is ApiResult.Success)
        assertEquals(2, calls)
    }

    @Test
    fun `the leaderboard is read one score per line`() = runBlocking {
        val request = LeaderboardRequest("d41d8cd98f00b204e9800998ecf8427e", 1042, "ssid", LeaderboardType.Pp)
        val entries = api { respond(fixture("getrank_success.txt")) }.leaderboard(request, "sig").getOrNull()!!

        assertEquals(3, entries.size)
        assertEquals(57, entries[2].beatmapRank)

        val fields = parseQueryString(requests.single().second)
        assertEquals("pp", fields["type"])
        assertEquals("sig", fields["sign"])
    }

    @Test
    fun `a score is submitted with its replay as multipart`() = runBlocking {
        val replay = Files.createTempFile("replay", ".odr").apply { Files.write(this, byteArrayOf(9, 8, 7)) }
        val request = SubmitRequest(1042, "ssid", "A - B (C) [D]", "hash", "data", "69", 4f, 9f, 8f, 5f, "checksum")

        val response = api { respond(fixture("submit_success.txt")) }.submitScore(request, "sig", replay.toOkioPath()).getOrNull()!!
        assertTrue(response.beatmapRank > 0)

        val body = requests.single().second
        // Ktor leaves the names unquoted, which multipart allows.
        assertTrue(body, body.contains("name=replayFile; filename=\"${replay.fileName}\""))
        assertTrue(body, body.contains("Content-Type: application/octet-stream"))
        assertTrue(body, body.contains("name=sign\r\n"))
        assertTrue(body, body.contains("A - B (C) [D]"))
    }
}
