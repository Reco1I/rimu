package com.osudroid.scoring

import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.mods.hooks.IMigratableMod
import com.osudroid.mods.ModFlashlight
import com.osudroid.mods.ModHidden
import com.osudroid.utils.ModHashMap
import com.osudroid.utils.deserializeMods
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToLong

/**
 * A score, as osu!lazer's `ScoreInfo`: what a play ended with ([com.osudroid.game.rules.ScoreProcessor.populateScore]),
 * a replay or the database stores, a leaderboard lists and the results show. It's immutable: what changes it makes a
 * copy.
 *
 * @param playerName The name of the player.
 * @param mods The mods it was played with. Not to be changed: [migrateLegacyMods] makes another map.
 * @param rawScore The score before the mods' multiplier, which replays and the database keep.
 * @param totalScore The score with the mods' multiplier, which is shown.
 * @param maxCombo The highest combo.
 * @param hit300 The 300s, the gekis among them.
 * @param hit300k The gekis: 300s ending a combo of 300s alone.
 * @param hit100 The 100s, the katus among them.
 * @param hit100k The katus: 100s ending a combo without a miss.
 * @param hit50 The 50s.
 * @param misses The misses.
 * @param sliderHeadHits The slider heads hit, -1 when unknown, as for the scores older versions saved.
 * @param sliderTickHits The slider ticks hit, -1 when unknown.
 * @param sliderRepeatHits The slider repeats hit, -1 when unknown.
 * @param sliderEndHits The slider ends hit, -1 when unknown.
 * @param time When it was set, in milliseconds since the epoch.
 * @param rank The rank (`XH`, `X`, `SH`, `S`, `A`, `B`, `C` or `D`), from the counts unless stored.
 * @param unstableRate The unstable rate of its hits.
 * @param averageHitOffset The average offset of its hits, in milliseconds.
 * @param negativeHitError The average offset of its early hits, in milliseconds.
 * @param positiveHitError The average offset of its late hits, in milliseconds.
 * @param beatmapMD5 The MD5 hash of the beatmap.
 * @param replayFilename The name of its replay in the scores folder, empty when it has none.
 * @param uid The id of the player online, -1 when unknown: a multiplayer score's.
 * @param isAlive Whether the player hadn't failed: a multiplayer score's.
 * @param isValid Whether the score wasn't changed from outside the processor that made it, as by memory editing: an
 * invalid one isn't submitted.
 * @param hasFinalScore Whether [totalScore] is already the score shown, as for online scores and the replays of
 * osu!droid's older versions: [withScoreMultiplier] keeps it.
 */
