package com.osudroid.ui.test

import com.osudroid.mods.implementations.ModDoubleTime
import com.osudroid.mods.implementations.ModHardRock
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.beatmaps.RankedStatus
import com.osudroid.mods.ModHashMap
import com.osudroid.beatmaplisting.BeatmapModel as ListingBeatmap
import com.osudroid.beatmaplisting.BeatmapSetModel as ListingSet
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetInfo
import com.osudroid.data.ModPreset
import com.osudroid.data.StoredScore
import com.osudroid.multiplayer.api.model.PlayerStatus
import com.osudroid.multiplayer.api.model.RoomBeatmap
import com.osudroid.multiplayer.api.model.RoomMods
import com.osudroid.multiplayer.api.model.RoomPlayer
import com.reco1l.verktex.Platform
import kotlin.random.Random
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import kotlin.time.Clock

/**
 * Made up data for the UI tests, so components can be tried without a library, scores or a server.
 *
 * The beatmaps are copies of one real beatmap (`assets/test/beatmap.osu`) with made up metadata, so
 * they can be played, see [TestGameContext].
 */
object TestData {

    /**
     * Prefix of the directories of the sample beatmap sets, so they never match a real one.
     */
    private const val DIRECTORY_PREFIX = "uitest-"

    /**
     * The audio file of every beatmap, an empty one: songs are played by a [FakeMusicService].
     */
    const val AUDIO_FILENAME = "audio.mp3"

    /**
     * The background of every sample beatmap, a gradient of its set's colors ([backgroundFile]).
     */
    const val BACKGROUND_FILENAME = "background.bmp"

    // The beatmap every sample beatmap is a copy of.
    private val template by lazy {
        Platform.provider.read("test/beatmap.osu", isExternal = false)?.decodeToString()
            ?: error("The test beatmap (assets/test/beatmap.osu) is missing")
    }

    private val TITLES = listOf("Blue Zenith", "Adventure", "Crystallized", "Freedom Dive", "Galaxy Collapse",
        "Harumachi Clover", "Kimi no Bouken", "Lagtrain", "Night of Knights", "Odoru Mizu", "Padoru", "Quaoar",
        "Rainbow Tylenol", "Snow Halation", "Teo", "Uta", "Valsinas", "World's End Dancehall", "Xeroa", "Yomi Yori",
        "Zen Zen Zense")

    private val VERSIONS = listOf("Easy", "Normal", "Hard", "Insane", "Expert", "Extra")

    private val PLAYERS = listOf("Rei", "Asuka", "Shinji", "Misato", "Kaworu", "Toji", "Kensuke", "Mari")


    /**
     * Beatmap sets with made up metadata, always the same ones.
     */
    fun beatmapSets(): List<BeatmapSetInfo> {
        val random = Random(727)

        return TITLES.mapIndexed { index, title ->
            val count = random.nextInt(1, VERSIONS.size + 1)
            // A folder, in the cache folder, rather than a set of the file store, see LibraryFiles.beatmapSetFile.
            val directory = (Platform.storage.cacheDirectory / "$DIRECTORY_PREFIX$index $title").toString()

            BeatmapSetInfo(index + 1, directory, VERSIONS.take(count).mapIndexed { difficulty, version ->
                beatmap(directory, index + 1, title, version, stars = difficulty * 1.3f + random.nextFloat() + 1f)
            })
        }
    }

