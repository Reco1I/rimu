package com.osudroid.multiplayer

import com.osudroid.ui.scenes.results.MultiplayerResultsScene

import com.osudroid.library.LibraryImport
import com.osudroid.OsuGame
import com.osudroid.game.play.Player
import com.osudroid.scoring.ScoreInfo
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.osudroid.utils.*
import kotlinx.serialization.json.JsonArray

import com.reco1l.verktex.Verktex
import com.osudroid.ui.scenes.songselect.SongSelect
import com.reco1l.verktex.Logger
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.multiplayer.api.data.Room
import com.osudroid.multiplayer.api.data.RoomPlayer
import com.osudroid.ui.scenes.LoaderScene
import com.osudroid.ui.hud.elements.HUDLeaderboard
import com.reco1l.verktex.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.reco1l.verktex.ui.toast.Toasts
import com.osudroid.online.OnlineManager
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.concurrent.Volatile
import com.osudroid.ui.scenes.multi.LobbyScene
import com.osudroid.ui.scenes.multi.RoomScene
import kotlinx.coroutines.withContext
import com.osudroid.UpdateDispatcher

/**
 * The multiplayer client, as osu!lazer's `MultiplayerClient`: the state of multiplayer from the lobby on, the room
 * joined, the local player in it, the reconnection, and the leaderboards the server sends. There's one while the game
 * is in multiplayer ([OsuGame.multiplayer], made by [enter] and dropped by [leave]).
 *
 * What only makes sense in a room takes it: the room's scenes and players keep it, and room-only functions declare it
 * as a context parameter (`context(multiplayer: MultiplayerClient)`, e.g. [setRoomMods], [toBoardItem]).
 */
class MultiplayerClient {

    /**
     * The current room scene.
     */
    var roomScene: RoomScene? = null

    /**
     * The current room, it can become `null` if socket disconnects.
     */
    var room: Room? = null

    /**
     * The player that correspond us according to client UID, it can become `null` if socket disconnects.
     */
    var player: RoomPlayer? = null

    /**
     * Indicates if the client is waiting for a reconnection.
     */
    @Volatile
    var isReconnecting = false

    /**
     * Array containing final leaderboard
     */
    var finalData: Array<ScoreInfo>? = null


    /**
     * Indicates if player is room host
     */
    val isRoomHost
        get() = player?.let { it.id == room?.host } ?: false

    /**
     * Determines if the player is connected to a room. This doesn't ensure that the connection to socket is currently
     * active; it can be under reconnection state.
     *
     * Note: Any event emitted during reconnection is ignored.
     */
    val isConnected
        get() = room != null

    /**
     * Whether the slider lock is removed, as the room's gameplay settings say while connected to a room
     * and as the player's settings say otherwise.
     */
    fun isRemoveSliderLock(): Boolean {
        //noinspection DataFlowIssue
        return if (isConnected) room!!.gameplaySettings.isRemoveSliderLock else Settings[OsuSettings.RemoveSliderLock]
    }


    /**
     * [CoroutineScope] used for reconnection.
     */
    private var reconnectionScope: CoroutineScope? = null

    /**
     * Active reconnection coroutine [Job].
     */
    private var reconnectionJob: Job? = null

    @Volatile
    private var attemptCount = 0

    @Volatile
    private var lastAttemptResponse: TimeMark? = null

    @Volatile
    private var isWaitingAttemptResponse = false

    @Volatile
    private var attemptStart: TimeMark? = null

    private val abandonReconnectionLock = SynchronizedObject()

    /**
     * Leaves multiplayer: the reconnection stops and the game is no longer in multiplayer.
     */
    fun leave() {
        cancelReconnection()

        if (OsuGame.multiplayer === this) {
            OsuGame.multiplayer = null
        }
    }


    // Leaderboard

    fun onLiveLeaderboard(array: JsonArray) {

        // Only for the attempt of the room shown, not one left.
        val hud = roomScene?.loader?.player?.takeIf { Verktex.scene === it }?.hud ?: return

        if (hud.hasElement(HUDLeaderboard::class)) {

            val itemsList = MutableList(array.size) { i ->
                jsonToScoreboardItem(array.getJsonObject(i)).apply { rank = i + 1 }
            }

            hud.forEachElement { element ->
                if (element is HUDLeaderboard) {
                    element.nextItems = itemsList
                }
            }
        }
    }

