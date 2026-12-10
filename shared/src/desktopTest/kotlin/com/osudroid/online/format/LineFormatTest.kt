package com.osudroid.online.format

import com.osudroid.online.NetworkJson
import com.osudroid.online.api.SignPayloads
import com.osudroid.online.api.model.AttestationChallenge
import com.osudroid.online.api.model.Banner
import com.osudroid.online.api.model.LeaderboardEntry
import com.osudroid.online.api.model.LeaderboardRequest
import com.osudroid.online.api.model.LeaderboardType
import com.osudroid.online.api.model.LoginResponse
import com.osudroid.online.api.model.ScoreDetails
import com.osudroid.online.api.model.ScoreDetailsRequest
import com.osudroid.online.api.model.ScoreLine
import com.osudroid.online.api.model.SubmitRequest
import com.osudroid.online.api.model.SubmitResponse
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line format, over the samples of docs/online-api.md (`resources/online/`).
 */
class LineFormatTest {

    private fun fixture(name: String) = javaClass.classLoader.getResource("online/$name")!!.readText()

    private inline fun <reified T> success(name: String): T {
        val response = LineResponseFormat.decode(serializer<T>(), fixture(name))
        assertTrue("$name is a success", response is ServerResponse.Success)
        return (response as ServerResponse.Success).value
    }

    private fun failure(name: String) = LineResponseFormat.decode(serializer<LoginResponse>(), fixture(name)) as ServerResponse.Failure


    @Test
    fun `a login is read with and without its avatar`() {
        val login = success<LoginResponse>("login_success.txt")
        assertEquals(1042L, login.userId)
        assertEquals("5f1c9a2e7b3d4c8e", login.sessionId)
        assertEquals(1537L, login.rank)
        assertEquals(4521.37f, login.pp)
        assertEquals("Rhythm_Cat", login.username)
        assertEquals("https://osudroid.moe/user/avatar/1042.png", login.avatarUrl)

        assertNull(success<LoginResponse>("login_success_no_avatar.txt").avatarUrl)
    }

    @Test
    fun `failures carry their message and hint`() {
        failure("login_fail_fallback.txt").let {
            assertEquals("Cannot verify this device", it.message)
            assertEquals("FALLBACK_ALLOWED after=2 deadline=20", it.hint)
        }
        failure("login_fail_challenge_expired.txt").let {
            assertEquals("CHALLENGE_EXPIRED", it.message)
            assertNull(it.hint)
        }
        assertEquals("Wrong name or password", failure("fail.txt").message)
    }

    @Test
    fun `a leaderboard is a record per line, the personal best with its rank`() {
        val entries = success<List<LeaderboardEntry>>("getrank_success.txt")
        assertEquals(3, entries.size)
        assertEquals("[{\"acronym\":\"HD\"}]", entries[0].mods)
        assertNull(entries[0].beatmapRank)
        assertEquals(57, entries[2].beatmapRank)

        assertEquals(0, success<List<LeaderboardEntry>>("getrank_empty.txt").size)
    }

    @Test
    fun `a score's details are read whatever their age`() {
        success<ScoreDetails>("gettop_success.txt").let {
            assertTrue(it.hasReplay)
            assertEquals(1765280000000L, it.time)
            assertEquals(500, it.sliderEndHits)
        }
        success<ScoreDetails>("gettop_old.txt").let {
            assertEquals(false, it.hasReplay)
            assertEquals(0L, it.time)
            assertEquals(-1, it.sliderHeadHits)
        }
    }

    @Test
    fun `a submission's answer is read`() {
        val submitted = success<SubmitResponse>("submit_success.txt")
        assertEquals(7, submitted.beatmapRank)
        assertEquals(4530.12f, submitted.pp)
    }

    @Test
    fun `a score's data is written and read with its name's spaces`() {
        val text = fixture("score_data.txt").trimEnd()
        val score = LineFormat.decodeFromString(serializer<ScoreLine>(), text)
        assertEquals("Rhythm Cat", score.playerName)
        assertEquals(0.96875f, score.accuracy)
        assertEquals(false, score.isPerfect)
        assertEquals(text, LineFormat.encodeToString(serializer<ScoreLine>(), score))
    }