    /**
     * Local scores on [beatmap], best first.
     */
    fun scores(beatmap: BeatmapInfo): List<StoredScore> {
        val random = Random(beatmap.md5.hashCode())

        return PLAYERS.shuffled(random).take(random.nextInt(3, PLAYERS.size)).mapIndexed { index, player ->
            val misses = index + random.nextInt(0, 3)
            val hit100 = index * 4 + random.nextInt(0, 10)

            StoredScore(
                beatmapMD5 = beatmap.md5,
                playerName = player,
                replayFilename = "",
                mods = if (index % 3 == 0) ModHashMap().apply { put(ModHidden::class) }.serializeMods() else "[]",
                score = 10_000_000L - index * 650_000L - random.nextLong(0, 100_000),
                maxCombo = 900 - index * 70,
                mark = listOf("XH", "SH", "A", "B", "C", "D")[index.coerceAtMost(5)],
                hit300k = 120,
                hit300 = 700 - hit100 - misses,
                hit100k = 10,
                hit100 = hit100,
                hit50 = index,
                misses = misses,
                time = Clock.System.now().toEpochMilliseconds() - index * 86_400_000L,
                sliderHeadHits = null,
                sliderTickHits = null,
                sliderRepeatHits = null,
                sliderEndHits = null
            )
        }
    }

    /**
     * Mod presets shown by the mod menu.
     */
    fun modPresets() = listOf(
        ModPreset(name = "HDHR", serializedMods = ModHashMap().apply {
            put(ModHidden::class)
            put(ModHardRock::class)
        }.serializeMods()),
        ModPreset(name = "Speed", serializedMods = ModHashMap().apply { put(ModDoubleTime::class) }.serializeMods()),
    )

    /**
     * A player of a multiplayer room.
     */
    fun roomPlayer(id: Long, status: PlayerStatus = PlayerStatus.NotReady) = RoomPlayer(
        id = id,
        // The id of the guest is negative.
        name = PLAYERS[id.mod(PLAYERS.size)],
        rank = (id * 137).mod(10_000) + 1,
        status = status,
        team = null,
        mods = RoomMods()
    )

    /**
     * The room representation of [beatmap].
     */
    fun roomBeatmap(beatmap: BeatmapInfo) = RoomBeatmap(
        md5 = beatmap.md5,
        title = beatmap.titleUnicode,
        artist = beatmap.artistUnicode,
        creator = beatmap.creator,
        version = beatmap.version
    )


    /**
     * The `.osu` file of [beatmap]: the test beatmap with the metadata of [beatmap].
     */
    fun beatmapFile(beatmap: BeatmapInfo) = beatmapFile(beatmap.title, beatmap.version)

    private fun beatmapFile(title: String, version: String): ByteString {
        val metadata = mapOf("Title" to title, "Artist" to ARTIST, "Creator" to CREATOR, "Version" to version)

        return template.split('\n').joinToString("\n") { line ->
            val key = line.substringBefore(':', "")
            val value = metadata[key] ?: return@joinToString line
            // The line ending is kept, the file's are CRLF.
            "$key:$value" + if (line.endsWith('\r')) "\r" else ""
        }.encodeUtf8()
    }

    /**
     * The background of the set [title]: a diagonal gradient between two colors of its own, as an uncompressed BMP,
     * which every platform decodes and common code can write.
     */
    fun backgroundFile(title: String): ByteArray {
        val width = 320
        val height = 180
        val rowSize = (width * 3 + 3) / 4 * 4
        val pixelsSize = rowSize * height
        val bytes = ByteArray(54 + pixelsSize)

        fun putInt(offset: Int, value: Int) {
            for (i in 0 until 4) bytes[offset + i] = (value shr (8 * i)).toByte()
        }
        fun putShort(offset: Int, value: Int) {
            bytes[offset] = value.toByte()
            bytes[offset + 1] = (value shr 8).toByte()
        }

        // The file header, then a BITMAPINFOHEADER: 24 bits a pixel, uncompressed, rows from the bottom.
        bytes[0] = 'B'.code.toByte()
        bytes[1] = 'M'.code.toByte()
        putInt(2, bytes.size)
        putInt(10, 54)
        putInt(14, 40)
        putInt(18, width)
        putInt(22, height)
        putShort(26, 1)
        putShort(28, 24)
        putInt(34, pixelsSize)

        val random = Random(title.hashCode())
        val from = hueColor(random.nextFloat())
        val to = hueColor(random.nextFloat())

        for (y in 0 until height) {
            for (x in 0 until width) {
                val t = (x.toFloat() / width + (height - 1 - y).toFloat() / height) / 2f
                val offset = 54 + y * rowSize + x * 3
                // BGR.
                for (channel in 0 until 3) {
                    val value = from[2 - channel] + (to[2 - channel] - from[2 - channel]) * t
                    bytes[offset + channel] = (value * 255f).toInt().toByte()
                }
            }
        }
        return bytes
    }

