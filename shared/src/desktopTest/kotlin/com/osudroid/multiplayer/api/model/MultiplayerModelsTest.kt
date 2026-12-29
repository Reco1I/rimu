package com.osudroid.multiplayer.api.model

import com.osudroid.online.NetworkJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiplayerModelsTest {

    private fun json(text: String): JsonElement = NetworkJson.parseToJsonElement(text)

    private val player = """{"id": "7", "username": "a", "rank": 12, "status": "Ready", "team": null, "mods": []}"""

    @Test
    fun `Test the room joined`() {
        val room = decodePayload<RoomStatePayload>(json("""
            {
                "id": "42",
                "name": "Room",
                "isLocked": false,
                "maxPlayers": 3,
                "mods": [],
                "gameplaySettings": {"isRemoveSliderLock": true, "isFreeMod": false},
                "teamMode": "TeamVS",
                "winCondition": "Unknown",
                "sessionId": "session",
                "host": {"id": "7"},
                "status": "Idle",
                "players": [$player, null],
                "unknownField": 1
            }
        """)).toRoom()

        assertEquals(42L, room.id)
        assertEquals(TeamMode.TeamVS, room.teamMode)
        assertEquals(WinCondition.ScoreV1, room.winCondition)
        assertTrue(room.gameplaySettings.isRemoveSliderLock)
        assertFalse(room.gameplaySettings.isFreeMod)
        assertEquals(7L, room.host)
        assertNull(room.beatmap)
        assertEquals(3, room.players.size)
        assertEquals(1, room.playerCount)
        assertEquals("a", room.playerNames)
        assertEquals(7L, room.players[0]!!.id)
        assertNull(room.players[1])
        assertNull(room.players[2])
    }

    @Test
    fun `Test players`() {
        val player = decodePayload<PlayerPayload>(json(player)).toRoomPlayer()

        assertEquals(7L, player.id)
        assertEquals("a", player.name)
        assertEquals(12, player.rank)
        assertEquals(PlayerStatus.Ready, player.status)
        assertNull(player.team)

        // An enum the server doesn't name, as the mock socket sends its ordinals.
        val unknown = decodePayload<PlayerPayload>(json("""{"id": 8, "username": "b", "rank": 1, "status": 0, "team": "Red", "mods": []}""")).toRoomPlayer()

        assertEquals(PlayerStatus.NotReady, unknown.status)
        assertEquals(RoomTeam.Red, unknown.team)
    }

    @Test
    fun `Test beatmaps`() {
        val beatmap = decodePayload<BeatmapPayload>(json("""{"md5": "abc", "title": null, "artist": "b", "beatmapSetId": "123"}""")).toRoomBeatmap()!!

        assertEquals("abc", beatmap.md5)
        assertEquals("", beatmap.title)
        assertEquals("b", beatmap.artist)
        assertEquals(123L, beatmap.parentSetID)

        val withoutSet = decodePayload<BeatmapPayload>(json("""{"md5": "abc", "beatmapSetId": null}""")).toRoomBeatmap()!!
        assertNull(withoutSet.parentSetID)

        assertNull(decodePayload<BeatmapPayload>(json("""{"title": "a"}""")).toRoomBeatmap())
    }

    @Test
    fun `Test the lobby leaves malformed rooms out`() {
        val room = """
            {
                "id": 1, "name": "Room", "isLocked": "true", "maxPlayers": "8", "mods": [],
                "gameplaySettings": {"isRemoveSliderLock": false, "isFreeMod": true},
                "teamMode": "HeadToHead", "winCondition": "Accuracy", "playerCount": 2, "status": "Playing"
            }
        """
        val rooms = (json("""[$room, {"id": 2}, 3]""") as JsonArray).decodeEach<LobbyRoomPayload>().map { it.toRoom() }

        assertEquals(1, rooms.size)
        assertTrue(rooms[0].isLocked)
        assertEquals(8, rooms[0].maxPlayers)
        assertEquals("", rooms[0].playerNames)
        assertEquals(WinCondition.Accuracy, rooms[0].winCondition)
        assertEquals(RoomStatus.Playing, rooms[0].status)
    }

    @Test
    fun `Test scores`() {
        val live = decodePayload<LiveScorePayload>(json("""{"username": "a", "score": 1000, "combo": 5, "accuracy": 0.5, "isAlive": true}""")).toScoreBoardItem()

        assertEquals("a", live.userName)
        assertEquals(1000L, live.playScore)
        assertEquals(5, live.maxCombo)
        assertEquals(0.5f, live.accuracy)

        val final = decodePayload<MatchScorePayload>(json("""{"username": "a", "score": "2000", "perfect": 3, "miss": 1, "mods": [], "isAlive": false}""")).toScoreInfo()

        assertEquals(-1L, final.uid)
        assertEquals(2000L, final.totalScore)
        assertEquals(3, final.hit300)
        assertEquals(1, final.misses)
        assertEquals(0, final.maxCombo)
        assertFalse(final.isAlive)
        assertTrue(final.mods.isEmpty())
    }
}
