package com.osudroid.beatmaplisting

import com.osudroid.beatmaps.RankedStatus
import com.osudroid.beatmaplisting.mirrors.MirrorBeatmapOfSet
import com.osudroid.beatmaplisting.mirrors.MirrorBeatmapSet
import com.osudroid.beatmaplisting.mirrors.MirrorBeatmapWithSet
import com.osudroid.online.NetworkJson
import org.junit.Assert.assertEquals
import org.junit.Test

class MirrorLookupTest {

    private fun beatmap(id: Long, mode: Int, stars: Double) = """
        {"id": $id, "version": "v$id", "difficulty_rating": $stars, "ar": 9, "cs": 4, "drain": 5, "accuracy": 8,
         "bpm": 180, "hit_length": 90, "count_circles": 1, "count_sliders": 2, "count_spinners": 0,
         "mode": "x", "mode_int": $mode, "checksum": "md5-$id", "beatmapset_id": 7}
    """

    private val set = """
        {"id": 7, "title": "t", "title_unicode": "t", "artist": "a", "artist_unicode": "a", "ranked": 1,
         "creator": "c", "video": false, "unknown": [1, 2],
         "beatmaps": [${beatmap(2, 0, 5.0)}, ${beatmap(3, 1, 3.0)}, ${beatmap(4, 0, 2.0)}]}
    """

    @Test
    fun `a set keeps its osu!standard beatmaps alone, easiest first`() {
        val model = NetworkJson.decodeFromString<MirrorBeatmapSet>(set).toModel(null)

        assertEquals(listOf(4L, 2L), model.beatmaps.map { it.id })
        assertEquals(mapOf("md5-4" to RankedStatus.Ranked, "md5-2" to RankedStatus.Ranked), model.statusesByMD5)
    }

    @Test
    fun `a beatmap of catboy's lookup has its set`() {
        val beatmap = NetworkJson.decodeFromString<MirrorBeatmapWithSet>("""{"id": 2, "mode_int": 0, "set": $set}""")

        assertEquals(7L, beatmap.set.id)
    }

    @Test
    fun `a beatmap of osu direct's lookup tells its set`() {
        assertEquals(7L, NetworkJson.decodeFromString<MirrorBeatmapOfSet>(beatmap(2, 0, 5.0)).beatmapSetId)
    }
}
