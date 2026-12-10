package com.osudroid.online.api

import com.osudroid.online.api.model.LeaderboardRequest
import com.osudroid.online.api.model.ScoreDetailsRequest
import com.osudroid.online.api.model.SubmitRequest
import com.osudroid.online.format.FormFormat

/**
 * What each request signs: its values joined with `|`, an absent one as the empty string (see "Signatures" in
 * docs/online-api.md). The multiplayer's are with its API version.
 */
object SignPayloads {

    /**
     * The multiplayer API's version, which its payloads sign.
     */
    const val MULTIPLAYER_VERSION = 10

    private fun join(vararg values: Any?) = values.joinToString("|") { it?.toString() ?: "" }

    /**
     * Every field of the submission, as it's sent.
     */
    fun submit(request: SubmitRequest) = FormFormat.encode(request).joinToString("|") { it.second }

    fun leaderboard(request: LeaderboardRequest) = join(request.uid, request.ssid, request.hash)

    fun scoreDetails(request: ScoreDetailsRequest) = join(request.uid, request.ssid, request.playID)

    fun getRooms(query: String?, uid: Long, sessionId: String) = join(query, uid, sessionId, MULTIPLAYER_VERSION, "getrooms")

    fun createRoom(hostUid: Long, name: String, maxPlayers: Int, beatmapMd5: String?, password: String?, sessionId: String) =
        join(hostUid, name, maxPlayers, beatmapMd5, password, sessionId, MULTIPLAYER_VERSION, "createroom")

    fun connect(roomId: Long, uid: Long, gameSessionId: String, multiplayerSessionId: String?, password: String?) =
        join(roomId, uid, gameSessionId, multiplayerSessionId, password, MULTIPLAYER_VERSION, "connect")
}
