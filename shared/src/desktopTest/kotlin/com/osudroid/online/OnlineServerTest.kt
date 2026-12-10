package com.osudroid.online

import com.osudroid.DeviceInfo
import com.osudroid.online.api.HttpOnlineApi
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.SignPayloads
import com.osudroid.online.api.model.LeaderboardRequest
import com.osudroid.online.api.model.LeaderboardType
import com.osudroid.online.api.model.ScoreDetailsRequest
import com.osudroid.online.api.model.ScoreLine
import com.osudroid.online.api.model.SubmitRequest
import com.osudroid.online.auth.SessionKey
import com.osudroid.online.format.LineFormat
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.random.Random
import kotlin.time.Duration
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * A session played against the mock server (rimu-mock-server), given with `-PmockServerUrl`, and skipped without one.
 * Start it verifying signatures, so the session's keys are checked too:
 *
 * ```
 * npm start -- --port 3000 --verify-signatures
 * ./gradlew :shared:desktopTest --tests 'com.osudroid.online.OnlineServerTest' -PmockServerUrl=http://localhost:3000
 * ```
 */
class OnlineServerTest {

    private val serverUrl: String? = System.getProperty("mockServerUrl")

    private val client = HttpClient(OkHttp) {
        expectSuccess = true
        install(HttpTimeout)
    }

    private val api: OnlineApi by lazy { HttpOnlineApi(OnlineServer.at(serverUrl!!), client) }

    private val waits = mutableListOf<Duration>()

    private val session by lazy {
        var time = Duration.ZERO
        OnlineSession(api = { api }, host = object : OnlineSession.SessionHost {
            override val deviceInfo = DeviceInfo("Linux", "Desktop", 0)
            override val canAttestKeys = false
            override suspend fun createAttestedKey(challenge: ByteArray): SessionKey = error("Not attested")
        }, now = { time }, wait = { waits += it; time += it })
    }

    @Before
    fun reset() {
        assumeTrue("No mock server given with -PmockServerUrl", serverUrl != null)
        runBlocking { client.post("$serverUrl/_mock/reset") }
    }

    @After
    fun clearFaults() {
        if (serverUrl != null) runBlocking { client.post("$serverUrl/_mock/reset") }
    }

    private suspend fun fault(json: String) = client.post("$serverUrl/_mock/fault") {
        contentType(ContentType.Application.Json)
        setBody(json)
    }

    @Test
    fun `a score is submitted, ranked, detailed and its replay downloaded`() = runBlocking {
        val logged = session.login("Rhythm_Cat", "secret") as SessionState.LoggedIn

        val replayBytes = Random(7).nextBytes(2048)
        val replay = Files.createTempFile("replay", ".odr").apply { Files.write(this, replayBytes) }
        val checksum = MessageDigest.getInstance("SHA-256").digest(replayBytes).joinToString("") { "%02x".format(it) }
        val hash = "0123456789abcdef0123456789abcdef"

        val line = ScoreLine(
            mods = """[{"acronym":"HD"}]""", score = 1_234_567, maxCombo = 321, mark = "S", geki = 10, perfect = 300, katu = 5,
            good = 12, bad = 1, misses = 0, sliderHeadHits = 50, sliderTickHits = 40, sliderRepeatHits = 3, sliderEndHits = 48,
            accuracy = 0.97f, time = 1_765_280_000_000, isPerfect = false, playerName = "Rhythm Cat",
        )
        val request = SubmitRequest(logged.userId, logged.sessionId, "Artist - Title (Creator) [Hard]", hash,
            LineFormat.encodeToString(ScoreLine.serializer(), line), OnlineApi.GAME_VERSION, 4f, 9f, 8f, 5f, checksum)

        val submitted = api.submitScore(request, logged.sign(SignPayloads.submit(request)), replay.toOkioPath()).getOrNull()
        assertEquals(1, submitted!!.beatmapRank)

        val leaderboardRequest = LeaderboardRequest(hash, logged.userId, logged.sessionId, LeaderboardType.Score)
        val entry = api.leaderboard(leaderboardRequest, logged.sign(SignPayloads.leaderboard(leaderboardRequest))).getOrNull()!!.single()
        assertEquals(1_234_567L, entry.score)
        assertEquals("S", entry.mark)

        val detailsRequest = ScoreDetailsRequest(entry.scoreId, logged.userId, logged.sessionId, LeaderboardType.Score)
        val details = api.scoreDetails(detailsRequest, logged.sign(SignPayloads.scoreDetails(detailsRequest))).getOrNull()!!
        assertEquals(321, details.maxCombo)
        assertEquals(48, details.sliderEndHits)
        assertTrue(details.hasReplay)

        val downloaded = client.get(OnlineServer.at(serverUrl!!).replayUrl(entry.scoreId, LeaderboardType.Score)).readRawBytes()
        assertArrayEquals(replayBytes, downloaded)
    }

    @Test
    fun `a request signed with another key is refused`() = runBlocking {
        val logged = session.login("Rhythm_Cat", "secret") as SessionState.LoggedIn
        val request = LeaderboardRequest("0123456789abcdef0123456789abcdef", logged.userId, logged.sessionId, LeaderboardType.Pp)

        val other = com.osudroid.online.auth.SoftwareSessionKey.generate()
        assertTrue(api.leaderboard(request, other.sign(SignPayloads.leaderboard(request))).errorOrNull() != null)
    }

    @Test
    fun `a login answered RETRY is tried again after the hint's wait`() = runBlocking {
        fault("""{ "fail": { "endpoint": "login.php", "message": "Server is busy", "hint": "RETRY after=3" } }""")

        assertTrue(session.login("Rhythm_Cat", "secret") is SessionState.LoggedIn)
        assertEquals(listOf(Duration.parse("3s")), waits)
    }

    @Test
    fun `a wrong password isn't tried again`() = runBlocking {
        session.login("Rhythm_Cat", "secret")
        val state = session.login("Rhythm_Cat", "wrong")
        assertEquals("Wrong name or password", (state as SessionState.Failed).error.message)
        assertTrue(waits.isEmpty())
    }
}
