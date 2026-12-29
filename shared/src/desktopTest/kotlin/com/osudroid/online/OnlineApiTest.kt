package com.osudroid.online

import com.osudroid.NetworkJson
import com.osudroid.configureGameClient
import com.osudroid.mods.implementations.ModCustomSpeed
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.mods.ModHashMap
import com.osudroid.ui.scenes.songselect.toModels
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.exceptions.InvalidResponseException
import com.osudroid.online.api.exceptions.OnlineException
import com.osudroid.online.api.exceptions.RequestRefusedException
import com.osudroid.online.api.exceptions.ServerUnreachableException
import com.osudroid.online.api.exceptions.UnauthorizedException
import com.osudroid.online.api.model.LeaderboardSort
import com.osudroid.scoring.ScoreInfo
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import java.io.IOException
import java.nio.file.Files
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import okio.ByteString.Companion.encodeUtf8
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The failure of the request [block] makes.
 */
internal suspend fun failureOf(block: suspend () -> Unit): OnlineException {
    try {
        block()
    } catch (e: OnlineException) {
        return e
    }
    throw AssertionError("The request didn't fail")
}

/**
 * How the game requests the server's API and follows its session, over canned answers.
 */
class OnlineApiTest {

    private val requests = mutableListOf<Pair<HttpRequestData, String>>()

