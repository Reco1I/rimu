package com.osudroid.multiplayer.api

import com.osudroid.multiplayer.api.model.RecoveryPayload
import kotlinx.serialization.json.JsonArray

/**
 * What the client knows of the match in the room it's in: the round being played, what it sent and received of it,
 * and the last chat message received. A reconnection catches up from what the server tells of the match
 * ([RecoveryPayload]) with [recover].
 */
class MatchSession {

    /**
     * The round being played, as `playBeatmap` numbered it, null when the server doesn't number them.
     */
    var roundId: Long? = null
        private set

    /**
     * The id of the last chat message received, sent as `lastChatId` when joining the room again.
     */
    var latestChatId: Long? = null
        private set

    var loadSent = false
    var skipSent = false
    var scoreSent = false

    var allLoaded = false
    var allSkipped = false
    var resultsReceived = false

    /**
     * A new round started (`playBeatmap`).
     */
    fun startRound(roundId: Long?) {
        this.roundId = roundId
        loadSent = false
        skipSent = false
        scoreSent = false
        allLoaded = false
        allSkipped = false
        resultsReceived = false
    }

    /**
     * A chat message [id] was received: whether it's new, as a reconnection may send it again.
     */
    fun receiveChat(id: Long?): Boolean {
        if (id == null) return true

        val latest = latestChatId
        if (latest != null && id <= latest) return false

        latestChatId = id
        return true
    }

    /**
     * What a reconnection missed, to show as if it was received.
     *
     * @param chat The chat messages not received yet, in order.
     * @param matchStart Whether everyone loaded while the client waited for it.
     * @param matchSkip Whether everyone skipped while the client waited for it.
     * @param finalScores The final leaderboard of the round the client submitted its score for, when it didn't get it.
     * @param received The events of the round the server received, which aren't sent again.
     * @param roundInProgress Whether the round is still being played, otherwise what's left of it isn't sent again.
     */
    class Recovery(
        val chat: List<RecoveryPayload.ChatPayload>,
        val matchStart: Boolean,
        val matchSkip: Boolean,
        val finalScores: JsonArray?,
        val received: Set<String>,
        val roundInProgress: Boolean,
    )

    /**
     * Catches up with what the server tells of the match, returning what was missed.
     */
    fun recover(payload: RecoveryPayload): Recovery {
        val chat = payload.recentChat.sortedBy { it.id }.filter { receiveChat(it.id) }
        payload.latestChatId?.let { receiveChat(it) }

        val sameRound = roundId != null && roundId == payload.roundId
        val round = payload.round.takeIf { sameRound }

        val matchStart = round != null && round.allLoaded && loadSent && !allLoaded
        val matchSkip = round != null && round.allSkipped && skipSent && !allSkipped

        if (matchStart) allLoaded = true
        if (matchSkip) allSkipped = true

        val results = payload.lastResults?.takeIf { roundId != null && it.roundId == roundId && scoreSent && !resultsReceived }
        if (results != null) resultsReceived = true

        val received = buildSet {
            if (round?.loadReceived == true) add("beatmapLoadComplete")
            if (round?.skipReceived == true) add("skipRequested")
            if (round?.scoreReceived == true) add("scoreSubmission")
        }

        return Recovery(chat, matchStart, matchSkip, results?.scores, received, roundInProgress = round != null)
    }
}
