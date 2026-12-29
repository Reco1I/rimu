package com.osudroid.beatmaplisting

import com.osudroid.beatmaplisting.mirrors.BeatmapMirrorLookupModel
import com.osudroid.beatmaplisting.mirrors.OnlineBeatmap
import com.osudroid.beatmaplisting.mirrors.OnlineBeatmapId
import com.osudroid.beatmaps.RankedStatus
import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.parser.BeatmapParser
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetStatus
import com.osudroid.data.DatabaseManager
import com.osudroid.online.configureGameClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.File
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BeatmapStatusCheckerTest {

    /**
     * A mirror having [beatmaps], or failing when they're null.
     */
    private class Mirror(var beatmaps: List<OnlineBeatmap>?) : BeatmapMirrorLookupModel {
        constructor(vararg beatmaps: OnlineBeatmap) : this(beatmaps.toList())

        /**
         * How many of the next requests are answered that there were too many.
         */
        var rejections = 0

        val idRequests = mutableListOf<List<Long>>()
        val md5Requests = mutableListOf<List<String>>()

        override suspend fun beatmap(beatmapId: Long) = throw UnsupportedOperationException()
        override suspend fun beatmapSet(beatmapSetId: Long) = throw UnsupportedOperationException()

        override suspend fun currentBeatmaps(ids: List<OnlineBeatmapId>): List<OnlineBeatmap> {
            idRequests += ids.map { it.id }
            if (rejections-- > 0) {
                HttpClient(MockEngine { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1")) }) { configureGameClient() }.get("https://a.b")
            }
            return (beatmaps ?: throw IOException("Offline")).filter { it.id in ids }
        }

        override suspend fun beatmapsByMD5(md5s: List<String>): List<OnlineBeatmap> {
            md5Requests += md5s
            return (beatmaps ?: throw IOException("Offline")).filter { it.md5 in md5s }
        }
    }

    private val data: Beatmap = BeatmapParser(
        File(javaClass.classLoader.getResource("beatmaps/Kenji Ninuma - DISCOPRINCE (peppy) [Normal].osu")!!.toURI()).path
    ).parse(false)

    private fun local(id: Long, md5: String, version: String = "v$id", setId: Int = 7) =
        BeatmapInfo(data, "set", "$md5.osu", 0, false).copy(md5 = md5, id = id, setId = setId, version = version)

    private fun online(id: Long, md5: String, status: RankedStatus = RankedStatus.Ranked, setId: Long = 7) =
        OnlineBeatmap(OnlineBeatmapId(id, setId), "v$id", md5, status)

    private val offline
        get() = Mirror(null)

    private var time = 0L

    @Before
    fun setUp() = DatabaseManager.openInMemory()

    @After
    fun tearDown() = DatabaseManager.database.close()

    private fun checker(mirrors: List<Mirror>, delay: Duration = Duration.ZERO) =
        BeatmapStatusChecker(mirrors = { mirrors }, requestDelay = delay, now = { time })

    // What a new checker tells of the set of [beatmaps], each time it does.
    private fun check(beatmaps: List<BeatmapInfo>, vararg mirrors: Mirror) = runBlocking {
        checker(mirrors.toList()).statusesOf(beatmaps).toList().map { BeatmapSetStatus.of(beatmaps, it) }
    }

    private fun status(status: RankedStatus?, hasUpdate: Boolean = false) = BeatmapSetStatus(status, hasUpdate)


    @Test
    fun `a current set has its status`() {
        val mirror = Mirror(online(1, "a"), online(2, "b"))

        assertEquals(listOf(status(RankedStatus.Ranked)), check(listOf(local(1, "a"), local(2, "b")), mirror))
        assertEquals(emptyList<List<String>>(), mirror.md5Requests)
    }

    @Test
    fun `a set with another version of a difficulty has its status and an update`() {
        val mirror = Mirror(online(1, "new"), online(2, "b"))

        assertEquals(listOf(status(RankedStatus.Ranked, hasUpdate = true)), check(listOf(local(1, "a"), local(2, "b")), mirror))
    }

    @Test
    fun `a difficulty added to a set, or copied from one of it, isn't an update`() {
        val beatmaps = listOf(local(1, "copy", version = "v1 x1.2"), local(0, "added"), local(1, "a"))

        assertEquals(listOf(status(RankedStatus.Ranked)), check(beatmaps, Mirror(online(1, "a"))))
    }

    @Test
    fun `a beatmap with another set's id isn't taken for it`() {
        assertEquals(listOf(status(null)), check(listOf(local(1, "a")), Mirror(online(1, "b", setId = 8))))
    }

    @Test
    fun `a beatmap without ids is found by its MD5`() {
        assertEquals(listOf(status(RankedStatus.Loved)), check(listOf(local(-1, "a", setId = -1)), Mirror(online(1, "a", RankedStatus.Loved))))
    }

    @Test
    fun `an old version on a mirror isn't an update when another mirror has the library's`() {
        assertEquals(listOf(status(RankedStatus.Ranked)), check(listOf(local(1, "a")), Mirror(online(1, "old", RankedStatus.Pending)), Mirror(online(1, "a"))))
    }

    @Test
    fun `an update is told although the other mirror fails`() {
        assertEquals(listOf(status(RankedStatus.Ranked, hasUpdate = true)), check(listOf(local(1, "a")), Mirror(online(1, "new")), offline))
    }

    @Test
    fun `a ranked beatmap is checked again after 30 days, telling the old status meanwhile`() {
        val mirror = Mirror(online(1, "a"))
        val beatmaps = listOf(local(1, "a"))
        check(beatmaps, mirror)

        mirror.beatmaps = listOf(online(1, "new"))
        time += 29.days.inWholeMilliseconds
        assertEquals(listOf(status(RankedStatus.Ranked)), check(beatmaps, mirror))

        time += 1.days.inWholeMilliseconds
        assertEquals(listOf(status(RankedStatus.Ranked), status(RankedStatus.Ranked, hasUpdate = true)), check(beatmaps, mirror))
    }

    @Test
    fun `a status that may change soon is checked again after a day`() {
        val mirror = Mirror(online(1, "a", RankedStatus.Qualified))
        val beatmaps = listOf(local(1, "a"))
        check(beatmaps, mirror)

        mirror.beatmaps = listOf(online(1, "a"))
        time += 23.hours.inWholeMilliseconds
        assertEquals(listOf(status(RankedStatus.Qualified)), check(beatmaps, mirror))

        time += 1.hours.inWholeMilliseconds
        assertEquals(listOf(status(RankedStatus.Qualified), status(RankedStatus.Ranked)), check(beatmaps, mirror))
    }

    @Test
    fun `the next mirror is asked when one fails or doesn't know the beatmap`() {
        assertEquals(listOf(status(RankedStatus.Loved)), check(listOf(local(1, "a")), offline, Mirror(), Mirror(online(1, "a", RankedStatus.Loved))))
    }

    @Test
    fun `a beatmap no mirror knows is kept as unknown`() {
        val mirror = Mirror()

        assertEquals(listOf(status(null)), check(listOf(local(1, "a")), mirror))
        assertEquals(listOf(status(null)), check(listOf(local(1, "a")), mirror))
        assertEquals(1, mirror.idRequests.size)
    }

    @Test
    fun `nothing is kept when a mirror fails and none knows the beatmap`() {
        assertEquals(emptyList<BeatmapSetStatus?>(), check(listOf(local(1, "a")), offline, Mirror()))
        assertEquals(listOf(status(RankedStatus.Ranked)), check(listOf(local(1, "a")), Mirror(online(1, "a"))))
    }

    @Test
    fun `a first mirror asked too much is waited for instead of asking the next`() {
        val first = Mirror(online(1, "a")).apply { rejections = 1 }
        val second = Mirror(online(1, "a"))
        val start = TimeSource.Monotonic.markNow()

        assertEquals(listOf(status(RankedStatus.Ranked)), check(listOf(local(1, "a")), first, second))
        assertTrue(start.elapsedNow() >= 1.seconds)
        assertEquals(2, first.idRequests.size)
        assertEquals(0, second.idRequests.size)
    }

    @Test
    fun `what the first mirror told is kept when the next was asked too much`() {
        val first = Mirror(online(1, "new"))
        val second = Mirror().apply { rejections = 1 }

        assertEquals(listOf(status(RankedStatus.Ranked, hasUpdate = true)), check(listOf(local(1, "a")), first, second))
        assertEquals(1, first.idRequests.size)
    }

    @Test
    fun `a status kept from the listing isn't asked for, nor replaces what's known`() {
        val beatmaps = listOf(local(1, "a"), local(2, "b"))
        val mirror = Mirror(online(1, "new"))
        check(beatmaps.take(1), mirror)

        runBlocking { checker(emptyList()).keep(mapOf("a" to RankedStatus.Loved, "b" to RankedStatus.Loved)) }

        assertEquals(listOf(status(RankedStatus.Ranked, hasUpdate = true)), check(beatmaps.take(1), mirror))
        assertEquals(listOf(status(RankedStatus.Loved)), check(beatmaps.drop(1), mirror))
        assertEquals(listOf(listOf(1L)), mirror.idRequests)
    }

    @Test
    fun `sets asked for together go in one request, without the ones not waited for anymore`() = runBlocking {
        val mirror = Mirror(online(1, "a"), online(2, "b"), online(3, "c"))
        val checker = checker(listOf(mirror), 200.milliseconds)

        val shown = listOf(local(1, "a"), local(2, "b"), local(1, "a")).map { async(Dispatchers.Default) { checker.statusesOf(listOf(it)).toList() } }
        val scrolledPast = launch(Dispatchers.Default) { checker.statusesOf(listOf(local(3, "c"))).collect {} }
        delay(50)
        scrolledPast.cancelAndJoin()

        assertEquals(listOf(1, 1, 1), shown.awaitAll().map { it.size })
        assertEquals(listOf(setOf(1L, 2L)), mirror.idRequests.map { it.toSet() })
    }
}
