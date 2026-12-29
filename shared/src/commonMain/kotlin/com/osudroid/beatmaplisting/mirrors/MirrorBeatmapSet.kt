package com.osudroid.beatmaplisting.mirrors

import com.osudroid.beatmaps.RankedStatus
import com.osudroid.beatmaplisting.BeatmapModel
import com.osudroid.beatmaplisting.BeatmapSetModel
import com.osudroid.beatmaplisting.OnlineBeatmap
import com.osudroid.beatmaplisting.OnlineBeatmapId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.osudroid.beatmaplisting.MIRROR_USER_AGENT
import com.osudroid.online.httpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders

/**
 * A beatmap set of a mirror's search, in the shape of the osu! API v2 that the mirrors answer in.
 */
@Serializable
internal class MirrorBeatmapSet(
    val id: Long,
    val title: String,
    @SerialName("title_unicode") val titleUnicode: String,
    val artist: String,
    @SerialName("artist_unicode") val artistUnicode: String,
    val ranked: Int,
    val creator: String,
    val video: Boolean,
    val covers: Covers? = null,
    val beatmaps: List<Beatmap>,
) {

    @Serializable
    class Covers(val card: String? = null)

    @Serializable
    class Beatmap(
        val id: Long,
        val version: String,
        @SerialName("difficulty_rating") val difficultyRating: Double,
        val ar: Double,
        val cs: Double,
        val drain: Double,
        val accuracy: Double,
        val bpm: Double,
        @SerialName("hit_length") val hitLength: Long,
        @SerialName("count_circles") val countCircles: Int,
        @SerialName("count_sliders") val countSliders: Int,
        @SerialName("count_spinners") val countSpinners: Int,
        @SerialName("mode_int") val modeInt: Int = 0,
        val checksum: String? = null,
    )

    fun toModel(thumbnail: String?) = BeatmapSetModel(
        id = id,
        title = title,
        titleUnicode = titleUnicode,
        artist = artist,
        artistUnicode = artistUnicode,
        status = RankedStatus.valueOf(ranked),
        creator = creator,
        hasVideo = video,
        thumbnail = thumbnail,
        // osu!standard's alone.
        beatmaps = beatmaps.filter { it.modeInt == 0 }.map {
            BeatmapModel(
                id = it.id,
                version = it.version,
                starRating = it.difficultyRating,
                ar = it.ar,
                cs = it.cs,
                hp = it.drain,
                od = it.accuracy,
                bpm = it.bpm,
                lengthSec = it.hitLength,
                circleCount = it.countCircles,
                sliderCount = it.countSliders,
                spinnerCount = it.countSpinners,
                md5 = it.checksum,
            )
        }.sortedBy(BeatmapModel::starRating),
    )
}


/**
 * A beatmap of a mirror's lookup, with its set: catboy's.
 */
@Serializable
internal class MirrorBeatmapWithSet(val set: MirrorBeatmapSet)

/**
 * A beatmap of a mirror's lookup, telling its set: osu.direct's.
 */
@Serializable
internal class MirrorBeatmapOfSet(@SerialName("beatmapset_id") val beatmapSetId: Long)

/**
 * A beatmap of a mirror's lookup, telling its current version.
 */
@Serializable
internal class MirrorBeatmapVersion(
    val id: Long,
    @SerialName("beatmapset_id") val beatmapSetId: Long,
    val version: String,
    val checksum: String,
    val ranked: Int
) {
    fun toModel() = OnlineBeatmap(OnlineBeatmapId(id, beatmapSetId), version, checksum, RankedStatus.valueOf(ranked))
}

/**
 * The current version of the beatmaps of a set, of a mirror's lookup.
 */
@Serializable
internal class MirrorBeatmapSetVersions(val beatmaps: List<MirrorBeatmapVersion>)

/**
 * Requests [url] of a mirror, read as [T].
 */
internal suspend inline fun <reified T> mirrorGet(url: String): T =
    httpClient.get(url) { header(HttpHeaders.UserAgent, MIRROR_USER_AGENT) }.body()
