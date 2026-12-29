package com.osudroid.scoring

import com.osudroid.mods.implementations.ModFlashlight
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.mods.ModHashMap
import com.osudroid.mods.deserializeMods
import com.osudroid.online.api.model.OnlineScore
import com.osudroid.online.api.model.ScoreHits
import com.osudroid.online.api.model.ScoreSliderHits
import com.osudroid.online.api.model.ScoreSubmission
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.mods.hooks.IMigratableMod
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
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
     * The score as it's submitted, on the beatmap of [md5], [name] and overall difficulty [od].
     */
    fun toSubmission(md5: String, name: String, od: Float) = ScoreSubmission(
        beatmap = ScoreSubmission.Beatmap(md5, name, od),
        mods = Json.parseToJsonElement(mods.serializeMods(includeNonUserPlayable = false)).jsonArray,
        rawScore = rawScore,
        maxCombo = maxCombo,
        hits = ScoreHits(great = hit300, ok = hit100, meh = hit50, miss = misses, geki = hit300k, katu = hit100k),
        sliderHits = ScoreSliderHits(sliderHeadHits, sliderTickHits, sliderRepeatHits, sliderEndHits),
        playedAt = time,
    )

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
         * A [score] of the server. It's final: the server applied its mods' multiplier. The [originalDifficulty] of the
         * beatmap migrates its mods.
         */
        fun fromOnline(score: OnlineScore, originalDifficulty: BeatmapDifficulty? = null): ScoreInfo {
            val info = ScoreInfo(
                playerName = score.user.username,
                mods = deserializeMods(score.mods.toString()),
                rawScore = score.score,
                totalScore = score.score,
                maxCombo = score.maxCombo,
                rank = score.mark,
                hit300k = score.hits.geki,
                hit300 = score.hits.great,
                hit100k = score.hits.katu,
                hit100 = score.hits.ok,
                hit50 = score.hits.meh,
                misses = score.hits.miss,
                time = score.playedAt,
                sliderHeadHits = score.sliderHits.heads,
                sliderTickHits = score.sliderHits.ticks,
                sliderRepeatHits = score.sliderHits.repeats,
                sliderEndHits = score.sliderHits.ends,
                hasFinalScore = true
            )

            return if (originalDifficulty != null) info.migrateLegacyMods(originalDifficulty) else info
        }
    }
}
