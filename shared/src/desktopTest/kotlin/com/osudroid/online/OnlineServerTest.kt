package com.osudroid.online

import com.osudroid.configureGameClient
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.mods.ModHashMap
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.exceptions.RequestRefusedException
import com.osudroid.online.api.exceptions.UnauthorizedException
import com.osudroid.online.api.model.LeaderboardSort
import com.osudroid.scoring.ScoreInfo
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.readRawBytes
import java.nio.file.Files
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Plays a session against a running rimu-server, only when its address is given:
 *
 * ```
 * ./gradlew :shared:desktopTest --tests 'com.osudroid.online.OnlineServerTest' -PonlineTestUrl=http://localhost:3000
 * ```
 */
class OnlineServerTest {

    private val address: String? = System.getProperty("onlineTestUrl")

    @Test
    fun `registers, logs in, submits a score, finds it and its replay, and logs out`() = runBlocking {
        assumeTrue(address != null)

        val server = OnlineServer.at(address!!)
        val client = HttpClient { configureGameClient() }
        val api = OnlineApi(server, client)
        val session = OnlineSession { api }

        // Each run has its own player and beatmap.
        val name = "Test${Random.nextInt(1_000_000)}"
        val md5 = Random.nextBytes(16).toHexString()
        client.post(server.api + "users") { setBody("""{ "username": "$name", "password": "password" }""") }

        val refused = session.login(name, "wrong password") as SessionState.Failed
        assertEquals("wrong_credentials", (refused.error as RequestRefusedException).code)

        val logged = session.login(name.uppercase(), "password") as SessionState.LoggedIn
        assertEquals(name, logged.profile.username)

        val content = Random.nextBytes(5000)
        val replay = Files.createTempFile("replay", ".rmr").apply { toFile().writeBytes(content) }.toOkioPath()
        val score = ScoreInfo(mods = ModHashMap().apply { put(ModHidden()) }, rawScore = 1_000_000, maxCombo = 500, hit300 = 98, hit100 = 2, time = 1765280000000)
        val submission = score.toSubmission(md5, "Artist - Title (Mapper) [Hard]", 8f)

        val submitted = session.request { api.submitScore(it, submission, replay) }
        assertEquals(1, submitted.beatmapRank)
        assertEquals(score.rank, submitted.score.mark)
        assertEquals(score.accuracy, submitted.score.accuracy, 1e-5f)
        assertEquals("already_submitted", (failureOf { session.request { api.submitScore(it, submission, replay) } } as RequestRefusedException).code)

        val leaderboard = session.request { api.leaderboard(it, md5, LeaderboardSort.Score) }
        assertEquals(submitted.score.id, leaderboard.scores.single().id)
        assertEquals(submitted.score.id, leaderboard.own!!.id)

        val found = ScoreInfo.fromOnline(api.score(submitted.score.id))
        assertEquals(score.withScoreMultiplier(null).totalScore, found.totalScore)
        assertEquals(score.time, found.time)
        assertArrayEquals(content, client.get(server.replayUrl(submitted.score.id)).readRawBytes())
        assertTrue(client.get(server.avatarUrl(logged.profile.id)).readRawBytes().isNotEmpty())
        assertTrue(name in client.get(server.profileUrl(logged.profile.id)).readRawBytes().decodeToString())
        assertTrue(api.banners().isEmpty())

        assertTrue(OnlineSession { api }.resume(logged.token) is SessionState.LoggedIn)
        api.logout(logged.token)
        assertTrue(failureOf { session.request { api.profile(it) } } is UnauthorizedException)
    }

}
