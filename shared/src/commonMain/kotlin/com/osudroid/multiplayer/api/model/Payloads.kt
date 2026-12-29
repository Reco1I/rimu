package com.osudroid.multiplayer.api.model

import com.osudroid.mods.deserializeMods
import com.osudroid.scoring.ScoreBoardItem
import com.osudroid.online.NetworkJson
import com.osudroid.scoring.ScoreInfo
import com.reco1l.verktex.Logger
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlin.time.Clock

// What the multiplayer server sends, as it sends it (https://gist.github.com/Rian8337/ceab4d3b179cbeee7dd548cfcf145b95),
// decoded with NetworkJson (numbers sent as strings are read as numbers, missing or null optional fields take their
// default) and turned into the room's models by their `to…` functions.

/**
 * A room of the lobby's list.
 */
@Serializable
class LobbyRoomPayload(
    val id: Long,
    val name: String,
    val isLocked: Boolean,
    val maxPlayers: Int,
    val mods: JsonArray,
    val gameplaySettings: GameplaySettingsPayload,
    val teamMode: String,
    val winCondition: String,
    val playerCount: Int,
    val playerNames: String = "",
    val status: String,
) {
    fun toRoom() = Room(
        id = id,
        name = name,
        isLocked = isLocked,
        maxPlayers = maxPlayers,
        mods = RoomMods(mods.toString()),
        gameplaySettings = gameplaySettings.toSettings(),
        teamMode = TeamMode.fromWire(teamMode) ?: TeamMode.HeadToHead,
        winCondition = WinCondition.fromWire(winCondition) ?: WinCondition.ScoreV1,
        playerCount = playerCount,
        playerNames = playerNames,
        status = RoomStatus.fromWire(status)
    )
}

/**
 * The room joined, as the socket's `initialConnection` sends it.
 */
@Serializable
class RoomStatePayload(
    val id: Long,
    val name: String,
    val isLocked: Boolean,
    val maxPlayers: Int,
    val mods: JsonArray,
    val gameplaySettings: GameplaySettingsPayload,
    val teamMode: String,
    val winCondition: String,
    val sessionId: String,
    val host: Host,
    val beatmap: BeatmapPayload? = null,
    val status: String,
    val players: List<PlayerPayload?> = emptyList(),
) {
    @Serializable
    class Host(val id: Long)

    fun toRoom(): Room {
        val players = playerSlots(players, maxPlayers)
        val activePlayers = players.filterNotNull()

        return Room(
            id = id,
            name = name,
            isLocked = isLocked,
            maxPlayers = maxPlayers,
            mods = RoomMods(mods.toString()),
            gameplaySettings = gameplaySettings.toSettings(),
            teamMode = TeamMode.fromWire(teamMode) ?: TeamMode.HeadToHead,
            winCondition = WinCondition.fromWire(winCondition) ?: WinCondition.ScoreV1,
            playerCount = activePlayers.size,
            playerNames = activePlayers.joinToString(separator = ", ") { it.name },
            sessionID = sessionId
        ).also {
            it.players = players
            it.host = host.id
            it.beatmap = beatmap?.toRoomBeatmap()
            it.status = RoomStatus.fromWire(status)
        }
    }
}

@Serializable
class PlayerPayload(
    val id: Long,
    val username: String,
    val rank: Int,
    val status: String,
    val team: String? = null,
    val mods: JsonArray,
) {
    fun toRoomPlayer() = RoomPlayer(
        id = id,
        name = username,
        rank = rank,
        status = PlayerStatus.fromWire(status) ?: PlayerStatus.NotReady,
        team = team?.let(RoomTeam::fromWire),
        mods = RoomMods(mods.toString())
    )
}

/**
 * A room's beatmap. One without an MD5 is no beatmap.
 */
@Serializable
class BeatmapPayload(
    val md5: String? = null,
    val title: String = "",
    val artist: String = "",
    val creator: String = "",
    val version: String = "",
    val beatmapSetId: Long? = null,
) {
    fun toRoomBeatmap(): RoomBeatmap? {
        val md5 = md5 ?: return null
        return RoomBeatmap(md5, title, artist, creator, version).also { it.parentSetID = beatmapSetId }
    }
}

