@file:kotlin.jvm.JvmName("MultiplayerConverter")

package com.osudroid.multiplayer

import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.scoring.ScoreInfo
import com.osudroid.utils.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

import com.osudroid.multiplayer.api.data.RoomTeam
import com.osudroid.multiplayer.api.data.WinCondition
import com.osudroid.utils.deserializeMods
import com.osudroid.online.ScoreBoardItem
import kotlin.time.Clock


// Statistics

/**
 * Specifically made to handle `liveScoreData` event.
 */
fun jsonToScoreboardItem(json: JsonObject) = ScoreBoardItem().apply {

    userName = json.getString("username")
    playScore = json.getLong("score")
    maxCombo = json.getInt("combo")
    accuracy = json.getDouble("accuracy").toFloat()
    isAlive = json.getBoolean("isAlive")
}

/**
 * Specifically made to handle `scoreSubmission` event.
 */
fun jsonToScoreInfo(json: JsonObject): ScoreInfo {
    val score = json.getLong("score")

    return ScoreInfo(
        uid = json.optLong("uid", -1L),
        playerName = json.getString("username"),
        rawScore = score,
        totalScore = score,
        hasFinalScore = true,
        time = Clock.System.now().toEpochMilliseconds(),
        mods = deserializeMods(json.optJsonArray("mods")?.toString() ?: ""),
        maxCombo = json.optInt("maxCombo"),
        hit300k = json.optInt("geki"),
        hit300 = json.optInt("perfect"),
        hit100k = json.optInt("katu"),
        hit100 = json.optInt("good"),
        hit50 = json.optInt("bad"),
        misses = json.optInt("miss"),
        isAlive = json.getBoolean("isAlive")
    )
}

/**
 * The live score of the play, sent to the room, shown as [playerName]'s.
 *
 * @param isAlive Whether the player hadn't failed.
 */
context(multiplayer: MultiplayerClient)
fun ScoreProcessor.toBoardItem(playerName: String, isAlive: Boolean): ScoreBoardItem {
    val combo = if (multiplayer.room?.winCondition != WinCondition.MaxCombo) combo.value else highestCombo.value
    return ScoreBoardItem(playerName, totalScore.value, combo, accuracy.value, isAlive)
}

/**
 * Whether the score is a team's.
 */
context(multiplayer: MultiplayerClient)
fun ScoreInfo.isTeamStatistic() =
    multiplayer.isConnected && (playerName == RoomTeam.Red.toString() || playerName == RoomTeam.Blue.toString())
