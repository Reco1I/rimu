package com.osudroid.data

import androidx.room3.ColumnInfo
import androidx.room3.Relation
import kotlin.jvm.JvmName

/**
 * Defines a beatmap set, they're virtually created by the database using DISTINCT operation. This means it doesn't have
 * a table.
 */
data class BeatmapSetInfo(

    /**
     * The ID.
     */
    @ColumnInfo(name = "setId")
    val id: Int?,

    /**
     * Its name in the library, see [StoredBeatmapSet.directory].
     */
    @ColumnInfo(name = "setDirectory")
    val directory: String,

    /**
     * The list of beatmaps.
     */
    @Relation(parentColumns = ["setDirectory"], entityColumns = ["setDirectory"])
    val beatmaps: List<BeatmapInfo>

) {

    /**
     * The beatmap set size.
     */
    val count
        get() = beatmaps.size


    /**
     * Get a beatmap from its index.
     */
    @JvmName("getBeatmap")
    operator fun get(index: Int): BeatmapInfo {
        return beatmaps[index]
    }

}