@Serializable
class GameplaySettingsPayload(val isRemoveSliderLock: Boolean, val isFreeMod: Boolean) {
    fun toSettings() = RoomGameplaySettings(isFreeMod = isFreeMod, isRemoveSliderLock = isRemoveSliderLock)
}

/**
 * A player's score in the live leaderboard (`liveScoreData`).
 */
@Serializable
class LiveScorePayload(
    val username: String,
    val score: Long,
    val combo: Int,
    val accuracy: Double,
    val isAlive: Boolean,
) {
    fun toScoreBoardItem() = ScoreBoardItem(username, score, combo, accuracy.toFloat(), isAlive)
}

/**
 * A player's (or a team's) score in the final leaderboard (`allPlayersScoreSubmitted`).
 */
@Serializable
class MatchScorePayload(
    val uid: Long = -1L,
    val username: String,
    val score: Long,
    val mods: JsonElement? = null,
    val maxCombo: Int = 0,
    val geki: Int = 0,
    val perfect: Int = 0,
    val katu: Int = 0,
    val good: Int = 0,
    val bad: Int = 0,
    val miss: Int = 0,
    val isAlive: Boolean,
) {
    fun toScoreInfo() = ScoreInfo(
        uid = uid,
        playerName = username,
        rawScore = score,
        totalScore = score,
        hasFinalScore = true,
        time = Clock.System.now().toEpochMilliseconds(),
        // Read when it's an array alone, as it always was.
        mods = deserializeMods((mods as? JsonArray)?.toString().orEmpty()),
        maxCombo = maxCombo,
        hit300k = geki,
        hit300 = perfect,
        hit100k = katu,
        hit100 = good,
        hit50 = bad,
        misses = miss,
        isAlive = isAlive
    )
}

/**
 * What `initialConnection` tells of the match, for a client joining again to catch up: the current round, what the
 * server received of it, the last round's results and the recent chat. See "Multiplayer" in docs/online-api.md.
 */
@Serializable
class RecoveryPayload(
    val roundId: Long? = null,
    val round: RoundPayload? = null,
    val lastResults: LastResultsPayload? = null,
    val recentChat: List<ChatPayload> = emptyList(),
    val latestChatId: Long? = null,
) {
    /**
     * The state of the round in progress.
     */
    @Serializable
    class RoundPayload(
        val allLoaded: Boolean = false,
        val allSkipped: Boolean = false,
        val loadReceived: Boolean = false,
        val skipReceived: Boolean = false,
        val scoreReceived: Boolean = false,
    )

    @Serializable
    class LastResultsPayload(val roundId: Long, val scores: JsonArray = JsonArray(emptyList()))

    /**
     * A chat message, from the player [uid] or the server when it's null.
     */
    @Serializable
    class ChatPayload(val id: Long, val uid: Long? = null, val message: String)
}

/**
 * Decodes [element] as a [T] with [NetworkJson].
 */
inline fun <reified T> decodePayload(element: JsonElement): T = NetworkJson.decodeFromJsonElement<T>(element)

/**
 * Decodes each element of this array as a [T], leaving out (and logging) the ones that can't be.
 */
inline fun <reified T> JsonArray.decodeEach(): List<T> = mapNotNull { element ->
    try {
        decodePayload<T>(element)
    } catch (e: Exception) {
        Logger.w("Payloads", "Ignored a malformed ${T::class.simpleName} (${e.message}): $element")
        null
    }
}

/**
 * The players of a room in its [size] slots, `null` for the empty ones.
 */
fun playerSlots(players: List<PlayerPayload?>, size: Int): Array<RoomPlayer?> {
    val actual = players.size

    when {
        actual > size -> Logger.w(
            "Payloads",
            "The room has $actual players for $size slots, the ${actual - size} beyond them are ignored."
        )
        actual < size -> Logger.i(
            "Payloads",
            "The room has $actual players for $size slots, the ${size - actual} last are empty."
        )
    }

    return Array(size) { i -> players.getOrNull(i)?.toRoomPlayer() }
}
