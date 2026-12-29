package com.osudroid.beatmaplisting.mirrors

import com.osudroid.beatmaps.RankedStatus
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

import com.osudroid.beatmaplisting.BeatmapMirrorDownloadRequestModel
import com.osudroid.beatmaplisting.BeatmapMirrorLookupModel
import com.osudroid.beatmaplisting.BeatmapMirrorPreviewRequestModel
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.*
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.OrderType.Ascending
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.OrderType.Descending
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.Artist
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.BPM
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.DifficultyRating
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.FavouriteCount
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.HitLength
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.LastUpdated
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.PassCount
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.PlayCount
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.RankedDate
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.SubmittedDate
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.Title
import com.osudroid.beatmaplisting.BeatmapMirrorSearchRequestModel.SortType.TotalLength
import com.osudroid.beatmaplisting.BeatmapMirrorSearchResponseModel
import com.osudroid.beatmaplisting.BeatmapSetModel
import com.osudroid.beatmaplisting.OnlineBeatmap
import com.osudroid.beatmaplisting.OnlineBeatmapId

// API reference: https://dev.catboy.best/docs


class CatboySearchRequestModel : BeatmapMirrorSearchRequestModel {

    private fun SortType.parseToApi() = when (this) {
        Title -> "title"
        Artist -> "artist"
        BPM -> "beatmaps.bpm"
        DifficultyRating -> "beatmaps.difficulty_rating"
        HitLength -> "beatmaps.hit_length"
        PassCount -> "beatmaps.passcount"
        PlayCount -> "beatmaps.playcount"
        TotalLength -> "beatmaps.total_length"
        FavouriteCount -> "favourite_count"
        LastUpdated -> "last_updated"
        RankedDate -> "ranked_date"
        SubmittedDate -> "submitted_date"
    }

    private fun OrderType.parseToApi() = when (this) {
        Ascending -> "asc"
        Descending -> "desc"
    }

    override fun invoke(query: String, offset: Int, limit: Int, sort: SortType, order: OrderType, status: RankedStatus?): String {

        return URLBuilder("https://catboy.best/api/v2/search").apply {
            parameters.append("sort", "${sort.parseToApi()}:${order.parseToApi()}")
            if (status != null) {
                parameters.append("status", status.value.toString())
            }
            parameters.append("mode", "0")
            parameters.append("query", query)
            parameters.append("limit", limit.toString())
            parameters.append("offset", offset.toString())
        }.buildString()
    }
}


class CatboySearchResponseModel : BeatmapMirrorSearchResponseModel {
    override suspend fun invoke(response: HttpResponse): MutableList<BeatmapSetModel> =
        response.body<List<MirrorBeatmapSet>>().mapTo(mutableListOf()) { it.toModel() }.filterTo(mutableListOf()) { it.beatmaps.isNotEmpty() }
}

// Catboy's sets have no covers: osu!'s are used.
private fun MirrorBeatmapSet.toModel() = toModel(thumbnail = "https://assets.ppy.sh/beatmaps/$id/covers/card.jpg")


class CatboyLookupModel : BeatmapMirrorLookupModel {
    override suspend fun beatmap(beatmapId: Long) =
        mirrorGet<MirrorBeatmapWithSet>("https://catboy.best/api/v2/b/$beatmapId").set.toModel()

    override suspend fun beatmapSet(beatmapSetId: Long) =
        mirrorGet<MirrorBeatmapSet>("https://catboy.best/api/v2/s/$beatmapSetId").toModel()

    // It has no request for several beatmaps: a set or a beatmap each, a few at a time.
    override suspend fun currentBeatmaps(ids: List<OnlineBeatmapId>) =
        requestEach(ids.map { it.setId }.distinct()) { mirrorGet<MirrorBeatmapSetVersions>("https://catboy.best/api/v2/s/$it").beatmaps }

    override suspend fun beatmapsByMD5(md5s: List<String>) =
        requestEach(md5s) { listOf(mirrorGet<MirrorBeatmapVersion>("https://catboy.best/api/v2/md5/$it")) }

    private suspend fun <T> requestEach(items: List<T>, request: suspend (T) -> List<MirrorBeatmapVersion>): List<OnlineBeatmap> =
        items.chunked(PARALLEL_REQUESTS).flatMap { chunk ->
            coroutineScope { chunk.map { async { requestOrEmpty { request(it) } } }.awaitAll() }.flatten()
        }.map { it.toModel() }

    private suspend fun <T> requestOrEmpty(request: suspend () -> List<T>): List<T> = try {
        request()
    } catch (e: ClientRequestException) {
        if (e.response.status == HttpStatusCode.NotFound) emptyList() else throw e
    }

    private companion object {
        const val PARALLEL_REQUESTS = 8
    }
}


class CatboyDownloadRequestModel : BeatmapMirrorDownloadRequestModel {
    override fun invoke(beatmapSetId: Long, withVideo: Boolean): String {
        return "https://catboy.best/d/$beatmapSetId"
    }
}


class CatboyPreviewRequestModel : BeatmapMirrorPreviewRequestModel {
    override fun invoke(beatmapId: Long): String {
        return "https://catboy.best/preview/audio/$beatmapId"
    }
}
