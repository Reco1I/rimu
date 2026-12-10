package com.osudroid.beatmaplisting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BeatmapLinkTest {

    @Test
    fun `beatmap links open the set of the beatmap`() {
        assertEquals(BeatmapLink.Beatmap(2101856), BeatmapLink.parse("osu://b/2101856"))
    }

    @Test
    fun `beatmap set and download links open the set`() {
        assertEquals(BeatmapLink.BeatmapSet(1004248), BeatmapLink.parse("osu://s/1004248"))
        assertEquals(BeatmapLink.BeatmapSet(1004248), BeatmapLink.parse("osu://dl/1004248"))
    }

    @Test
    fun `what follows the id is ignored`() {
        assertEquals(BeatmapLink.BeatmapSet(1), BeatmapLink.parse("osu://s/1/"))
        assertEquals(BeatmapLink.BeatmapSet(1), BeatmapLink.parse("osu://s/1/extra"))
        assertEquals(BeatmapLink.Beatmap(1), BeatmapLink.parse("osu://b/1?mode=0"))
        assertEquals(BeatmapLink.Beatmap(1), BeatmapLink.parse("osu://b/1#osu"))
    }

    @Test
    fun `links are read whatever their case`() {
        assertEquals(BeatmapLink.Beatmap(1), BeatmapLink.parse("OSU://B/1"))
        assertEquals(BeatmapLink.BeatmapSet(1), BeatmapLink.parse("osu://DL/1"))
    }

    @Test
    fun `malformed links are refused`() {
        assertNull(BeatmapLink.parse("osu://b/"))
        assertNull(BeatmapLink.parse("osu://b/0"))
        assertNull(BeatmapLink.parse("osu://b/-1"))
        assertNull(BeatmapLink.parse("osu://b/abc"))
        assertNull(BeatmapLink.parse("osu://b/1abc"))
        assertNull(BeatmapLink.parse("osu://b/99999999999999999999"))
        assertNull(BeatmapLink.parse("osu://u/1"))
        assertNull(BeatmapLink.parse("https://osu.ppy.sh/b/1"))
        assertNull(BeatmapLink.parse("osu:/b/1"))
    }
}
