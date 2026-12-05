package com.osudroid.replay

import com.reco1l.verktex.Logger
import com.osudroid.data.BeatmapInfo
import com.osudroid.utils.MD5Calculator
import com.osudroid.math.Vector2
import com.osudroid.resources.Res
import com.osudroid.scoring.ScoreInfo
import com.osudroid.utils.ModHashMap
import com.reco1l.verktex.Platform
import com.osudroid.utils.deserializeMods
import kotlin.jvm.JvmField
import kotlin.jvm.JvmOverloads
import kotlin.jvm.JvmStatic
import kotlin.math.max
import kotlin.math.min
import okio.use
import okio.IOException
import okio.Path.Companion.toPath
import okio.Source
import okio.ByteString.Companion.toByteString
import okio.buffer
import com.reco1l.verktex.io.gunzipped
import com.reco1l.verktex.io.gzipped
import com.reco1l.verktex.ui.toast.Toasts
import com.osudroid.utils.Utils
import kotlin.time.Clock

private const val TAG = "Replay"

class Replay @JvmOverloads constructor(allocateMoves: Boolean = false) {
    private var pointsSkipped = 0
    @JvmField
    var cursorMoves = ArrayList<MoveArray>()
    @JvmField
    var cursorIndex: IntArray
    @JvmField
    var lastMoveIndex: IntArray
    @JvmField
    var replayVersion = 0
    /**
     * The score the replay was played with, null for a replay without one (older than version 3).
     */
    var score: ScoreInfo? = null
    /**
     * Whether the replay was generated for the play, as Autoplay's is, rather than recorded: it's played as a replay
     * but finishes as a play, and nothing is saved of it.
     */
    var isGenerated = false

    var md5 = ""
        private set
    var beatmapName = ""
        private set
    var beatmapsetName = ""
        private set
    private var isSaving = false

    init {
        if (allocateMoves) {
            cursorMoves.add(MoveArray(200))
            cursorMoves.add(MoveArray(50))
            for (i in 2 until CursorCount) {
                cursorMoves.add(MoveArray(15))
            }
        }

        cursorIndex = IntArray(CursorCount)
        lastMoveIndex = IntArray(CursorCount)
        for (i in 0 until CursorCount) {
            cursorIndex[i] = 0
            lastMoveIndex[i] = -1
        }
    }

    fun setBeatmap(beatmapsetName: String, beatmapName: String, md5: String) {
        this.beatmapsetName = beatmapsetName
        this.md5 = md5
        this.beatmapName = beatmapName
    }

    fun addPress(timeMs: Int, pos: Vector2, pid: Int) {
        if (pid > cursorMoves.size || isSaving) return
        cursorMoves[pid].pushBack(this, timeMs, pos.x, pos.y, TouchType.DOWN)
    }

    fun addMove(timeMs: Int, pos: Vector2, pid: Int) {
        if (pid > cursorMoves.size || isSaving) return
        cursorMoves[pid].pushBack(this, timeMs, pos.x, pos.y, TouchType.MOVE)
    }

    fun addUp(timeMs: Int, pid: Int) {
        if (pid > cursorMoves.size || isSaving) return
        cursorMoves[pid].pushBack(timeMs, TouchType.UP)
    }

    fun save(filename: String) {
        isSaving = true

        for (i in cursorMoves.indices)
            Logger.i(TAG, "Replay contains " + cursorMoves[i].size + " moves for finger " + i)
        Logger.i(TAG, "Skipped " + pointsSkipped + " points")

        try {
            val stat = score
            val file = ReplayFile(
                version = ReplayFormatVersion,
                beatmapsetName = beatmapsetName,
                beatmapName = beatmapName,
                md5 = md5,
                stat = stat?.let {
                    ReplayStatistics(
                        time = it.time,
                        hit300k = it.hit300k,
                        hit300 = it.hit300,
                        hit100k = it.hit100k,
                        hit100 = it.hit100,
                        hit50 = it.hit50,
                        misses = it.misses,
                        totalScore = it.rawScore,
                        maxCombo = it.maxCombo,
                        playerName = it.playerName,
                        mods = ReplayJson.parseToJsonElement(it.mods.serializeMods()),
                    )
                },
                cursors = cursorMoves.map { it.toCursor() },
            )

            Platform.fileSystem.sink(filename.toPath()).gzipped().buffer().use {
                it.writeUtf8(ReplayJson.encodeToString(ReplayFile.serializer(), file))
            }
        } catch (e: IOException) {
            Logger.e(TAG, "IOException: " + e.message, e)
        } finally {
            isSaving = false
        }
    }

