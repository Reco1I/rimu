package com.osudroid.beatmaplisting

import com.osudroid.beatmaplisting.mirrors.BeatmapMirror
import com.osudroid.beatmaplisting.mirrors.MIRROR_USER_AGENT
import com.osudroid.beatmaps.RankedStatus
import com.osudroid.beatmaplisting.mirrors.BeatmapMirrorSearchRequestModel.OrderType
import com.osudroid.beatmaplisting.mirrors.BeatmapMirrorSearchRequestModel.SortType
import com.osudroid.online.httpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.client.plugins.ClientRequestException

/**
 * What the listing searches for.
 *
 * @property status The status of the sets, null for any.
 */
data class BeatmapSearch(
    val query: String = "",
    val sort: SortType = SortType.RankedDate,
    val order: OrderType = OrderType.Descending,
    val status: RankedStatus? = null
)

/**
 * Where the listing finds beatmap sets, a page at a time.
 */
fun interface BeatmapSearchSource {

    /**
     * Returns [limit] sets at most matching [search], skipping the first [offset] ones. It throws when
     * the search fails.
     */
    suspend fun search(search: BeatmapSearch, offset: Int, limit: Int): List<BeatmapSetModel>

    /**
     * The set [link] opens, its osu!standard beatmaps alone, or null if it isn't found. It throws when the lookup
     * fails otherwise.
     */
    suspend fun lookup(link: BeatmapLink): BeatmapSetModel? = null
}

/**
 * Searches the selected [BeatmapMirror].
 */
object MirrorSearchSource : BeatmapSearchSource {

    override suspend fun search(search: BeatmapSearch, offset: Int, limit: Int): List<BeatmapSetModel> {
        val mirror = BeatmapMirror.selected
        val url = mirror.search.request(search.query, offset, limit, search.sort, search.order, search.status)

        val response = httpClient.get(url) {
            header(HttpHeaders.UserAgent, MIRROR_USER_AGENT)
        }

        return mirror.search.response(response)
    }

    override suspend fun lookup(link: BeatmapLink): BeatmapSetModel? {
        val lookup = BeatmapMirror.selected.lookup

        return try {
            when (link) {
                is BeatmapLink.Beatmap -> lookup.beatmap(link.beatmapId)
                is BeatmapLink.BeatmapSet -> lookup.beatmapSet(link.beatmapSetId)
            }
        } catch (e: ClientRequestException) {
            if (e.response.status == HttpStatusCode.NotFound) null else throw e
        }
    }
}
