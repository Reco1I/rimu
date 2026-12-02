package ru.nsu.ccfit.zuev.osu.scoring

import com.osudroid.math.Vector2
import com.osudroid.mods.ModDoubleTime
import com.osudroid.mods.ModHardRock
import com.osudroid.mods.ModHidden
import com.osudroid.scoring.ScoreInfo
import com.osudroid.utils.ModHashMap
import com.osudroid.utils.BitSet
import java.io.File
import java.util.zip.GZIPInputStream
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayTest {

    private fun recordedReplay(): Replay {
        val replay = Replay(true)
        replay.setBeatmap("Artist - Title", "Hard", "0123456789abcdef0123456789abcdef")
        replay.setObjectCount(3)

        replay.addPress(100, Vector2(10f, 20f), 0)
        replay.addMove(150, Vector2(110f, 220f), 0)
        replay.addUp(200, 0)
        replay.addPress(300, Vector2(400f, 300f), 1)
        replay.addUp(350, 1)

        replay.addObjectResult(0, 12, null)
        replay.addObjectScore(0, ResultType.HIT300)
        replay.addObjectResult(1, -34, BitSet().also { it.set(0); it.set(3); it.set(64) })
        replay.addObjectScore(1, ResultType.HIT100)
        replay.addObjectScore(2, ResultType.MISS)

        replay.score = ScoreInfo(
            time = 1_700_000_000_123L,
            hit300k = 1,
            hit300 = 2,
            hit100k = 3,
            hit100 = 4,
            hit50 = 5,
            misses = 6,
            rawScore = 12_345_678_901L,
            maxCombo = 789,
            playerName = "player",
            mods = ModHashMap().apply {
                put(ModHardRock())
                put(ModHidden())
                put(ModDoubleTime())
            }
        )

        return replay
    }

    private fun saved(replay: Replay): File {
        val file = File.createTempFile("replay", Replay.FILE_EXTENSION)
        file.deleteOnExit()
        replay.save(file.path)
        return file
    }

    @Test
    fun testRoundTrip() {
        val recorded = recordedReplay()
        val file = saved(recorded)

        val loaded = Replay()
        loaded.setObjectCount(3)
        assertTrue(loaded.load(file.path, true))

        assertEquals(Replay.ReplayFormatVersion, loaded.replayVersion)
        assertEquals("Artist - Title", loaded.beatmapsetName)
        assertEquals("Hard", loaded.beatmapName)
        assertEquals("0123456789abcdef0123456789abcdef", loaded.md5)

        val stat = loaded.score!!
        assertEquals(1_700_000_000_123L, stat.time)
        assertEquals(1, stat.hit300k)
        assertEquals(2, stat.hit300)
        assertEquals(3, stat.hit100k)
        assertEquals(4, stat.hit100)
        assertEquals(5, stat.hit50)
        assertEquals(6, stat.misses)
        assertEquals(12_345_678_901L, stat.rawScore)
        assertEquals(789, stat.maxCombo)
        assertEquals("player", stat.playerName)
        assertEquals(file.name, stat.replayFilename)
        assertEquals(recorded.score!!.mods.serializeMods(), stat.mods.serializeMods())

        assertEquals(recorded.cursorMoves.size, loaded.cursorMoves.size)
        for (i in recorded.cursorMoves.indices) {
            val expected = recorded.cursorMoves[i]
            val actual = loaded.cursorMoves[i]
            assertEquals(expected.size, actual.size)

            for (j in 0 until expected.size) {
                val e = expected.movements[j]
                val a = actual.movements[j]
                assertEquals(e.time, a.time)
                assertEquals(e.touchType, a.touchType)

                if (e.touchType != TouchType.UP) {
                    // Positions are recorded and loaded in the playfield's coordinates.
                    assertEquals(e.x, a.x, 0f)
                    assertEquals(e.y, a.y, 0f)
                }
            }
        }

        val objects = loaded.objectData!!
        assertEquals(12.toShort(), objects[0]!!.accuracy)
        assertNull(objects[0]!!.tickSet)
        assertEquals(ResultType.HIT300.id, objects[0]!!.result)
        assertEquals((-34).toShort(), objects[1]!!.accuracy)
        assertEquals(BitSet().also { it.set(0); it.set(3); it.set(64) }, objects[1]!!.tickSet)
        assertEquals(ResultType.HIT100.id, objects[1]!!.result)
        assertEquals(ResultType.MISS.id, objects[2]!!.result)
    }

    @Test
    fun testLoadWithoutGameplayData() {
        val file = saved(recordedReplay())

        val loaded = Replay()
        assertTrue(loaded.load(file.path, false))
        assertEquals("Hard", loaded.beatmapName)
        assertEquals(789, loaded.score!!.maxCombo)
        assertTrue(loaded.cursorMoves.isEmpty())
    }

    @Test
    fun testReplayWithoutStatistics() {
        val recorded = recordedReplay()
        recorded.score = null
        val file = saved(recorded)

        val loaded = Replay()
        loaded.setObjectCount(3)
        assertTrue(loaded.load(file.path, true))
        assertNull(loaded.score)
        assertEquals(recorded.cursorMoves.size, loaded.cursorMoves.size)
    }

    @Test
    fun testFewerObjectsThanTheBeatmap() {
        val file = saved(recordedReplay())

        val loaded = Replay()
        loaded.setObjectCount(4)
        assertFalse(loaded.load(file.path, true))
    }

    @Test
    fun testRejectsOtherFiles() {
        // The start of a replay before version 10 (a zip with Java's object serialization), cut short.
        val legacy = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x08, 0x00, 0x08, 0x00, 0xAC.toByte(), 0xED.toByte(), 0x00, 0x05)
        assertFalse(Replay().load(Buffer().write(legacy), "legacy.odr", false))
        assertFalse(Replay().load(Buffer().writeUtf8("{}"), "empty.odr", false))
        assertFalse(Replay().load(Buffer(), "nothing.odr", false))
    }

    @Test
    fun testFileIsGzippedJson() {
        val bytes = saved(recordedReplay()).readBytes()
        assertEquals(0x1f.toByte(), bytes[0])
        assertEquals(0x8b.toByte(), bytes[1])

        val text = GZIPInputStream(bytes.inputStream()).reader().readText()
        assertTrue(text.startsWith("{\"version\":10,"))
    }

    @Test
    fun testLoadsUncompressedJson() {
        // The replays written before they were compressed.
        val text = GZIPInputStream(saved(recordedReplay()).inputStream()).reader().readText()

        val loaded = Replay()
        loaded.setObjectCount(3)
        assertTrue(loaded.load(Buffer().writeUtf8(text), "old.odr", true))
        assertEquals("Artist - Title", loaded.beatmapsetName)
        assertEquals(789, loaded.score!!.maxCombo)
        assertEquals(3, loaded.objectData!!.size)
    }

    @Test
    fun testReplayFilenames() {
        assertTrue(Replay.isReplayFilename("a${Replay.FILE_EXTENSION}"))
        assertTrue(Replay.isReplayFilename("a.ODR"))
        assertFalse(Replay.isReplayFilename("a.osz"))
    }
}