    fun onFinalLeaderboard(array: JsonArray) {

        finalData = null

        // Avoiding data parsing if user left the results
        if (Verktex.scene == roomScene || Verktex.scene is SongSelect) {
            return
        }

        if (array.size == 0) {
            logMultiplayer("WARNING: Server provided empty final leaderboard.")
            return
        }

        val list = mutableListOf<ScoreInfo>()

        for (i in 0 until array.size) {
            val json = array.optJsonObject(i) ?: continue
            list.add(jsonToScoreInfo(json))
        }

        if (list.isEmpty()) {
            return
        }

        // Replace server statistics with local in Head-to-Head mode.
        if (room?.isTeamVersus == false) {
            val ownScore = roomScene?.loader?.player?.score
            val ownScoreIndex = list.indexOfFirst { it.uid == OnlineManager.getInstance().userId }.takeUnless { it == -1 }

            if (ownScore != null) {
                if (ownScoreIndex == null) {
                    // This should never happen, but if the server leaderboard doesn't include the
                    // local player (e.g. username casing mismatch or API mismatch), append the local
                    // score so it remains visible rather than being silently omitted.
                    list.add(ownScore)
                    list.sortByDescending { it.totalScore }
                    logMultiplayer("WARNING: Player score wasn't found in final leaderboard.")
                } else {
                    list[ownScoreIndex] = ownScore
                }
            }
        }

        finalData = list.toTypedArray()

        // Reloading results screen
        (roomScene?.loader?.resultsScene as? MultiplayerResultsScene)?.updateLeaderboard()
    }


    // Reconnection

    /**
     * Cancels any active reconnection coroutine state. Should be called when leaving the room.
     */
    fun cancelReconnection() {
        isReconnecting = false

        reconnectionScope?.cancel()
        reconnectionScope = null
        reconnectionJob = null
    }

    /**
     * Permanently gives up on reconnecting: cancels the reconnection loop, shows the error toast, and navigates back to
     * the lobby (unless gameplay is currently active, in which case the navigation is deferred to the game-end flow).
     *
     * If a second caller races in after the first has already set [isReconnecting] to `false`, it is a no-op.
     * This ensures the two independent exit paths (30-second absolute timeout in the coroutine loop and the max-attempt
     * guard in [onReconnectAttempt]) cannot both execute the toast + `back()` sequence.
     */
    private fun abandonReconnection() {
        synchronized(abandonReconnectionLock) {
            if (!isReconnecting) {
                return
            }

            isReconnecting = false

            reconnectionJob?.cancel()
            reconnectionJob = null

            // Release UI await-locks so the room scene is interactive after the error toast,
            // even when navigation is deferred because a game session is still active.
            roomScene?.apply {
                isWaitingForBeatmapChange.store(false)
                isWaitingForStatusChange.store(false)
                isWaitingForModsChange.store(false)
            }

            Toasts.showLong("The connection to server has been lost, please check your internet connection.")

            // Do not interrupt an active game session; the teardown will happen naturally
            // when the player finishes (or abandons) the game.
            if (Verktex.scene !is Player) {
                Verktex.scheduleOnUpdate { roomScene?.back() }
            }
        }
    }

    fun onReconnectAttempt(success: Boolean) {

        lastAttemptResponse = TimeSource.Monotonic.markNow()

        if (success) {
            isReconnecting = false

            roomScene?.chat?.onSystemChatMessage("Connection was successfully restored.", "#459FFF")
        } else if (attemptCount < 5) {
            attemptCount++

            roomScene?.chat?.onSystemChatMessage("Failed to reconnect, trying again in 5 seconds...", "#FFBFBF")
        } else {
            // Max attempts reached — delegate to the shared exit path.
            abandonReconnection()
        }

        isWaitingAttemptResponse = false
    }

