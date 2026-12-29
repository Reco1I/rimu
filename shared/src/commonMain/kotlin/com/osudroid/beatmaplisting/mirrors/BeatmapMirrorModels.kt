package com.osudroid.beatmaplisting.mirrors

import com.osudroid.beatmaplisting.BeatmapLink
import com.osudroid.beatmaplisting.BeatmapSetModel
import com.osudroid.beatmaps.RankedStatus
import com.osudroid.resources.Res
import com.reco1l.verktex.localization.LocalizedString
import io.ktor.client.statement.HttpResponse



// Request

fun interface BeatmapMirrorSearchRequestModel {
    /**
     * @param query The search query.
     * @param offset The search result offset.
     */
    operator fun invoke(query: String, offset: Int, limit: Int, sort: SortType, order: OrderType, status: RankedStatus?): String

    /**
     * Sorting types availables by the osu!api.
     */
    enum class SortType(val description: LocalizedString) {
        Title(Res.string.beatmap_listing_sort_title),
        Artist(Res.string.beatmap_listing_sort_artist),
        BPM(Res.string.beatmap_listing_sort_bpm),
        DifficultyRating(Res.string.beatmap_listing_sort_difficulty_rating),
        HitLength(Res.string.beatmap_listing_sort_hit_length),
        PassCount(Res.string.beatmap_listing_sort_pass_count),
        PlayCount(Res.string.beatmap_listing_sort_play_count),
        TotalLength(Res.string.beatmap_listing_sort_total_length),
        FavouriteCount(Res.string.beatmap_listing_sort_favourite_count),
        LastUpdated(Res.string.beatmap_listing_sort_last_updated),
        RankedDate(Res.string.beatmap_listing_sort_ranked_date),
        SubmittedDate(Res.string.beatmap_listing_sort_submitted_date)
    }

    enum class OrderType(val description: LocalizedString) {
        Ascending(Res.string.beatmap_listing_order_ascending),
        Descending(Res.string.beatmap_listing_order_descending),
    }

}

fun interface BeatmapMirrorDownloadRequestModel {
    /**
     * @param beatmapSetId The beatmap set ID.
     * @param withVideo Whether to include the video in the download if available.
     */
    operator fun invoke(beatmapSetId: Long, withVideo: Boolean): String
}

fun interface BeatmapMirrorPreviewRequestModel {
    /**
     * @param beatmapId The beatmap ID.
     */
    operator fun invoke(beatmapId: Long): String
}


// Response

interface BeatmapMirrorSearchResponseModel {
    /**
     * Reads the beatmap sets of the response to a search.
     */
    suspend operator fun invoke(response: HttpResponse): MutableList<BeatmapSetModel>
}

/**
 * The user agent the mirrors are asked with.
 */
const val MIRROR_USER_AGENT = "Chrome/Android"


/**
 * The ids of a beatmap and of its set.
 */
data class OnlineBeatmapId(val id: Long, val setId: Long)

/**
 * What a mirror tells of the current version of a beatmap.
 */
data class OnlineBeatmap(val id: OnlineBeatmapId, val version: String, val md5: String, val status: RankedStatus)

/**
 * Looks up the beatmap set a [BeatmapLink] opens, and the current version of beatmaps. Each throws when the request fails, a
 * [io.ktor.client.plugins.ClientRequestException] of status 404 when the mirror doesn't have it.
 */
interface BeatmapMirrorLookupModel {

    /**
     * The set of the beatmap of id [beatmapId].
     */
    suspend fun beatmap(beatmapId: Long): BeatmapSetModel

    /**
     * The set of id [beatmapSetId].
     */
    suspend fun beatmapSet(beatmapSetId: Long): BeatmapSetModel

    /**
     * The current version of the beatmaps of [ids], at most [MAX_BEATMAPS] of them. The ones the mirror
     * doesn't have are left out, and there may be others of their sets.
     */
    suspend fun currentBeatmaps(ids: List<OnlineBeatmapId>): List<OnlineBeatmap>

    /**
     * The beatmaps whose files have these MD5s, at most [MAX_BEATMAPS] of them. The ones the mirror doesn't
     * have are left out.
     */
    suspend fun beatmapsByMD5(md5s: List<String>): List<OnlineBeatmap>

    companion object {
        /**
         * How many beatmaps can be asked for at once.
         */
        const val MAX_BEATMAPS = 100
    }
}