    private fun api(server: OnlineServer = OnlineServer.at("http://server/"), handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        OnlineApi(server, HttpClient(MockEngine { request ->
            requests += request to request.body.toByteArray().decodeToString()
            handler(request)
        }) { configureGameClient() })

    private val user = """{ "id": 7, "username": "Tester", "avatarUrl": "http://server/a", "rank": 3, "pp": 0, "rankedScore": 1060000, "accuracy": 0.98 }"""

    private fun score(id: Int, position: Int) = """{ "id": $id, "position": $position, "user": { "id": 7, "username": "Tester", "avatarUrl": "http://server/a" },
        "beatmap": { "md5": "x", "name": "y" }, "mods": [{ "acronym": "HD" }], "score": 1060000, "maxCombo": 500, "mark": "SH",
        "hits": { "great": 98, "ok": 2, "meh": 0, "miss": 0, "geki": 20, "katu": 1 },
        "sliderHits": { "heads": 50, "ticks": 40, "repeats": 2, "ends": 49 }, "accuracy": 0.98667, "pp": null, "playedAt": 1765280000000 }"""

    private fun MockRequestHandleScope.refuse(status: HttpStatusCode, code: String) =
        respond("""{ "error": { "code": "$code", "message": "Told to the player" } }""", status)

    @Test
    fun `a login gives the token the session's requests are made with`() = runBlocking {
        val api = api { request ->
            when (request.url.encodedPath) {
                "/api/v1/sessions" -> respond("""{ "token": "abc", "user": $user }""", HttpStatusCode.Created)
                else -> respond("""{ "scores": [${score(1, 1)}], "own": ${score(1, 1)} }""")
            }
        }
        val session = OnlineSession { api }

        assertEquals("Tester", (session.login(" Tester ", " pass word ") as SessionState.LoggedIn).profile.username)
        assertEquals("""{"username":"Tester","password":" pass word "}""", requests.single().second)

        session.request { token -> api.leaderboard(token, "md5", LeaderboardSort.Pp) }
        val request = requests.last().first
        assertEquals("http://server/api/v1/beatmaps/md5/scores?sort=pp", request.url.toString())
        assertEquals("Bearer abc", request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun `a session is resumed, and over once the server says so`() = runBlocking {
        var isOver = false
        val session = OnlineSession { api { if (isOver) refuse(HttpStatusCode.Unauthorized, "unauthorized") else respond(user) } }

        assertTrue(session.resume("abc") is SessionState.LoggedIn)
        assertEquals("http://server/api/v1/users/me", requests.single().first.url.toString())

        isOver = true
        val failure = failureOf { session.request { token -> api { refuse(HttpStatusCode.Unauthorized, "unauthorized") }.profile(token) } }
        assertTrue(failure is UnauthorizedException)
        assertNull(session.current)
        assertTrue((session.resume("abc") as SessionState.Failed).error is UnauthorizedException)
    }

    @Test
    fun `failures tell apart a refusal, an unreachable server and an unreadable answer`() = runBlocking {
        suspend fun error(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) = failureOf { api(handler = handler).login("a", "b") }

        val refusal = error { refuse(HttpStatusCode.Unauthorized, "wrong_credentials") } as RequestRefusedException
        assertEquals("wrong_credentials", refusal.code)
        assertEquals("Told to the player", refusal.message)
        assertTrue("A wrong password isn't a session that ended", refusal !is UnauthorizedException)

        assertEquals(503, (error { respond("<html>", HttpStatusCode.ServiceUnavailable) } as ServerUnreachableException).status)
        val unreachable = error { throw IOException("down") }
        assertTrue(unreachable is ServerUnreachableException)
        assertEquals("down", unreachable.cause?.message)
        assertTrue(error { respond("<html>") } is InvalidResponseException)
    }

    @Test
    fun `a game built without a server requests nothing`() = runBlocking {
        val server = OnlineServer.at(" ")
        assertTrue(!server.isAvailable)
        assertTrue(failureOf { api(server) { respond("") }.banners() } is RequestRefusedException)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `a score is submitted once with its replay, and its answer read`() = runBlocking {
        val replay = Files.createTempFile("replay", ".rmr").apply { toFile().writeText("the replay") }
        val submission = ScoreInfo().toSubmission("md5", "Ártist - Title", 8f)
        val result = api { respond("""{ "score": ${score(5, 1)}, "beatmapRank": 1, "user": $user }""") }.submitScore("abc", submission, replay.toOkioPath())

        assertEquals(1060000L, result.user.rankedScore)
        assertNull(result.score.pp)

        val (request, body) = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("Bearer abc", request.headers[HttpHeaders.Authorization])
        assertEquals("the replay", body)
        assertEquals("sha-256=:${"the replay".encodeUtf8().sha256().base64()}:", request.headers["Content-Digest"])

        val sent = Base64.decode(request.headers["Rimu-Score"]!!).decodeToString()
        assertEquals(NetworkJson.encodeToString(submission), sent)
        assertTrue("Ártist" in sent)
    }

    @Test
    fun `a replay that can't be read is a failure too, and nothing is sent`() = runBlocking {
        val missing = Files.createTempDirectory("replays").resolve("missing.rmr").toOkioPath()

        failureOf { api { respond("") }.submitScore("abc", ScoreInfo().toSubmission("md5", "Title", 8f), missing) }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `a request without a session is refused before it's sent`() = runBlocking {
        val session = OnlineSession { api { respond(user) } }

        assertTrue(failureOf { session.request { fail("It was sent") } } is RequestRefusedException)
    }

    @Test
    fun `a request cancelled isn't a failure of the server`() = runBlocking {
        val sent = CompletableDeferred<Unit>()
        var thrown: Throwable? = null
        val job = launch {
            try {
                api { sent.complete(Unit); awaitCancellation() }.score(1)
            } catch (e: Throwable) {
                thrown = e
                throw e
            }
        }
        sent.await()
        job.cancelAndJoin()

        assertTrue(thrown is CancellationException)
    }

    // The server's tests read the same file.
    @Test
    fun `a submission is the JSON the server reads`() {
        val mods = ModHashMap().apply {
            put(ModHidden())
            put(ModCustomSpeed(1.25f))
        }
        val score = ScoreInfo(
            mods = mods, rawScore = 12345678, maxCombo = 812, hit300 = 640, hit300k = 301, hit100 = 34, hit100k = 12, hit50 = 2, misses = 1,
            sliderHeadHits = 410, sliderTickHits = 255, sliderRepeatHits = 38, sliderEndHits = 406, time = 1765280000000,
        )
        val written = NetworkJson.encodeToString(score.toSubmission("0123456789abcdef0123456789abcdef", "Artist - Title (Mapper) [Hard]", 8f))
        val expected = javaClass.classLoader.getResource("online/submission.json")!!.readText()

        assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(written.replace("\"od\":8.0", "\"od\":8")))
    }

    @Test
    fun `a leaderboard lists the player's own score when it's further down`() = runBlocking {
        suspend fun ranks(own: String) = api { respond("""{ "scores": [${score(1, 1)}, ${score(2, 2)}], "own": $own }""") }
            .leaderboard("abc", "md5", LeaderboardSort.Score).toModels().map { it.rank }

        assertEquals(listOf(1, 2), ranks("null"))
        assertEquals(listOf(1, 2), ranks(score(2, 2)))
        assertEquals(listOf(1, 2, 60), ranks(score(9, 60)))
    }

    @Test
    fun `an online score keeps the score the server gave it`() = runBlocking {
        val score = api { respond(score(1, 1)) }.score(1)
        val info = ScoreInfo.fromOnline(score)

        assertSame(info, info.withScoreMultiplier(null))
        assertEquals(1060000L, info.totalScore)
        assertEquals(listOf(98, 2, 20, 1, 49), listOf(info.hit300, info.hit100, info.hit300k, info.hit100k, info.sliderEndHits))
        assertTrue(ModHidden::class in info.mods)
        assertEquals("Tester", info.playerName)
    }
}
