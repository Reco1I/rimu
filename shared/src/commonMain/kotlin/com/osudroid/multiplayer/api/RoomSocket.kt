package com.osudroid.multiplayer.api

import kotlin.time.Duration

/**
 * A Socket.IO connection to a multiplayer room, see [KtorRoomSocket].
 *
 * Event arguments are strings, numbers, booleans, null, and kotlinx `JsonObject`s and `JsonArray`s.
 */
interface RoomSocket {

    /**
     * Calls [listener] with the arguments of each [event] received.
     */
    fun on(event: String, listener: (Array<out Any?>) -> Unit)

    /**
     * Removes all the listeners.
     */
    fun off()

    /**
     * Sends [event] with [args].
     */
    fun emit(event: String, vararg args: Any?)

    /**
     * Sends [event] with [args], asking the server to acknowledge it: [onAck] is called with the acknowledgement's
     * arguments, or with null when none came within [timeout] or the connection ended first.
     */
    fun emitWithAck(event: String, args: List<Any?>, timeout: Duration, onAck: (Array<out Any?>?) -> Unit)

    fun connect()

    fun disconnect()


    /**
     * Creates the sockets of the platform.
     */
    fun interface Factory {

        /**
         * Creates a socket to [url] that sends [auth] when connecting and doesn't reconnect by itself.
         */
        fun create(url: String, auth: Map<String, String>): RoomSocket
    }

    companion object {
        const val EVENT_CONNECT = "connect"
        const val EVENT_CONNECT_ERROR = "connect_error"
        const val EVENT_DISCONNECT = "disconnect"

        /**
         * The factory of the sockets, replaced in tests.
         */
        var factory: Factory = KtorRoomSocket.factory
    }
}
