package com.osudroid.multiplayer.api

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The events the server acknowledges, kept until it does, as upstream's `MultiplayerOutbox`: one that wasn't
 * acknowledged (the connection dropped, or it timed out) is sent again once the room is joined again, unless its round
 * is over or the server says it received it. One the server rejects isn't sent again. See "Multiplayer" in
 * docs/online-api.md.
 *
 * @param onRejected Called with the event and the reason the server rejected it.
 */
class Outbox(
    private val timeout: Duration = 5.seconds,
    private val onRejected: (event: String, reason: String?) -> Unit = { _, _ -> },
) {

    /**
     * An event waiting for its acknowledgement, of a round when [roundId] isn't null, which is then sent as its last
     * argument.
     */
    class Message(val event: String, val args: List<Any?>, val roundId: Long?) {
        val arguments get() = if (roundId != null) args + roundId else args
    }

    private val lock = SynchronizedObject()
    private val pending = mutableListOf<Message>()

    /**
     * The events still waiting for their acknowledgement.
     */
    val messages: List<Message> get() = synchronized(lock) { pending.toList() }

    /**
     * Sends [event] through [socket], or keeps it for the next connection when there's none.
     */
    fun send(socket: RoomSocket?, event: String, args: List<Any?>, roundId: Long? = null) {
        val message = Message(event, args, roundId)
        synchronized(lock) { pending += message }
        if (socket != null) emit(socket, message)
    }

    /**
     * Sends again what wasn't acknowledged, once the room was joined again through [socket].
     */
    fun resend(socket: RoomSocket) {
        messages.forEach { emit(socket, it) }
    }

    /**
     * Drops what belongs to another round than [roundId], over now, or to any round when it's null.
     */
    fun keepRound(roundId: Long?) = synchronized(lock) {
        pending.removeAll { it.roundId != null && it.roundId != roundId }
    }

    /**
     * Drops the events of [roundId] the server says it received.
     */
    fun received(roundId: Long, events: Set<String>) = synchronized(lock) {
        pending.removeAll { it.roundId == roundId && it.event in events }
    }

    fun clear() = synchronized(lock) { pending.clear() }

    private fun emit(socket: RoomSocket, message: Message) {
        socket.emitWithAck(message.event, message.arguments, timeout) { ack ->
            // No acknowledgement: kept to be sent again after a reconnection.
            val answer = ack?.firstOrNull() as? JsonObject ?: return@emitWithAck

            synchronized(lock) { pending.remove(message) }

            if (answer["ok"]?.jsonPrimitive?.booleanOrNull != true) {
                onRejected(message.event, answer["reason"]?.jsonPrimitive?.contentOrNull)
            }
        }
    }
}
