package com.osudroid.data

import com.osudroid.beatmaps.RankedStatus
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Upsert

/**
 * What a mirror told of a beatmap of the library, kept by its MD5 so that it outlives the beatmap being
 * imported or parsed again. See [com.osudroid.beatmaplisting.BeatmapStatusChecker].
 */
@Entity
data class StoredBeatmapStatus(

    /**
     * The MD5 of the beatmap.
     */
    @PrimaryKey
    val md5: String,

    /**
     * The [RankedStatus.value], or null if the mirrors don't know the beatmap, e.g. one never submitted.
     */
    val status: Int?,

    /**
     * The MD5 of the beatmap's current version, null if the mirrors don't know it.
     */
    val currentMD5: String?,

    /**
     * When the mirrors were asked, in milliseconds since the epoch.
     */
    val checkedAt: Long

) {

    /**
     * The status, or null if the mirrors don't know the beatmap.
     */
    val rankedStatus
        get() = status?.let(RankedStatus::valueOf)

    /**
     * Whether the beatmap isn't its current version: it was updated since, or edited.
     */
    val isOutdated
        get() = currentMD5 != null && currentMD5 != md5
}

@Dao interface IBeatmapStatusDAO {

    @Query("SELECT * FROM StoredBeatmapStatus WHERE md5 IN (:md5s)")
    suspend fun get(md5s: List<String>): List<StoredBeatmapStatus>

    @Upsert
    suspend fun upsertAll(statuses: List<StoredBeatmapStatus>)
}

/**
 * What's shown of a beatmap set, or of a beatmap alone, from what the mirrors told of its beatmaps.
 *
 * @property status The status, null if the mirrors know none of the beatmaps.
 * @property hasUpdate Whether a beatmap isn't its current version.
 */
data class BeatmapSetStatus(val status: RankedStatus?, val hasUpdate: Boolean) {

    companion object {

        /**
         * The status of [beatmaps] given what's known of them by MD5, null while there's nothing to tell.
         */
        fun of(beatmaps: List<BeatmapInfo>, known: Map<String, StoredBeatmapStatus>): BeatmapSetStatus? {
            val statuses = beatmaps.mapNotNull { known[it.md5] }
            // A difficulty added to a set isn't known, the others tell the set's status.
            val status = statuses.firstNotNullOfOrNull { it.rankedStatus }

            if (statuses.isEmpty() || (status == null && statuses.size < beatmaps.size)) {
                return null
            }
            return BeatmapSetStatus(status, statuses.any { it.isOutdated })
        }
    }
}
