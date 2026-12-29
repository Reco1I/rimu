@file:kotlin.jvm.JvmName("Scores")

package com.osudroid.data

import com.osudroid.mods.implementations.ModDifficultyAdjust
import com.osudroid.mods.deserializeMods
import com.osudroid.scoring.ScoreInfo
import com.osudroid.settings.GameFolders
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.scoring.ScoreMultiplierCalculator
import kotlin.math.roundToLong
import kotlin.jvm.JvmName
import kotlin.jvm.JvmOverloads


/**
 * A score as the database stores it, a row of its `ScoreInfo` table: the game reads it as a
 * [com.osudroid.scoring.ScoreInfo] ([toScoreInfo]).
 */
@Entity(
    tableName = "ScoreInfo",
    indices = [
        Index(name = "beatmapIdx", value = ["beatmapMD5"]),
    ]
)
data class StoredScore @JvmOverloads constructor(

    /**
     * The score ID.
     */
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /**
     * The MD5 hash of the beatmap.
     */
    val beatmapMD5: String,

    /**
     * The player name.
     */
    val playerName: String,

    /**
     * The replay file path.
     */
    var replayFilename: String,

    /**
     * The mods used.
     */
    var mods: String,

    /**
     * The total score.
     */
    val score: Long,

    /**
     * The maximum combo.
     */
    val maxCombo: Int,

    /**
     * The mark.
     */
    val mark: String,

    /**
     * The number of 300k hits.
     */
    val hit300k: Int,

    /**
     * The number of 300 hits.
     */
    val hit300: Int,

    /**
     * The number of 100k hits.
     */
    val hit100k: Int,

    /**
     * The number of 100 hits.
     */
    val hit100: Int,

    /**
     * The number of 50 hits.
     */
    val hit50: Int,

    /**
     * The number of misses.
     */
    val misses: Int,

    /**
     * The score date.
     */
    val time: Long,

    /**
     * The amount of slider heads that were hit.
     */
    var sliderHeadHits: Int?,

    /**
     * The amount of slider ticks that were hit.
     */
    var sliderTickHits: Int?,

    /**
     * The amount of slider repeats that were hit.
     */
    var sliderRepeatHits: Int?,

    /**
     * The amount of slider ends that were hit.
     */
    var sliderEndHits: Int?,

    /**
     * Whether this score's [score] still holds the score with the mods' multiplier and needs on-the-fly conversion
     * to the raw score once the beatmap is available.
     *
     * This flag is set during database migration when a score uses a mod that requires beatmap data (e.g.
     * [ModDifficultyAdjust]) and the beatmap was not present in the library at migration time. Call
     * [IScoreInfoDAO.migrateScores] whenever the beatmap becomes available to complete the conversion.
     */
    var needsScoreMigration: Boolean = false
) {

    /**
     * The replay file path.
     */
    val replayPath
        get() = "${GameFolders.scorePath}/$replayFilename"

    /**
     * The number of notes hit.
     */
    val notesHit
        get() = hit300 + hit100 + hit50 + misses

    /**
     * The accuracy.
     */
    val accuracy
        get() = if (notesHit == 0) 1f else (hit300 * 6f + hit100 * 2f + hit50) / (6f * notesHit)

    /**
     * Calculates the score of this [StoredScore] after applying score multipliers from [mods] and [BeatmapDifficulty].
     */
    fun calculateEffectiveScore(difficulty: BeatmapDifficulty): Long {
        // Pending-migration rows store total score with multipliers directly, so multiplying again would apply the
        // multiplier twice.
        if (needsScoreMigration) {
            return score
        }

        val modMap = deserializeMods(mods)

        return (score * ScoreMultiplierCalculator(difficulty).calculateFor(modMap.values)).roundToLong()
    }


    /**
     * The score as the game shows it: its mods migrated when the beatmap's original [difficulty] is given, and its
     * score with their multiplier.
     */
    @Throws(IllegalArgumentException::class)
    fun toScoreInfo(difficulty: BeatmapDifficulty? = null): ScoreInfo {
        val parsedMods = deserializeMods(mods)

        val info = ScoreInfo(
            playerName = playerName,
            beatmapMD5 = beatmapMD5,
            replayFilename = replayFilename,
            mods = if (difficulty != null) ScoreInfo.migratedMods(parsedMods, difficulty) else parsedMods,
            rawScore = score,
            // Pending-migration rows store the score with the multiplier already.
            hasFinalScore = needsScoreMigration,
            maxCombo = maxCombo,
            rank = mark,
            hit300k = hit300k,
            hit300 = hit300,
            hit100k = hit100k,
            hit100 = hit100,
            hit50 = hit50,
            misses = misses,
            time = time,
            sliderHeadHits = sliderHeadHits ?: -1,
            sliderTickHits = sliderTickHits ?: -1,
            sliderRepeatHits = sliderRepeatHits ?: -1,
            sliderEndHits = sliderEndHits ?: -1
        )

        return info.withScoreMultiplier(difficulty)
    }
}

@Dao
interface IScoreInfoDAO {

    @Query("SELECT * FROM ScoreInfo WHERE beatmapMD5 = :beatmapMD5")
    suspend fun getBeatmapScores(beatmapMD5: String): List<StoredScore>

    @Query("SELECT * FROM ScoreInfo WHERE id = :id")
    suspend fun getScore(id: Int): StoredScore?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertScore(score: StoredScore): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertScores(scores: List<StoredScore>)

    @Update(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateScore(score: StoredScore)

    @Query("DELETE FROM ScoreInfo WHERE id = :id")
    suspend fun deleteScore(id: Int): Int

    @Query("SELECT EXISTS(SELECT 1 FROM ScoreInfo WHERE id = :id)")
    suspend fun scoreExists(id: Long): Boolean

}

/**
 * The score as the database stores it, without the mods' multiplier.
 */
fun ScoreInfo.toStoredScore() = StoredScore(
    beatmapMD5 = beatmapMD5,
    playerName = playerName,
    replayFilename = replayFilename,
    mods = mods.serializeMods(false),
    score = rawScore,
    maxCombo = maxCombo,
    mark = rank,
    hit300k = hit300k,
    hit300 = hit300,
    hit100k = hit100k,
    hit100 = hit100,
    hit50 = hit50,
    misses = misses,
    time = time,
    sliderHeadHits = if (sliderHeadHits >= 0) sliderHeadHits else null,
    sliderTickHits = if (sliderTickHits >= 0) sliderTickHits else null,
    sliderRepeatHits = if (sliderRepeatHits >= 0) sliderRepeatHits else null,
    sliderEndHits = if (sliderEndHits >= 0) sliderEndHits else null
)
