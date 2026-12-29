package com.osudroid.beatmaplisting

import com.osudroid.beatmaplisting.mirrors.BeatmapMirror
import com.osudroid.beatmaplisting.mirrors.BeatmapMirrorLookupModel
import com.osudroid.beatmaplisting.mirrors.OnlineBeatmap
import com.osudroid.beatmaplisting.mirrors.OnlineBeatmapId
import com.osudroid.beatmaps.RankedStatus
import com.osudroid.OsuGame
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.DatabaseManager
import com.osudroid.data.IBeatmapStatusDAO
import com.osudroid.data.StoredBeatmapStatus
import com.reco1l.verktex.Logger
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tells the ranked status of the library's beatmaps and whether they're outdated, asking the beatmap
 * mirrors for the current version of each and keeping what they answer in the database.
 *
 * A beatmap is found by its id and its set's, its MD5 telling whether it's the current version. Files can
 * lack them or have another beatmap's (copies edited by the player): the MD5 alone finds those. The beatmaps asked for at about the same time, such as
 * the ones song select shows, go in a single request. The game's is [shared].
 *
 * @param table Where the statuses are kept.
 * @param mirrors The mirrors to ask, in order.
 * @param requestDelay How long beatmaps are gathered before each request. The ones not waited for
 * anymore by then, as those scrolled past, aren't asked for.
 * @param scope Where the requests run.
 * @param now The current time, in milliseconds since the epoch.
 */