    fun load(replayFilePath: String, withGameplayData: Boolean): Boolean {
        val path = replayFilePath.toPath()

        val source = try {
            Platform.fileSystem.source(path)
        } catch (e: IOException) {
            Logger.e(TAG, "Cannot load replay: " + e.message, e)
            return false
        }

        return source.use { load(it, path.name, withGameplayData) }
    }

    fun load(source: Source, replayFilename: String, withGameplayData: Boolean): Boolean {
        try {
            val buffered = source.buffer()

            when {
                buffered.rangeEquals(0, GzipSignature) -> loadJson(buffered.gunzipped().buffer().readUtf8(), replayFilename, withGameplayData)
                LegacyReplay.isLegacy(buffered) -> loadLegacy(buffered, replayFilename, withGameplayData)
                // The JSON replays written before they were compressed, named .odr as osu!droid's.
                else -> loadJson(buffered.readUtf8(), replayFilename, withGameplayData)
            }
        } catch (e: Exception) {
            Toasts.showLong(Res.string.replay_corrupted)
            Logger.e(TAG, "Cannot load replay: " + e.message, e)
            return false
        }

        if (withGameplayData) {
            for (i in cursorMoves.indices)
                Logger.i(TAG, "Loaded " + cursorMoves[i].size + " moves for finger " + i)
        }

        return true
    }

    private fun loadJson(json: String, replayFilename: String, withGameplayData: Boolean) {
        val file = ReplayJson.decodeFromString(ReplayFile.serializer(), json)

        cursorMoves.clear()
        replayVersion = file.version
        beatmapsetName = file.beatmapsetName
        beatmapName = file.beatmapName
        md5 = file.md5

        val fileStat = file.stat
        if (fileStat != null) {
            score = ScoreInfo(
                replayFilename = replayFilename,
                beatmapMD5 = md5,
                time = fileStat.time,
                hit300k = fileStat.hit300k,
                hit300 = fileStat.hit300,
                hit100k = fileStat.hit100k,
                hit100 = fileStat.hit100,
                hit50 = fileStat.hit50,
                misses = fileStat.misses,
                rawScore = fileStat.totalScore,
                maxCombo = fileStat.maxCombo,
                playerName = fileStat.playerName,
                mods = deserializeMods(fileStat.mods.toString())
            )
        }

        if (withGameplayData) {
            cursorIndex = IntArray(file.cursors.size)
            lastMoveIndex = IntArray(file.cursors.size)

            for (i in file.cursors.indices) {
                cursorMoves.add(MoveArray.fromCursor(file.cursors[i]))
                cursorIndex[i] = 0
                lastMoveIndex[i] = -1
            }
        }
    }

    /*
        The versions of replays, for compatibility purposes.
        Version 4: Adds ExtraModString's save and load in save()/load()/loadInfo()
        Version 5: Changes coordinates to use the float primitive type
        Version 6: Removed accuracy and perfect, slider ends no longer give combo when not hit
        Version 7: Reworked mod storage to not serialize GameMod, object stacking behavior overhaul, device-independent
                   object scaling
        Version 8: Slider head hit window is extended to its 50 hit window;
                   score stored as raw totalScore instead of totalScoreWithMultiplier
        Version 9: score stored as long
        Version 10: stored as JSON (see ReplayFile) instead of Java's object serialization; older replays are still
                    read (see LegacyReplay), but never written
        Version 11: frames alone, as osu!lazer's: the results of the objects aren't recorded anymore, they're judged
                    again from the frames as the replay is watched; older replays' are ignored
     */

    class ReplayMovement {
        var time = 0
            internal set
        var x = 0f
            internal set
        var y = 0f
            internal set
        var touchType: TouchType? = null
            internal set
    }

    class MoveArray(startSize: Int) {
        @JvmField
        var movements: Array<ReplayMovement>
        @JvmField
        var size = 0
        @JvmField
        var allocated = startSize

        init {
            @Suppress("UNCHECKED_CAST")
            movements = arrayOfNulls<ReplayMovement>(allocated) as Array<ReplayMovement>
        }

        fun reallocate(newSize: Int) {
            if (newSize <= allocated) return
            @Suppress("UNCHECKED_CAST")
            val newMovements = arrayOfNulls<ReplayMovement>(newSize) as Array<ReplayMovement>
            movements.copyInto(newMovements, 0, 0, size)
            movements = newMovements
            allocated = newSize
        }