    // A saturated color of [hue] (0 to 1), its channels from 0 to 1.
    private fun hueColor(hue: Float): FloatArray {
        val h = hue * 6f
        val x = 1f - kotlin.math.abs(h % 2f - 1f)
        val (r, g, b) = when (h.toInt()) {
            0 -> Triple(1f, x, 0f)
            1 -> Triple(x, 1f, 0f)
            2 -> Triple(0f, 1f, x)
            3 -> Triple(0f, x, 1f)
            4 -> Triple(x, 0f, 1f)
            else -> Triple(1f, 0f, x)
        }
        // Darker than pure, as backgrounds are.
        return floatArrayOf(0.25f + r * 0.6f, 0.25f + g * 0.6f, 0.25f + b * 0.6f)
    }

    private fun beatmap(directory: String, setId: Int, title: String, version: String, stars: Float) = BeatmapInfo(
        filename = "$version.osu",
        md5 = beatmapFile(title, version).md5().hex(),
        id = null,
        audioFilename = AUDIO_FILENAME,
        backgroundFilename = BACKGROUND_FILENAME,
        setDirectory = directory,
        setId = setId,
        title = title,
        titleUnicode = title,
        artist = ARTIST,
        artistUnicode = ARTIST,
        creator = CREATOR,
        version = version,
        tags = "",
        source = "",
        dateImported = 0,
        approachRate = 9f,
        overallDifficulty = 8f,
        circleSize = 4f,
        hpDrainRate = 5f,
        droidStarRating = stars,
        standardStarRating = stars,
        bpmMax = 180f,
        bpmMin = 180f,
        mostCommonBPM = 180f,
        length = 120000,
        previewTime = -1,
        hitCircleCount = 300,
        spinnerCount = 2,
        sliderCount = 200,
        maxCombo = 900,
        epilepsyWarning = false
    )


    /**
     * Sets as a mirror would list them, [count] of them from [offset], always the same ones: with every
     * status, from 1 to 20 difficulties, some with a video. They have no cover.
     */
    fun listingSets(offset: Int = 0, count: Int = 50): List<ListingSet> = (offset until offset + count).map { index ->
        val random = Random(index)
        val title = TITLES[index % TITLES.size]

        val beatmaps = List(if (index % 7 == 0) 20 else 1 + random.nextInt(8)) { i ->
            ListingBeatmap(
                id = index * 100L + i,
                version = VERSIONS[i % VERSIONS.size] + if (i >= VERSIONS.size) " ${i / VERSIONS.size + 1}" else "",
                starRating = 1.0 + i * 0.8 + random.nextDouble() * 0.5,
                ar = 5.0 + i * 0.5,
                cs = 4.0,
                hp = 5.5,
                od = 6.0 + i * 0.4,
                bpm = 120.0 + random.nextInt(100),
                lengthSec = 60L + random.nextInt(4000),
                circleCount = 100 + random.nextInt(500),
                sliderCount = 50 + random.nextInt(300),
                spinnerCount = random.nextInt(4)
            )
        }.sortedBy { it.starRating }

        ListingSet(
            id = 1000L + index,
            title = title,
            titleUnicode = title,
            artist = ARTIST,
            artistUnicode = ARTIST,
            status = RankedStatus.entries[index % RankedStatus.entries.size],
            creator = CREATOR,
            thumbnail = null,
            beatmaps = beatmaps,
            hasVideo = index % 3 == 0
        )
    }


    private const val ARTIST = "Artist"
    private const val CREATOR = "Mapper"
}
