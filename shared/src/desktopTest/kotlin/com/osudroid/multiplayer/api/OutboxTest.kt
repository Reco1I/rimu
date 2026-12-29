package com.osudroid.multiplayer.api

import com.osudroid.multiplayer.api.model.RecoveryPayload
import com.osudroid.multiplayer.api.model.decodePayload
import kotlin.time.Duration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How the acknowledged events are kept until the server acknowledges them, and how a reconnection catches up.
 */
class OutboxTest {

    private fun fixture(name: String) = javaClass.classLoader.getResource("online/multi/$name")!!.readText()

    private fun ack(name: String): Array<out Any?> = arrayOf(Json.parseToJsonElement(fixture(name)).jsonObject)

    /**
     * A socket whose acknowledgements the test answers.
     */
    private class FakeSocket : RoomSocket {
        val sent = mutableListOf<Pair<String, List<Any?>>>()
        val waiting = mutableListOf<(Array<out Any?>?) -> Unit>()

        override fun on(event: String, listener: (Array<out Any?>) -> Unit) = Unit
        override fun off() = Unit
        override fun emit(event: String, vararg args: Any?) = Unit
        override fun connect() = Unit
        override fun disconnect() = Unit

        override fun emitWithAck(event: String, args: List<Any?>, timeout: Duration, onAck: (Array<out Any?>?) -> Unit) {
            sent += event to args
            waiting += onAck
        }

        fun answer(index: Int, ack: Array<out Any?>?) = waiting[index](ack)
    }

    @Test
    fun `an acknowledged event is dropped and one without acknowledgement is sent again`() {
        val outbox = Outbox()
        val socket = FakeSocket()

        outbox.send(socket, "chatMessage", listOf("hi", "uuid-1"))
        outbox.send(socket, "beatmapLoadComplete", emptyList(), roundId = 3)

        // The round's id is the last argument.
        assertEquals("beatmapLoadComplete" to listOf<Any?>(3L), socket.sent[1])

        socket.answer(0, ack("ack_ok.json"))
        socket.answer(1, null)
        assertEquals(listOf("beatmapLoadComplete"), outbox.messages.map { it.event })

        val reconnected = FakeSocket()
        outbox.resend(reconnected)
        assertEquals(listOf("beatmapLoadComplete" to listOf<Any?>(3L)), reconnected.sent)
    }

    @Test
    fun `a rejected event isn't sent again`() {
        val rejections = mutableListOf<Pair<String, String?>>()
        val outbox = Outbox(onRejected = { event, reason -> rejections += event to reason })
        val socket = FakeSocket()

        outbox.send(socket, "skipRequested", emptyList(), roundId = 3)
        socket.answer(0, ack("ack_rejected.json"))

        assertTrue(outbox.messages.isEmpty())
        assertEquals("skipRequested", rejections.single().first)
        assertTrue(rejections.single().second!!.isNotEmpty())
    }

    @Test
    fun `events wait for a connection, and a round's are dropped once it's over`() {
        val outbox = Outbox()
        outbox.send(null, "chatMessage", listOf("hi", "uuid-1"))
        outbox.send(null, "scoreSubmission", listOf(JsonObject(emptyMap())), roundId = 3)
        outbox.send(null, "skipRequested", emptyList(), roundId = 3)

        outbox.received(3, setOf("skipRequested"))
        assertEquals(listOf("chatMessage", "scoreSubmission"), outbox.messages.map { it.event })

        // A new round: the last one's events don't matter anymore, the chat does.
        outbox.keepRound(4)
        assertEquals(listOf("chatMessage"), outbox.messages.map { it.event })
    }

    @Test
    fun `a reconnection catches up with what it missed`() {
        val match = MatchSession()
        match.startRound(3)
        match.scoreSent = true
        assertTrue(match.receiveChat(14))

        val recovery = match.recover(decodePayload<RecoveryPayload>(Json.parseToJsonElement(fixture("initial_connection.json"))))

        // The chat after the last message received, and the results of the round it submitted its score for.
        assertEquals(listOf(15L), recovery.chat.map { it.id })
        assertEquals(15L, match.latestChatId)
        assertEquals(1, recovery.finalScores!!.size)
        assertTrue(match.resultsReceived)
        assertFalse(recovery.roundInProgress)

        // Caught up once.
        assertNull(match.recover(decodePayload<RecoveryPayload>(Json.parseToJsonElement(fixture("initial_connection.json")))).finalScores)
        assertFalse(match.receiveChat(15))
    }

    @Test
    fun `a reconnection during the round starts the match it waited for`() {
        val match = MatchSession()
        match.startRound(7)
        match.loadSent = true

        val payload = RecoveryPayload(roundId = 7, round = RecoveryPayload.RoundPayload(allLoaded = true, loadReceived = true))
        val recovery = match.recover(payload)

        assertTrue(recovery.matchStart)
        assertFalse(recovery.matchSkip)
        assertTrue(recovery.roundInProgress)
        assertEquals(setOf("beatmapLoadComplete"), recovery.received)

        // Another round's state isn't this one's.
        match.startRound(8)
        match.loadSent = true
        assertFalse(match.recover(payload).matchStart)
    }
}