        fun checkNewPoint(px: Float, py: Float): Boolean {
            if (size < 2) return false

            val minusTwoMovement = movements[size - 2]
            val previousMovement = movements[size - 1]

            val tx = (px + minusTwoMovement.x) * 0.5f
            val ty = (py + minusTwoMovement.y) * 0.5f

            return (Utils.sqr(previousMovement.x - tx) + Utils.sqr(previousMovement.y - ty)) <= 25
        }

        fun pushBack(replay: Replay, time: Int, x: Float, y: Float, touchType: TouchType) {
            var idx = size
            if (touchType == TouchType.MOVE && checkNewPoint(x, y)) {
                idx = size - 1
                replay.pointsSkipped++
            } else {
                if (size + 1 >= allocated) {
                    reallocate((allocated * 3) / 2)
                }
                size++
            }
            val movement = ReplayMovement()
            movements[idx] = movement
            movement.time = time
            movement.x = x
            movement.y = y
            movement.touchType = touchType
        }

        /**
         * Adds a movement as it is, without merging it with the previous ones as [pushBack] does.
         */
        fun add(time: Int, x: Float, y: Float, touchType: TouchType) {
            if (size >= allocated) {
                reallocate(max(allocated * 3 / 2, allocated + 1))
            }
            val movement = ReplayMovement()
            movement.time = time
            movement.x = x
            movement.y = y
            movement.touchType = touchType
            movements[size++] = movement
        }

        fun pushBack(time: Int, touchType: TouchType) {
            if (size >= allocated) {
                reallocate((allocated * 3) / 2)
            }
            movements[size] = ReplayMovement()
            val movement = movements[size]
            movement.time = time
            movement.touchType = touchType
            size++
        }

        /**
         * The movements of this array, as a replay file stores them.
         */
        internal fun toCursor(): ReplayCursor {
            val time = IntArray(size)
            val x = FloatArray(size)
            val y = FloatArray(size)
            val type = ByteArray(size)

            for (i in 0 until size) {
                val movement = movements[i]
                time[i] = movement.time
                type[i] = movement.touchType!!.id
                if (movement.touchType != TouchType.UP) {
                    x[i] = movement.x
                    y[i] = movement.y
                }
            }

            return ReplayCursor(time, x, y, type)
        }

        companion object {
            /**
             * Reads the movements of a cursor of a replay file. Their positions stay in the playfield's coordinates
             * they were recorded in, in osu!pixels and not flipped by Hard Rock.
             */
            internal fun fromCursor(cursor: ReplayCursor): MoveArray {
                val size = cursor.time.size
                require(cursor.x.size == size && cursor.y.size == size && cursor.type.size == size) {
                    "The arrays of a cursor have different sizes"
                }

                val array = MoveArray(size)
                array.size = size
                for (i in 0 until size) {
                    val movement = ReplayMovement()
                    array.movements[i] = movement
                    movement.time = cursor.time[i]
                    movement.touchType = requireNotNull(TouchType.getByID(cursor.type[i])) { "Unknown touch type ${cursor.type[i]}" }
                    if (movement.touchType != TouchType.UP) {
                        movement.x = cursor.x[i]
                        movement.y = cursor.y[i]
                    }
                }

                return array
            }
        }
    }

    companion object {
        /**
         * The version replays are written in, see the versions above.
         */
        const val ReplayFormatVersion = 11

        /**
         * The extension of the replays rimu! writes: their JSON, compressed with gzip. osu!droid's
         * replays (`.odr`), and the JSON ones rimu! wrote before, are read too.
         */
        const val FILE_EXTENSION = ".rmr"

        /**
         * The extension of osu!droid's replays, which rimu! reads but doesn't write.
         */
        const val LEGACY_FILE_EXTENSION = ".odr"

        /**
         * Whether [filename] is named as a replay, one of rimu!'s or osu!droid's.
         */
        @JvmStatic
        fun isReplayFilename(filename: String) =
            filename.endsWith(FILE_EXTENSION, ignoreCase = true) || filename.endsWith(LEGACY_FILE_EXTENSION, ignoreCase = true)

        /**
         * The file name of a replay of [beatmapInfo] saved now, in the scores folder.
         */
        @JvmStatic
        fun newFilename(beatmapInfo: BeatmapInfo): String {
            val time = Clock.System.now().toEpochMilliseconds().toString()
            return MD5Calculator.getStringMD5(beatmapInfo.filename + time) +
                time.substring(0, min(3, time.length)) + FILE_EXTENSION
        }

        // The first bytes of gzip's streams.
        private val GzipSignature = byteArrayOf(0x1f, 0x8b.toByte()).toByteString()

        /**
         * The amount of cursors replays record, as many as the game tracks.
         */
        const val CursorCount = 10
    }
}
