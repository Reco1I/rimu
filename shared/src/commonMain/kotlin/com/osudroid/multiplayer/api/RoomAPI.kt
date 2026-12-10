package com.osudroid.multiplayer.api

import kotlin.uuid.Uuid
import com.osudroid.multiplayer.api.data.RecoveryPayload
import com.osudroid.online.api.SignPayloads
import kotlin.jvm.JvmOverloads
import kotlin.jvm.JvmStatic
import com.osudroid.OsuGame
import com.osudroid.multiplayer.logMultiplayer

import kotlinx.serialization.json.JsonArray

import kotlinx.serialization.json.JsonObject
import com.osudroid.BuildSettings
import com.osudroid.debug.MockSocket
import com.osudroid.multiplayer.*
import com.osudroid.multiplayer.api.data.BeatmapPayload
import com.osudroid.multiplayer.api.data.GameplaySettingsPayload
import com.osudroid.multiplayer.api.data.LiveScorePayload
import com.osudroid.multiplayer.api.data.MatchScorePayload
import com.osudroid.multiplayer.api.data.PlayerPayload
import com.osudroid.multiplayer.api.data.PlayerStatus
import com.osudroid.multiplayer.api.data.RoomStatePayload
import com.osudroid.multiplayer.api.data.decodeEach
import com.osudroid.multiplayer.api.data.decodePayload
import com.osudroid.online.NetworkJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.encodeToJsonElement
import com.osudroid.multiplayer.api.data.Room
import com.osudroid.multiplayer.api.data.RoomMods
import com.osudroid.multiplayer.api.data.RoomStatus
import com.osudroid.multiplayer.api.data.RoomTeam
import com.osudroid.multiplayer.api.data.TeamMode
import com.osudroid.multiplayer.api.data.WinCondition
import com.osudroid.ui.scenes.multi.RoomScene
import kotlin.concurrent.Volatile
import com.reco1l.verktex.Verktex

object RoomAPI {

    private fun Listener(block: (Array<out Any?>) -> Unit) = block

    /**
     * The API version.
     */
    const val API_VERSION = 10


    /**
     * The listener for player events.
     */
    var playerEventListener: IPlayerEventListener? = null

    /**
     * The listener for room events.
     */
    var roomEventListener: IRoomEventListener? = null


    @Volatile
    private var socket: RoomSocket? = null

    @Volatile
    internal var lastRoomPassword: String? = null

    /**
     * The match in the room joined, kept across reconnections to catch up with what they missed.
     */
    @Volatile
    private var match = MatchSession()

    /**
     * The acknowledged events waiting for the server's acknowledgement.
     */
    private val outbox = Outbox(onRejected = { event, reason -> logMultiplayer("WARNING: the server rejected $event: $reason") })

