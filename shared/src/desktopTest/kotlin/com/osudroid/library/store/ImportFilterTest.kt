package com.osudroid.library.store

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportFilterTest {

    @Test
    fun testSkinsKeepWhatTheGameReads() {
        val entries = mapOf(
            "skin.ini" to "[Fonts]\nHitCirclePrefix: fonts/circle\nScorePrefix: score\n",
            "hitcircle.png" to "",
            "HitCircleOverlay@2x.png" to "",
            "sliderb0.png" to "",
            "sliderb-1.png" to "",
            "hit300k-12.png" to "",
            "selection-mod-hidden.png" to "",
            "fonts/circle-0.png" to "",
            "fonts/circle-x.png" to "",
            "score-percent@2x.png" to "",
            "normal-hitclap.wav" to "",
            "combobreak.ogg" to "",
            // Unused by the game.
            "ranking-panel.png" to "",
            "fonts/other-0.png" to "",
            "readme.txt" to "",
            "Thumbs.db" to "",
            "taiko-drum-inner.png" to "",
            "extras/hitcircle.png" to "",
        )

        val kept = ImportFilter.skinFiles(entries.keys) { entries[it] }

        assertEquals(
            setOf(
                "skin.ini", "hitcircle.png", "HitCircleOverlay@2x.png", "sliderb0.png", "sliderb-1.png",
                "hit300k-12.png", "selection-mod-hidden.png", "fonts/circle-0.png", "fonts/circle-x.png",
                "score-percent@2x.png", "normal-hitclap.wav", "combobreak.ogg"
            ),
            kept
        )
    }

    @Test
    fun testBeatmapSetsKeepTheirFilesTheirSkinAndTheirStoryboard() {
        val osu = """
            osu file format v14

            [General]
            AudioFilename: Audio.mp3

            [Events]
            0,0,"bg.jpg",0,0
            Sprite,Background,Centre,"sb/sprite.png",320,240

            [HitObjects]
            256,192,1000,1,0,0:0:0:0:custom.wav
            100,100,2000,2,0,B|200:200,1,100,2|0,0:0|0:0,0:0:0:0:
        """.trimIndent()

        val entries = mapOf(
            "Artist - Title (Mapper) [Hard].osu" to osu,
            "Artist - Title (Mapper).osb" to "[Events]\nSample,0,0,\"sb/whoosh.ogg\",100\n",
            "audio.mp3" to "",
            "BG.jpg" to "",
            "sb/sprite.png" to "",
            "sb/whoosh.ogg" to "",
            "custom.wav" to "",
            "hitcircle.png" to "",
            "soft-hitwhistle3.wav" to "",
            // Unused by the game.
            "unused.png" to "",
            "old background.jpg" to "",
            "project.psd" to "",
        )

        val kept = ImportFilter.beatmapSetFiles(entries.keys) { entries[it] }

        assertEquals(
            setOf(
                "Artist - Title (Mapper) [Hard].osu", "Artist - Title (Mapper).osb", "audio.mp3", "BG.jpg",
                "sb/sprite.png", "sb/whoosh.ogg", "custom.wav", "hitcircle.png", "soft-hitwhistle3.wav"
            ),
            kept
        )
    }

    @Test
    fun testSetsWithAStoryboardNotUnderstoodKeepEveryMediaFile() {
        val osb = "[Events]\nSprite,Background,Centre,\"${'$'}missing/a.png\",320,240\n"
        val entries = mapOf("map.osb" to osb, "a.png" to "", "loop.ogg" to "", "clip.mp4" to "", "notes.txt" to "")

        assertEquals(setOf("map.osb", "a.png", "loop.ogg", "clip.mp4"), ImportFilter.beatmapSetFiles(entries.keys) { entries[it] })
    }

    @Test
    fun testTheFolderEveryEntryIsInIsStripped() {
        assertEquals(
            mapOf("skin.ini" to "My Skin/skin.ini", "fonts/a.png" to "My Skin/fonts/a.png"),
            ImportFilter.withoutCommonFolder(listOf("My Skin/skin.ini", "My Skin/fonts/a.png"))
        )
        assertEquals(
            mapOf("skin.ini" to "skin.ini", "fonts/a.png" to "fonts/a.png"),
            ImportFilter.withoutCommonFolder(listOf("skin.ini", "fonts/a.png"))
        )
    }
}
