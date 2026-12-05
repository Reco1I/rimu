package com.osudroid.multiplayer.api

import kotlinx.serialization.json.JsonArray

import com.osudroid.BuildSettings
import com.osudroid.debug.MockRoom
import com.osudroid.multiplayer.api.data.Room
import com.osudroid.multiplayer.api.data.RoomBeatmap
import com.osudroid.multiplayer.api.data.LobbyRoomPayload
import com.osudroid.multiplayer.api.data.decodeEach
import com.osudroid.online.httpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable

object LobbyAPI {

    /**
     * The hostname.
     */
    const val HOST = "https://multi.osudroid.moe"

    /**
     * The invite link host.
     */
    const val INVITE_HOST = "https://odmp"


    /**
     * Endpoint to get a rooms list.
     */
    private const val GET_ROOMS = "/getrooms"

    /**
     * Endpoint to create a room.
     */
    private const val CREATE_ROOM = "/createroom"


    /**
     * Get room list.
     */
    suspend fun getRooms(query: String?, uid: Long, sessionId: String, sign: String?): List<Room> {

        if (BuildSettings.MOCK_MULTIPLAYER) {
            return listOf(
                MockRoom(),
                MockRoom(),
                MockRoom()
            )
        }

        // Read room by room, so that a malformed one is the only one left out.
        val rooms = httpClient.get("$HOST$GET_ROOMS") {
            if (sign != null || query != null) {
                url {
                    // A null value is sent as a name alone, as it always was.
                    parameters.appendAll("sign", listOfNotNull(sign))
                    parameters.appendAll("query", listOfNotNull(query))
                    parameters.append("uid", uid.toString())
                    parameters.append("sessionId", sessionId)
                }
            }
        }.body<JsonArray>()

        return rooms.decodeEach<LobbyRoomPayload>().map { it.toRoom() }
    }

    /**
     * Create room and get the ID.
     */
    suspend fun createRoom(name: String, beatmap: RoomBeatmap?, hostUID: Long, sessionId: String, sign: String?, password: String? = null, maxPlayers: Int = 8): Long {

        if (BuildSettings.MOCK_MULTIPLAYER) {
            return 1
        }

        val request = CreateRoomRequest(
            hostUid = hostUID,
            name = name,
            maxPlayers = maxPlayers,
            beatmap = beatmap?.let { CreateRoomRequest.Beatmap(it.md5, it.title, it.artist, it.creator, it.version) },
            password = password?.takeUnless { it.isBlank() },
            version = RoomAPI.API_VERSION,
            sessionId = sessionId,
            sign = sign,
        )

        return httpClient.post("$HOST$CREATE_ROOM") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }.body<CreateRoomResponse>().id.toLong()
    }


    /**
     * The room to create, as the server takes it. Null values are left out.
     */
    @Serializable
    private class CreateRoomRequest(
        val hostUid: Long,
        val name: String,
        val maxPlayers: Int,
        val beatmap: Beatmap?,
        val password: String?,
        val version: Int,
        val sessionId: String,
        val sign: String?,
    ) {
        @Serializable
        class Beatmap(val md5: String?, val title: String?, val artist: String?, val creator: String?, val version: String?)
    }

    /**
     * The room created, of which only the id is read. It's a number the server may send as text.
     */
    @Serializable
    private class CreateRoomResponse(val id: String)
}