data class ScoreInfo(
    val playerName: String = "",
    val mods: ModHashMap = ModHashMap(),
    val rawScore: Long = 0,
    val totalScore: Long = rawScore,
    val maxCombo: Int = 0,
    val hit300: Int = 0,
    val hit300k: Int = 0,
    val hit100: Int = 0,
    val hit100k: Int = 0,
    val hit50: Int = 0,
    val misses: Int = 0,
    val sliderHeadHits: Int = -1,
    val sliderTickHits: Int = -1,
    val sliderRepeatHits: Int = -1,
    val sliderEndHits: Int = -1,
    val time: Long = 0,
    val rank: String = rankOf(hit300, hit100, hit50, misses, mods),
    val unstableRate: Double = 0.0,
    val averageHitOffset: Double = 0.0,
    val negativeHitError: Double = 0.0,
    val positiveHitError: Double = 0.0,
    val beatmapMD5: String = "",
    val replayFilename: String = "",
    val uid: Long = -1,
    val isAlive: Boolean = true,
    val isValid: Boolean = true,
    val hasFinalScore: Boolean = false
) {

    /**
     * The objects judged as a whole.
     */
    val notesHit: Int
        get() = hit300 + hit100 + hit50 + misses

    /**
     * The accuracy, from 0 to 1.
     */
    val accuracy: Float
        get() = accuracyOf(hit300, hit100, hit50, misses)

    /**
     * Whether every object was a 300.
     */
    val isPerfect: Boolean
        get() = accuracy == 1f

    /**
     * This score with its [mods] migrated to their current version, which needs the beatmap's [originalDifficulty].
     */
    fun migrateLegacyMods(originalDifficulty: BeatmapDifficulty): ScoreInfo {
        val migrated = migratedMods(mods, originalDifficulty)
        return if (migrated === mods) this else copy(mods = migrated)
    }

    /**
     * This score with its [totalScore] made from its [rawScore] and the multiplier of its mods on a beatmap of
     * [difficulty].
     */
    fun withScoreMultiplier(difficulty: BeatmapDifficulty?): ScoreInfo {
        if (hasFinalScore) {
            return this
        }

        val multiplier = ScoreMultiplierCalculator(difficulty).calculateFor(mods.values)
        return copy(totalScore = (rawScore * multiplier).roundToLong())
    }

    /**
     * The score as the server of osu!droid reads it when it's submitted.
     */
    fun compile(): String = buildString {
        append(mods.serializeMods(false)).append(' ')
        append(rawScore).append(' ')
        append(maxCombo).append(' ')
        append(rank).append(' ')
        append(hit300k).append(' ')
        append(hit300).append(' ')
        append(hit100k).append(' ')
        append(hit100).append(' ')
        append(hit50).append(' ')
        append(misses).append(' ')
        append(sliderHeadHits).append(' ')
        append(sliderTickHits).append(' ')
        append(sliderRepeatHits).append(' ')
        append(sliderEndHits).append(' ')
        append(accuracy).append(' ')
        append(time).append(' ')
        append(if (isPerfect) 1 else 0).append(' ')
        append(playerName)
    }

    /**
     * The score as the multiplayer server reads it.
     */
    fun toJson(): JsonObject = buildJsonObject {
        put("accuracy", accuracy)
        put("score", totalScore)
        put("username", playerName)
        put("mods", mods.serializeMods())
        put("maxCombo", maxCombo)
        put("geki", hit300k)
        put("perfect", hit300)
        put("katu", hit100k)
        put("good", hit100)
        put("bad", hit50)
        put("miss", misses)
        put("isAlive", isAlive)
    }

    companion object {

        /**
         * [mods] migrated to their current version, which needs the beatmap's [originalDifficulty]: [mods] itself when
         * none needs to be.
         */
        fun migratedMods(mods: ModHashMap, originalDifficulty: BeatmapDifficulty): ModHashMap {
            if (mods.values.none { it is IMigratableMod }) {
                return mods
            }

            val migrated = ModHashMap()
            for (mod in mods.values) {
                migrated.put(if (mod is IMigratableMod) mod.migrate(originalDifficulty) else mod)
            }
            return migrated
        }

        /**
         * The accuracy of the given counts, from 0 to 1: 1 when nothing was judged.
         */
        fun accuracyOf(hit300: Int, hit100: Int, hit50: Int, misses: Int): Float {
            val notesHit = hit300 + hit100 + hit50 + misses

            if (notesHit == 0) {
                return 1f
            }

            return (hit300 * 6f + hit100 * 2 + hit50) / (6 * notesHit)
        }

        /**
         * The rank of the given counts, its silver variant with Hidden or Flashlight.
         */
        fun rankOf(hit300: Int, hit100: Int, hit50: Int, misses: Int, mods: ModHashMap): String {
            val isSilver = ModHidden::class in mods || ModFlashlight::class in mods
            val notesHit = (hit300 + hit100 + hit50 + misses).toFloat()

            return when {
                hit100 == 0 && hit50 == 0 && misses == 0 -> if (isSilver) "XH" else "X"
                hit300 / notesHit > 0.9f && misses == 0 && hit50 / notesHit < 0.01f -> if (isSilver) "SH" else "S"
                hit300 / notesHit > 0.8f && misses == 0 || hit300 / notesHit > 0.9f -> "A"
                hit300 / notesHit > 0.7f && misses == 0 || hit300 / notesHit > 0.8f -> "B"
                hit300 / notesHit > 0.6f -> "C"
                else -> "D"
            }
        }

        /**
         * A score of the global leaderboard, from the fields the server of osu!droid sends: its score already has
         * the mods' multiplier. Its mods are migrated when the beatmap's [originalDifficulty] is given.
         */
        fun fromOnline(params: Array<String>, originalDifficulty: BeatmapDifficulty? = null): ScoreInfo {
            if (params.size < 10) {
                return ScoreInfo()
            }

            val score = params[1].toLong()

            val info = ScoreInfo(
                mods = deserializeMods(params[0]),
                rawScore = score,
                totalScore = score,
                maxCombo = params[2].toInt(),
                rank = params[3],
                hit300k = params[4].toInt(),
                hit300 = params[5].toInt(),
                hit100k = params[6].toInt(),
                hit100 = params[7].toInt(),
                hit50 = params[8].toInt(),
                misses = params[9].toInt(),
                // params[10] tells whether a replay is available, which isn't kept here.
                time = params.getOrNull(11)?.toLong() ?: 0,
                sliderHeadHits = params.getOrNull(12)?.toInt() ?: -1,
                sliderTickHits = params.getOrNull(13)?.toInt() ?: -1,
                sliderRepeatHits = params.getOrNull(14)?.toInt() ?: -1,
                sliderEndHits = params.getOrNull(15)?.toInt() ?: -1,
                hasFinalScore = true
            )

            return if (originalDifficulty != null) info.migrateLegacyMods(originalDifficulty) else info
        }
    }
}