class BeatmapStatusChecker(
    private val table: () -> IBeatmapStatusDAO = { DatabaseManager.beatmapStatusTable },
    private val mirrors: () -> List<BeatmapMirrorLookupModel> = ::defaultMirrors,
    private val requestDelay: Duration = REQUEST_DELAY,
    private val scope: CoroutineScope = OsuGame.scope,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }
) {

    private class Request(val beatmap: BeatmapInfo) {
        val result = CompletableDeferred<StoredBeatmapStatus?>()
        var waiting = 0
        var isSent = false
    }

    // Guards what follows.
    private val lock = SynchronizedObject()

    // The statuses read or asked for so far.
    private val known = HashMap<String, StoredBeatmapStatus>()

    // The requests waited for, by MD5, the first asked first.
    private val requests = LinkedHashMap<String, Request>()
    private var isRequesting = false

    // How long to wait before the next batch, after a mirror was asked too much. Only sendRequests uses it.
    private var pause = Duration.ZERO


    /**
     * What's in memory already of [beatmaps], by MD5, even if it's to be checked again.
     */
    fun known(beatmaps: List<BeatmapInfo>): Map<String, StoredBeatmapStatus> = synchronized(lock) {
        beatmaps.mapNotNull { known[it.md5] }.associateBy { it.md5 }
    }

    /**
     * The statuses of [beatmaps] by MD5: the ones kept, then all of them once the mirrors told those there
     * were none of or that are to be checked again. The ones the mirrors couldn't be asked for stay as they
     * were kept, or are left out.
     */
    fun statusesOf(beatmaps: List<BeatmapInfo>): Flow<Map<String, StoredBeatmapStatus>> = flow {
        var statuses = known(beatmaps)

        val unread = beatmaps.map { it.md5 }.filter { it !in statuses }
        if (unread.isNotEmpty()) {
            val stored = table().get(unread).associateBy { it.md5 }
            synchronized(lock) { known += stored }
            statuses = statuses + stored
        }
        if (statuses.isNotEmpty()) {
            emit(statuses)
        }

        val unchecked = beatmaps.filter { beatmap -> statuses[beatmap.md5]?.isExpired() != false }.distinctBy { it.md5 }
        if (unchecked.isEmpty() || mirrors().isEmpty()) return@flow

        val checked = coroutineScope { unchecked.map { async { request(it) } }.awaitAll() }.filterNotNull()
        if (checked.isNotEmpty()) {
            emit(statuses + checked.associateBy { it.md5 })
        }
    }

    /**
     * Keeps [statuses], by MD5, which a mirror told of the current version of beatmaps without being asked
     * here, e.g. of a set downloaded from the listing. What's kept already of a beatmap stays.
     */
    suspend fun keep(statuses: Map<String, RankedStatus>) = try {
        val stored = table().get(statuses.keys.toList()).map { it.md5 }
        val added = (statuses - stored.toSet()).map { (md5, status) -> StoredBeatmapStatus(md5, status.value, md5, now()) }

        table().upsertAll(added)
        synchronized(lock) { known += added.associateBy { it.md5 } }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.e(TAG, "Couldn't keep the beatmaps' statuses", e)
    }

    private suspend fun request(beatmap: BeatmapInfo): StoredBeatmapStatus? {
        val md5 = beatmap.md5

        val request = synchronized(lock) {
            val request = requests.getOrPut(md5) { Request(beatmap) }
            request.waiting++

            if (!isRequesting) {
                isRequesting = true
                scope.launch { sendRequests() }
            }
            request
        }

        try {
            return request.result.await()
        } finally {
            synchronized(lock) {
                if (--request.waiting == 0 && !request.isSent) {
                    requests.remove(md5)
                }
            }
        }
    }

    // One batch after another, each after the delay, until there's nothing to ask.
    private suspend fun sendRequests() {
        while (true) {
            delay(maxOf(requestDelay, pause))
            pause = Duration.ZERO

            val batch = synchronized(lock) {
                val batch = requests.entries.take(BeatmapMirrorLookupModel.MAX_BEATMAPS).associate { it.key to it.value }
                batch.values.forEach { it.isSent = true }
                if (batch.isEmpty()) isRequesting = false
                batch
            }
            if (batch.isEmpty()) return

            var statuses = emptyMap<String, StoredBeatmapStatus>()
            try {
                val answer = ask(batch.values.map { it.beatmap })

                if (answer == null) {
                    // Asked again after the pause, but for the ones not waited for anymore.
                    synchronized(lock) {
                        batch.forEach { (md5, request) ->
                            request.isSent = false
                            if (request.waiting == 0) requests.remove(md5)
                        }
                    }
                    continue
                }
                statuses = answer
                table().upsertAll(statuses.values.toList())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, "Couldn't keep the beatmaps' statuses", e)
            }

            synchronized(lock) {
                known += statuses
                requests -= batch.keys
            }
            batch.forEach { (md5, request) -> request.result.complete(statuses[md5]) }
        }
    }

    // Leaves out the beatmaps no mirror knows when one of them failed: it may be the one that does. Null when the
    // first mirror was asked too much: it's waited for, rather than asking the others for everything.
    private suspend fun ask(beatmaps: List<BeatmapInfo>): Map<String, StoredBeatmapStatus>? {
        val found = HashMap<String, OnlineBeatmap>()
        var hasFailed = false

        for ((index, mirror) in mirrors().withIndex()) {
            // The outdated ones too: this mirror may be the one that has the current version.
            val missing = beatmaps.filter { found[it.md5]?.md5 != it.md5 }
            if (missing.isEmpty()) break

            try {
                val isAnswered = withTimeoutOrNull(REQUEST_TIMEOUT) {
                    ask(mirror, missing).forEach { (md5, online) ->
                        if (md5 !in found || online.md5 == md5) found[md5] = online
                    }
                }
                if (isAnswered == null) hasFailed = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(TAG, "Couldn't get the statuses of ${missing.size} beatmaps: ${e.message}")
                hasFailed = true

                if (e is ClientRequestException && e.response.status == HttpStatusCode.TooManyRequests) {
                    pause = e.retryAfter
                    if (index == 0) return null
                }
            }
        }

        val time = now()
        return beatmaps.map { it.md5 }.filter { it in found || !hasFailed }.associateWith { md5 ->
            StoredBeatmapStatus(md5, found[md5]?.status?.value, found[md5]?.md5, time)
        }
    }

    // The current version of each beatmap the mirror has, by the MD5 of the library's.
    private suspend fun ask(mirror: BeatmapMirrorLookupModel, beatmaps: List<BeatmapInfo>): Map<String, OnlineBeatmap> {
        val ids = beatmaps.mapNotNull { it.onlineId }.distinct()
        val current = if (ids.isEmpty()) emptyMap() else mirror.currentBeatmaps(ids).associateBy { it.id }

        val found = HashMap<String, OnlineBeatmap>()
        for (beatmap in beatmaps) {
            val online = current[beatmap.onlineId] ?: continue

            // Copies of a difficulty (e.g. at another speed) keep its id under another name: they aren't an old version of it.
            if (online.md5 == beatmap.md5 || online.version == beatmap.version) {
                found[beatmap.md5] = online
            }
        }

        val unknown = beatmaps.map { it.md5 }.filter { it !in found }
        if (unknown.isNotEmpty()) {
            mirror.beatmapsByMD5(unknown).forEach { found[it.md5] = it }
        }
        return found
    }

    // How long the mirror asks to wait, when it tells it in seconds.
    private val ClientRequestException.retryAfter: Duration
        get() = response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()?.seconds?.coerceIn(1.seconds, MAX_PAUSE) ?: DEFAULT_PAUSE

    private val BeatmapInfo.onlineId: OnlineBeatmapId?
        get() {
            val id = id?.takeIf { it > 0 } ?: return null
            val setId = setId?.takeIf { it > 0 } ?: return null
            return OnlineBeatmapId(id, setId.toLong())
        }

    private fun StoredBeatmapStatus.isExpired(): Boolean {
        val isFinal = when (rankedStatus) {
            RankedStatus.Ranked, RankedStatus.Approved, RankedStatus.Loved -> !isOutdated
            else -> false
        }
        return (now() - checkedAt).milliseconds >= if (isFinal) FINAL_MAX_AGE else MAX_AGE
    }

    companion object {

        /**
         * The game's, shared so that everything shown asks together.
         */
        val shared = BeatmapStatusChecker()

        private const val TAG = "BeatmapStatusChecker"

        // At most two requests a second while scrolling: osu.direct allows 120 a minute.
        private val REQUEST_DELAY = 500.milliseconds
        private val REQUEST_TIMEOUT = 10.seconds

        // How long nothing is asked after a mirror was asked too much: osu.direct's limit is by the minute.
        private val DEFAULT_PAUSE = 60.seconds
        private val MAX_PAUSE = 300.seconds

        // How long a status is kept. Ranked, approved and loved beatmaps are rarely updated.
        private val MAX_AGE = 1.days
        private val FINAL_MAX_AGE = 30.days

        // osu.direct first, whichever is selected to download from: it's the one that answers for many
        // beatmaps in a request. The UI test browsers' beatmaps are made up, nothing goes online.
        private fun defaultMirrors() =
            if (OsuGame.isHeadless) emptyList()
            else listOf(BeatmapMirror.OSU_DIRECT.lookup, BeatmapMirror.CATBOY.lookup)
    }
}
