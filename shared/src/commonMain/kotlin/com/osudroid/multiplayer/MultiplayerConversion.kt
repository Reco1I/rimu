@file:kotlin.jvm.JvmName("MultiplayerConverter")

package com.osudroid.multiplayer

import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.scoring.ScoreInfo

import com.osudroid.multiplayer.api.data.RoomTeam
import com.osudroid.multiplayer.api.data.WinCondition
import com.osudroid.online.ScoreBoardItem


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