    fun onReconnect() {
        if (isReconnecting) {
            logMultiplayer("WARNING: onReconnect() called while already trying to reconnect.")
            return
        }
        isReconnecting = true

        // Cancel any leftover job from a previous session and create a fresh scope with an
        // explicit SupervisorJob so the scope itself can be canceled if needed.
        reconnectionJob?.cancel()
        reconnectionJob = null

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        reconnectionScope = scope

        attemptCount = 0
        val reconnectionStart = TimeSource.Monotonic.markNow()
        lastAttemptResponse = null

        reconnectionJob = scope.launch {

            while (isReconnecting) {
                // Absolute timeout exceeded — delegate to the shared exit path.
                if (reconnectionStart.elapsedNow() >= 30.seconds) {
                    abandonReconnection()
                    return@launch
                }

                // Still waiting for the server to respond to the last attempt.
                // If 8 seconds pass with no response (connect_error, disconnect, or initialConnection), treat it as a
                // failure so the loop can retry rather than burning the entire 30s window on one unresponsive socket.
                if (isWaitingAttemptResponse) {
                    if (attemptStart.let { it == null || it.elapsedNow() >= 8.seconds }) {
                        onReconnectAttempt(false)
                    } else {
                        delay(250.milliseconds)
                    }

                    continue
                }

                // Inter-attempt cooldown: sleep for the exact remaining time rather than
                // busy-spinning until the 5-second window has elapsed.
                val sinceLastResponse = lastAttemptResponse?.elapsedNow() ?: Duration.INFINITE
                if (sinceLastResponse < 5.seconds) {
                    delay(5.seconds - sinceLastResponse)
                    continue
                }

                // Snapshot room once — it can be nulled on another thread by teardownSession()
                // between the isReconnecting guard above and the connectToRoom call below.
                val room = room ?: run {
                    abandonReconnection()
                    return@launch
                }

                try {
                    RoomAPI.connectToRoom(
                        roomId = room.id,
                        userId = OnlineManager.getInstance().userId,
                        gameSessionId = OnlineManager.getInstance().sessionId,
                        roomPassword = RoomAPI.lastRoomPassword,
                        multiplayerSessionID = room.sessionID
                    )

                    isWaitingAttemptResponse = true
                    attemptStart = TimeSource.Monotonic.markNow()
                } catch (e: Exception) {
                    logMultiplayer(e)

                    // In this case the client didn't even succeed while creating the socket.
                    onReconnectAttempt(false)
                }

            }
        }
    }

    companion object {

        /**
         * Enters multiplayer, with the client of the game when it's already in multiplayer.
         */
        fun enter(): MultiplayerClient {
            return OsuGame.multiplayer ?: MultiplayerClient().also { OsuGame.multiplayer = it }
        }

        //region Connection

        /**
         * Connects to the room of an invite link, from the [pathSegments] of the link: the ID of the room,
         * then its password if it has one.
         */
        fun connectFromLink(pathSegments: List<String>) {

            if (OsuGame.multiplayer?.isConnected == true) {
                return
            }

            OsuGame.music.isGaming = true
            enter()

            OsuGame.scope.launch {

                try {
                    LoaderScene().show()

                    // The room's beatmap may be among the archives not imported yet.
                    LibraryImport.refresh()

                    val roomID = pathSegments[0].toLong()
                    val password = if (pathSegments.size > 1) pathSegments[1] else null

                    RoomAPI.connectToRoom(
                        roomId = roomID,
                        userId = OnlineManager.getInstance().userId,
                        gameSessionId = OnlineManager.getInstance().sessionId,
                        roomPassword = password
                    )

                } catch (e: Exception) {
                    Toasts.showLong("Failed to connect to the room: ${e::class.simpleName} - ${e.message}")
                    Logger.e("LobbyScene", "Failed to connect to room.", e)

                    withContext(UpdateDispatcher) { Verktex.pushScene(LobbyScene()) }
                }

            }
        }

        //endregion
    }
}

/**
 * Logs a message of multiplayer.
 */
fun logMultiplayer(text: String) {
    Logger.i("Multiplayer", text)
}

/**
 * Logs an exception of multiplayer.
 */
fun logMultiplayer(e: Throwable) {
    Logger.e("Multiplayer", "An exception has been thrown.", e)
}