    private fun Array<out Any?>.longAt(index: Int): Long? = when (val value = getOrNull(index)) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull()
        else -> null
    }


    // https://gist.github.com/Rian8337/ceab4d3b179cbeee7dd548cfcf145b95
    // Back-to-back events

    private val beatmapChanged = Listener {
        logMultiplayer("RECEIVED: beatmapChanged -> ${it.contentToString()}")

        val beatmap = try {
            (it[0] as? JsonObject)?.let { json -> decodePayload<BeatmapPayload>(json).toRoomBeatmap() }
        } catch (e: Exception) {
            logMultiplayer("WARNING: beatmapChanged — malformed beatmap: ${it.contentToString()}")
            return@Listener
        }

        roomEventListener?.onRoomBeatmapChange(beatmap)
    }

    private val hostChanged = Listener {

        logMultiplayer("RECEIVED: hostChanged -> ${it.contentToString()}")
        val uid = (it[0] as? String)?.toLongOrNull() ?: run {
            logMultiplayer("WARNING: hostChanged — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        roomEventListener?.onRoomHostChange(uid)
    }

    private val playerKicked = Listener {

        logMultiplayer("RECEIVED: playerKicked -> ${it.contentToString()}")
        val uid = (it[0] as? String)?.toLongOrNull() ?: run {
            logMultiplayer("WARNING: playerKicked — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        playerEventListener?.onPlayerKick(uid)
    }

    private val playerModsChanged = Listener {
        logMultiplayer("RECEIVED: playerModsChanged -> ${it.contentToString()}")

        val id = (it[0] as? String)?.toLongOrNull() ?: run {
            logMultiplayer("WARNING: playerModsChanged — unexpected id type: ${it.contentToString()}")
            return@Listener
        }
        val mods = it[1] as? JsonArray ?: run {
            logMultiplayer("WARNING: playerModsChanged — unexpected mods type: ${it.contentToString()}")
            return@Listener
        }

        playerEventListener?.onPlayerModsChange(id, RoomMods(mods.toString()))
    }

    private val roomModsChanged = Listener {
        logMultiplayer("RECEIVED: roomModsChanged -> ${it.contentToString()}")

        val mods = it[0] as? JsonArray ?: run {
            logMultiplayer("WARNING: roomModsChanged — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        roomEventListener?.onRoomModsChange(RoomMods(mods.toString()))
    }

    private val roomGameplaySettingsChanged = Listener {
        logMultiplayer("RECEIVED: roomGameplaySettingsChanged -> ${it.contentToString()}")

        val json = it[0] as? JsonObject ?: run {
            logMultiplayer("WARNING: roomGameplaySettingsChanged — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        val settings = try {
            decodePayload<GameplaySettingsPayload>(json).toSettings()
        } catch (e: Exception) {
            logMultiplayer("WARNING: roomGameplaySettingsChanged — malformed settings: ${it.contentToString()}")
            return@Listener
        }
        roomEventListener?.onRoomGameplaySettingsChange(settings)
    }

    private val playerStatusChanged = Listener {
        //logMultiplayer("RECEIVED: playerStatusChanged -> ${it.contentToString()}")

        val id = (it[0] as? String)?.toLongOrNull() ?: run {
            logMultiplayer("WARNING: playerStatusChanged — unexpected id type: ${it.contentToString()}")
            return@Listener
        }
        val statusString = it[1] as? String ?: run {
            logMultiplayer("WARNING: playerStatusChanged — unexpected status type: ${it.contentToString()}")
            return@Listener
        }
        val status = PlayerStatus.fromWire(statusString) ?: run {
            logMultiplayer("WARNING: playerStatusChanged — unknown PlayerStatus value $statusString, ignoring event")
            return@Listener
        }

        playerEventListener?.onPlayerStatusChange(id, status)
    }

    private val teamModeChanged = Listener {
        logMultiplayer("RECEIVED: teamModeChanged -> ${it.contentToString()}")

        val value = it[0] as? String ?: run {
            logMultiplayer("WARNING: teamModeChanged — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        val mode = TeamMode.fromWire(value) ?: run {
            logMultiplayer("WARNING: teamModeChanged — unknown TeamMode value $value, ignoring event")
            return@Listener
        }
        roomEventListener?.onRoomTeamModeChange(mode)
    }

    private val winConditionChanged = Listener {
        logMultiplayer("RECEIVED: winConditionChanged -> ${it.contentToString()}")

        val value = it[0] as? String ?: run {
            logMultiplayer("WARNING: winConditionChanged — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        val condition = WinCondition.fromWire(value) ?: run {
            logMultiplayer("WARNING: winConditionChanged — unknown WinCondition value $value, ignoring event")
            return@Listener
        }
        roomEventListener?.onRoomWinConditionChange(condition)
    }

    private val teamChanged = Listener {
        logMultiplayer("RECEIVED: teamChanged -> ${it.contentToString()}")

        val id = (it[0] as? String)?.toLongOrNull() ?: run {
            logMultiplayer("WARNING: teamChanged — unexpected id type: ${it.contentToString()}")
            return@Listener
        }
        val team = when {
            it[1] == null -> null
            it[1] is String -> {
                val s = it[1] as String
                RoomTeam.fromWire(s) ?: run {
                    logMultiplayer("WARNING: teamChanged — unknown RoomTeam value $s, ignoring event")
                    return@Listener
                }
            }
            else -> {
                logMultiplayer("WARNING: teamChanged — unexpected team type: ${it.contentToString()}")
                return@Listener
            }
        }

        playerEventListener?.onPlayerTeamChange(id, team)
    }

    private val roomNameChanged = Listener {

        logMultiplayer("RECEIVED: roomNameChanged -> ${it.contentToString()}")
        val name = it[0] as? String ?: run {
            logMultiplayer("WARNING: roomNameChanged — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        roomEventListener?.onRoomNameChange(name)
    }

    private val maxPlayersChanged = Listener {

        logMultiplayer("RECEIVED: maxPlayersChanged -> ${it.contentToString()}")
        val maxPlayers = (it[0] as? String)?.toIntOrNull() ?: run {
            logMultiplayer("WARNING: maxPlayersChanged — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        roomEventListener?.onRoomMaxPlayersChange(maxPlayers)
    }

    private val playBeatmap = Listener {

        logMultiplayer("RECEIVED: playBeatmap -> ${it.contentToString()}")

        val roundId = it.longAt(0)
        match.startRound(roundId)
        outbox.keepRound(roundId)

        roomEventListener?.onRoomMatchPlay()
    }

    private val chatMessage = Listener {

        //logMultiplayer("RECEIVED: chatMessage -> ${it.contentToString()}")

        val message = it[1] as? String ?: run {
            logMultiplayer("WARNING: chatMessage — unexpected message type: ${it.contentToString()}")
            return@Listener
        }
        if (!match.receiveChat(it.longAt(2))) {
            return@Listener
        }
        roomEventListener?.onRoomChatMessage((it[0] as? String)?.toLongOrNull(), message)
    }

    private val roomStatusChanged = Listener {
        val status = when (val value = it.getOrNull(0)) {
            is String -> RoomStatus.fromWire(value) ?: value.toIntOrNull()?.let(RoomStatus.entries::getOrNull)
            is Number -> RoomStatus.entries.getOrNull(value.toInt())
            else -> null
        } ?: run {
            logMultiplayer("WARNING: roomStatusChanged — unexpected status: ${it.contentToString()}")
            return@Listener
        }

        OsuGame.multiplayer?.room?.status = status
    }

    private val liveScoreData = Listener {

        val array = it[0] as? JsonArray ?: run {
            logMultiplayer("WARNING: liveScoreData — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }

        //logMultiplayer("RECEIVED: liveScoreData -> ${it.contentToString()}")
        roomEventListener?.onRoomLiveLeaderboard(array.decodeEach<LiveScorePayload>().map { score -> score.toScoreBoardItem() })
    }

    // Server-to-client events

    private fun createInitialConnectionListener(expectedSocket: RoomSocket) = Listener {
        if (socket !== expectedSocket) {
            return@Listener
        }

        val json = it[0] as? JsonObject ?: run {
            logMultiplayer("WARNING: initialConnection — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }

        logMultiplayer("RECEIVED: initialConnection\n${json}")

        try {
            val room = decodePayload<RoomStatePayload>(json).toRoom()
            val recovery = match.recover(decodePayload<RecoveryPayload>(json))

            val localPlayer = room.playersMap[MultiplayerIdentity.current.userId]

            if (localPlayer == null) {
                logMultiplayer("ERROR: initialConnection — local player UID not found in server player list. Disconnecting.")
                roomEventListener?.onRoomConnectFail("Server did not include local player in room state.")

                socket = null

                expectedSocket.off()
                expectedSocket.disconnect()
                return@Listener
            }

            expectedSocket.apply {
                on("beatmapChanged", beatmapChanged)
                on("hostChanged", hostChanged)
                on("playerKicked", playerKicked)
                on("playerModsChanged", playerModsChanged)
                on("roomModsChanged", roomModsChanged)
                on("roomGameplaySettingsChanged", roomGameplaySettingsChanged)
                on("playerStatusChanged", playerStatusChanged)
                on("teamModeChanged", teamModeChanged)
                on("winConditionChanged", winConditionChanged)
                on("teamChanged", teamChanged)
                on("roomNameChanged", roomNameChanged)
                on("maxPlayersChanged", maxPlayersChanged)
                on("playBeatmap", playBeatmap)
                on("roomStatusChanged", roomStatusChanged)
                on("chatMessage", chatMessage)
                on("liveScoreData", liveScoreData)
                on("playerJoined", playerJoined)
                on("playerLeft", playerLeft)
                on("allPlayersBeatmapLoadComplete", allPlayersBeatmapLoadComplete)
                on("allPlayersSkipRequested", allPlayersSkipRequested)
                on("allPlayersScoreSubmitted", allPlayersScoreSubmitted)
            }

            // During reconnection, reuse the RoomScene. Creating a new one would:
            // - replace roomEventListener / playerEventListener with a scene that is never displayed (see
            //   onRoomConnect for more details; essentially, its show() method is never called during reconnection), and
            // - leave the on-screen scene as a dead UI shell that can never receive events.
            // Instead, update the existing scene's room reference in-place and re-register it as the active listener,
            // then forward the connect event to it.
            // The room is joined from multiplayer, whose client is there unless it was left meanwhile.
            val client = OsuGame.multiplayer ?: run {
                logMultiplayer("WARNING: initialConnection received outside multiplayer, ignoring it.")
                return@Listener
            }

            val existingScene = if (client.isReconnecting) client.roomScene else null

            val scene = if (existingScene != null) {
                existingScene.room = room

                // Re-register the existing scene as the event listener in case something
                // inadvertently replaced it while the reconnection was in flight.
                playerEventListener = existingScene
                roomEventListener = existingScene

                existingScene
            } else RoomScene(client, room)

            client.room = room
            client.player = localPlayer
            client.roomScene = scene

            // What the server received isn't sent again, nor what's left of a round that's over, and the rest is.
            if (recovery.roundInProgress) {
                outbox.received(match.roundId!!, recovery.received)
            } else {
                outbox.keepRound(null)
            }
            outbox.resend(expectedSocket)

            // onRoomConnect triggers UI mutations (updateInformation, updatePlayerList, show, etc.), so we move its
            // operations to the update thread, and then what the reconnection missed.
            Verktex.scheduleOnUpdate {
                scene.onRoomConnect(room)

                recovery.chat.forEach { message -> scene.onRoomChatMessage(message.uid, message.message) }
                if (recovery.matchStart) scene.onRoomMatchStart()
                if (recovery.matchSkip) scene.onRoomMatchSkip()
                recovery.finalScores?.let { scores ->
                    scene.onRoomFinalLeaderboard(scores.decodeEach<MatchScorePayload>().map { score -> score.toScoreInfo() })
                }
            }
        } catch (e: Exception) {
            logMultiplayer("ERROR: initialConnection handler threw an exception: ${e::class.simpleName} — ${e.message}")
            logMultiplayer(e)

            roomEventListener?.onRoomConnectFail("Unexpected error processing server room state: ${e.message}")

            socket = null

            expectedSocket.off()
            expectedSocket.disconnect()
        }
    }

    private val playerJoined = Listener {
        logMultiplayer("RECEIVED: playerJoined -> ${it.contentToString()}")

        val json = it[0] as? JsonObject ?: run {
            logMultiplayer("WARNING: playerJoined — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        val player = try {
            decodePayload<PlayerPayload>(json).toRoomPlayer()
        } catch (e: Exception) {
            logMultiplayer("WARNING: playerJoined — malformed player: ${it.contentToString()}")
            return@Listener
        }

        playerEventListener?.onPlayerJoin(player)
    }

    private val playerLeft = Listener {

        logMultiplayer("RECEIVED: playerLeft -> ${it.contentToString()}")
        val uid = (it[0] as? String)?.toLongOrNull() ?: run {
            logMultiplayer("WARNING: playerLeft — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        playerEventListener?.onPlayerLeft(uid)
    }

    private val allPlayersBeatmapLoadComplete = Listener {

        logMultiplayer("RECEIVED: allPlayersBeatmapLoadComplete")
        match.allLoaded = true
        roomEventListener?.onRoomMatchStart()
    }

    private val allPlayersSkipRequested = Listener {

        logMultiplayer("RECEIVED: allPlayersSkipRequested")
        match.allSkipped = true
        roomEventListener?.onRoomMatchSkip()
    }

    private val allPlayersScoreSubmitted = Listener {

        val array = it[0] as? JsonArray ?: run {
            logMultiplayer("WARNING: allPlayersScoreSubmitted — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }

        logMultiplayer("RECEIVED: allPlayersScoreSubmitted\n${array}")

        // The round is over: what's left of it isn't sent anymore.
        match.resultsReceived = true
        outbox.keepRound(null)

        roomEventListener?.onRoomFinalLeaderboard(array.decodeEach<MatchScorePayload>().map { score -> score.toScoreInfo() })
    }

    private fun createErrorListener(expectedSocket: RoomSocket) = Listener {
        if (socket !== expectedSocket) return@Listener

        logMultiplayer("RECEIVED: error -> ${it.contentToString()}")

        val error = it[0] as? String ?: run {
            logMultiplayer("WARNING: error — unexpected payload type: ${it.contentToString()}")
            return@Listener
        }
        roomEventListener?.onServerError(error)
    }

    // Default listeners

    private fun createConnectErrorListener(expectedSocket: RoomSocket) = Listener {
        if (socket !== expectedSocket) {
            return@Listener
        }

        logMultiplayer("RECEIVED: connect_error -> ${it.contentToString()}")

        roomEventListener?.onRoomConnectFail(it[0].toString())

        socket = null

        expectedSocket.off()
        expectedSocket.disconnect()
    }

    private fun createDisconnectListener(expectedSocket: RoomSocket) = Listener {
        if (socket !== expectedSocket) return@Listener

        logMultiplayer("RECEIVED: disconnect -> ${it.contentToString()}")

        val reason = it.getOrNull(0) as? String

        roomEventListener?.onRoomDisconnect(
            reason = reason,
            // Socket was manually disconnected by either server or client.
            byUser = reason == "io server disconnect" || reason == "io client disconnect"
        )

        socket = null

        expectedSocket.off()
        expectedSocket.disconnect()
    }


    // Emitters

    /**
     * Connect to the specified room, if success it'll call [IRoomEventListener.onRoomConnect] if not
     * [IRoomEventListener.onRoomConnectFail]
     */
    suspend fun connectToRoom(roomId: Long, roomPassword: String? = null, multiplayerSessionID: String? = null) {
        lastRoomPassword = roomPassword

        if (multiplayerSessionID == null) {
            match = MatchSession()
            outbox.clear()
        }

        val identity = MultiplayerIdentity.authorized()
        val userId = identity.userId
        val gameSessionId = identity.sessionId
        val password = roomPassword?.takeUnless { it.isBlank() }
        val sign = identity.sign(SignPayloads.connect(roomId, userId, gameSessionId, multiplayerSessionID, password))

        val oldSocket = socket
        socket = null

        oldSocket?.off()
        oldSocket?.disconnect()

        val url = "${LobbyAPI.HOST}/$roomId"
        val auth = mutableMapOf<String, String>()
        auth["uid"] = userId.toString()
        auth["gameSessionID"] = gameSessionId
        auth["version"] = API_VERSION.toString()

        if (multiplayerSessionID != null) {
            auth["multiplayerSessionID"] = multiplayerSessionID
        }

        if (sign != null) {
            auth["sign"] = sign
        }

        if (password != null) {
            auth["password"] = password
        }

        // Not signed: the server sends the chat messages after it.
        val lastChatId = match.latestChatId
        if (multiplayerSessionID != null && lastChatId != null) {
            auth["lastChatId"] = lastChatId.toString()
        }

        logMultiplayer("Starting connection -> $roomId, $userId")

        val newSocket = if (BuildSettings.MOCK_MULTIPLAYER) MockSocket(userId) else RoomSocket.factory.create(url, auth)

        socket = newSocket

        newSocket.apply {

            on("initialConnection", createInitialConnectionListener(this))
            on("error", createErrorListener(this))

            on(RoomSocket.EVENT_CONNECT_ERROR, createConnectErrorListener(this))
            on(RoomSocket.EVENT_DISCONNECT, createDisconnectListener(this))

        }.connect()
    }

    /**
     * Disconnect from socket.
     */
    fun disconnect() {
        socket?.apply {
            logMultiplayer("Disconnected from socket.")
            off()
            disconnect()
        }

        socket = null
    }

    // Host only

    /**
     * Change room beatmap.
     */
    @JvmOverloads
    @JvmStatic
    fun changeBeatmap(md5: String? = null, title: String? = null, artist: String? = null, version: String? = null, creator: String? = null) {

        // The fields given alone.
        val json = NetworkJson.encodeToJsonElement(BeatmapChange(md5, title, artist, version, creator))

        socket?.emit("beatmapChanged", json) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'beatmapChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: beatmapChanged -> $md5, $title, $artist, $version, $creator")
    }

    /**
     * Kick player from room.
     */
    fun kickPlayer(uid: Long) {
        socket?.emit("playerKicked", uid.toString()) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'playerKicked' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: playerKicked -> $uid")
    }

    /**
     * Notify all clients to start loading beatmap.
     */
    fun notifyMatchPlay() {
        socket?.emit("playBeatmap") ?: run {
            logMultiplayer("WARNING: Tried to emit event 'playBeatmap' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: playBeatmap")
    }

    /**
     * Change room host.
     */
    fun setRoomHost(uid: Long) {
        socket?.emit("hostChanged", uid.toString()) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'hostChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: hostChanged -> $uid")
    }

    /**
     * Change room mods.
     */
    @JvmStatic
    fun setRoomMods(mods: String) {
        socket?.emit("roomModsChanged", NetworkJson.parseToJsonElement(mods) as JsonArray) ?: run {
			logMultiplayer("WARNING: Tried to emit event 'roomModsChanged' while socket is null.")
			return
		}
        logMultiplayer("EMITTED: roomModsChanged -> $mods")
    }

    /**
     * Change the remove slider lock setting.
     */
    fun setRoomRemoveSliderLock(isEnabled: Boolean) {
        val json = NetworkJson.encodeToJsonElement(GameplaySettingsChange(isRemoveSliderLock = isEnabled))

        socket?.emit("roomGameplaySettingsChanged", json) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'roomGameplaySettingsChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: roomGameplaySettingsChanged -> $json")
    }

    /**
     * Change `free mods` condition.
     */
    fun setRoomFreeMods(value: Boolean) {
        val json = NetworkJson.encodeToJsonElement(GameplaySettingsChange(isFreeMod = value))

        socket?.emit("roomGameplaySettingsChanged", json) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'roomGameplaySettingsChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: roomGameplaySettingsChanged -> $json")
    }

    /**
     * Change room team mode.
     */
    fun setRoomTeamMode(mode: TeamMode) {
        socket?.emit("teamModeChanged", mode.name) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'teamModeChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: teamModeChanged -> $mode")
    }

    /**
     * Change room win condition.
     */
    fun setRoomWinCondition(condition: WinCondition) {
        socket?.emit("winConditionChanged", condition.name) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'winConditionChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: winConditionChanged -> $condition")
    }

    /**
     * Change room name.
     */
    fun setRoomName(name: String) {
        socket?.emit("roomNameChanged", name) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'roomNameChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: roomNameChanged -> $name")
    }

    /**
     * Change room max players.
     */
    fun setRoomMaxPlayers(maxPlayers: Int) {
        socket?.emit("maxPlayersChanged", maxPlayers) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'maxPlayersChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: maxPlayersChanged -> $maxPlayers")
    }

    /**
     * Change room password.
     */
    fun setRoomPassword(password: String) {
        socket?.emit("roomPasswordChanged", password) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'roomPasswordChanged' while socket is null.")
            return
        }
        //logMultiplayer("EMITTED: roomPasswordChanged -> $password")
    }

    // All players

    /**
     * Submit the match score at the end of the game.
     */
    @JvmStatic
    fun submitFinalScore(json: JsonObject?) {
        match.scoreSent = true
        outbox.send(socket, "scoreSubmission", listOf(json), match.roundId)
        logMultiplayer("EMITTED: scoreSubmission\n$json")
    }

    /**
     * Submit the match score at the end of the game.
     */
    @JvmStatic
    fun submitLiveScore(json: JsonObject?) {
        socket?.emit("liveScoreData", json) ?: run {
            //logMultiplayer("WARNING: Tried to emit event 'liveScoreData' while socket is null.")
            return
        }

        // We don't indent here to avoid spam
        logMultiplayer("EMITTED: liveScoreData -> $json")
    }

    /**
     * Notify beatmap finish load.
     */
    fun notifyBeatmapLoaded() {
        match.loadSent = true
        outbox.send(socket, "beatmapLoadComplete", emptyList(), match.roundId)
        logMultiplayer("EMITTED: beatmapLoadComplete")
    }

    /**
     * Request skip.
     */
    fun requestSkip() {
        match.skipSent = true
        outbox.send(socket, "skipRequested", emptyList(), match.roundId)
        logMultiplayer("EMITTED: skipRequested")
    }

    /**
     * Send chat message.
     */
    fun sendMessage(message: String) {
        // Its id lets the server drop it when it's sent again after a reconnection.
        outbox.send(socket, "chatMessage", listOf(message, Uuid.random().toString()))
        //logMultiplayer("EMITTED: chatMessage -> $message")
    }

    /**
     * Change player status.
     */
    @JvmStatic
    fun setPlayerStatus(status: PlayerStatus) {
        socket?.emit("playerStatusChanged", status.name) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'playerStatusChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: playerStatusChanged -> $status")
    }

    /**
     * Change player mods.
     */
    @JvmStatic
    fun setPlayerMods(mods: String) {
        socket?.emit("playerModsChanged", NetworkJson.parseToJsonElement(mods) as JsonArray) ?: run {
			logMultiplayer("WARNING: Tried to emit event 'playerModsChanged' while socket is null.")
			return
		}

        logMultiplayer("EMITTED: playerModsChanged -> $mods")
    }

    /**
     * Change player team.
     */
    fun setPlayerTeam(team: RoomTeam) {
        socket?.emit("teamChanged", team.name) ?: run {
            logMultiplayer("WARNING: Tried to emit event 'teamChanged' while socket is null.")
            return
        }
        logMultiplayer("EMITTED: teamChanged -> $team")
    }


    @Serializable
    private class BeatmapChange(
        val md5: String? = null,
        val title: String? = null,
        val artist: String? = null,
        val version: String? = null,
        val creator: String? = null,
    )

    @Serializable
    private class GameplaySettingsChange(val isRemoveSliderLock: Boolean? = null, val isFreeMod: Boolean? = null)
}