    @Test
    fun `lists are written a record per line`() {
        val entries = success<List<LeaderboardEntry>>("getrank_success.txt")
        val serializer = ListSerializer(LeaderboardEntry.serializer())
        val text = LineFormat.encodeToString(serializer, entries)
        assertEquals(3, text.lines().size)

        // Floats are written as Kotlin writes them (301.0 for the sample's 301), so the values are compared.
        val decoded = LineFormat.decodeFromString(serializer, text)
        assertEquals(entries.map { listOf(it.scoreId, it.username, it.pp, it.mods, it.beatmapRank) },
            decoded.map { listOf(it.scoreId, it.username, it.pp, it.mods, it.beatmapRank) })
    }

    @Serializable
    private class Pair(val a: Int, val b: String)

    @Test
    fun `malformed records and responses throw`() {
        assertThrows(SerializationException::class.java) { LineFormat.decodeFromString(serializer<Pair>(), "1") }
        assertThrows(SerializationException::class.java) { LineFormat.decodeFromString(serializer<Pair>(), "x y") }
        assertThrows(SerializationException::class.java) { LineFormat.decodeFromString(serializer<Pair>(), "1 y z") }
        assertThrows(SerializationException::class.java) { LineFormat.decodeFromString(serializer<Pair>(), "1 y\n2 z") }
        assertThrows(SerializationException::class.java) { LineResponseFormat.decode(serializer<Pair>(), "<html>") }
        assertThrows(SerializationException::class.java) { LineResponseFormat.decode(serializer<Pair>(), "") }
        assertThrows(SerializationException::class.java) { LineFormat.encodeToString(serializer<Pair>(), Pair(1, "two words")) }
    }

    @Test
    fun `JSON payloads are read with the network's JSON`() {
        assertEquals("c7a2e1f0-5b8d-4c3e-9f21-0d6b7a8e9c10",
            NetworkJson.decodeFromString<AttestationChallenge>(fixture("attestation_challenge.json")).token)
        assertEquals(2, NetworkJson.decodeFromString<List<Banner>>(fixture("banners.json")).size)
    }

    @Test
    fun `requests sign the payloads of the samples`() {
        val samples = NetworkJson.parseToJsonElement(fixture("sign_payloads.json")).jsonObject
        fun values(name: String) = (samples[name]!!.jsonObject["values"] as JsonObject).mapValues { it.value.jsonPrimitive.content }
        fun payload(name: String) = samples[name]!!.jsonObject["payload"]!!.jsonPrimitive.content

        values("submit").let { v ->
            val request = SubmitRequest(v["userID"]!!.toLong(), v["ssid"]!!, v["filename"]!!, v["hash"]!!, v["data"]!!, v["version"]!!,
                v["cs"]!!.toFloat(), v["ar"]!!.toFloat(), v["od"]!!.toFloat(), v["hp"]!!.toFloat(), v["replayFileChecksum"]!!)
            assertEquals(payload("submit"), SignPayloads.submit(request))
        }
        values("getrank").let { v ->
            assertEquals(payload("getrank"), SignPayloads.leaderboard(LeaderboardRequest(v["hash"]!!, v["uid"]!!.toLong(), v["ssid"]!!, LeaderboardType.Pp)))
        }
        values("gettop").let { v ->
            assertEquals(payload("gettop"), SignPayloads.scoreDetails(ScoreDetailsRequest(v["playID"]!!.toLong(), v["uid"]!!.toLong(), v["ssid"]!!, LeaderboardType.Pp)))
        }
        values("getrooms").let { v ->
            assertEquals(payload("getrooms"), SignPayloads.getRooms(v["query"]!!.ifEmpty { null }, v["uid"]!!.toLong(), v["sessionId"]!!))
        }
        values("createroom").let { v ->
            assertEquals(payload("createroom"), SignPayloads.createRoom(v["hostUid"]!!.toLong(), v["name"]!!, v["maxPlayers"]!!.toInt(),
                v["beatmapMd5"]!!, v["password"]!!.ifEmpty { null }, v["sessionId"]!!))
        }
        values("connect").let { v ->
            assertEquals(payload("connect"), SignPayloads.connect(v["roomId"]!!.toLong(), v["uid"]!!.toLong(), v["gameSessionID"]!!,
                v["multiplayerSessionID"]!!.ifEmpty { null }, v["password"]!!))
        }
    }
}
