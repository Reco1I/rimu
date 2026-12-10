package com.osudroid.online.format

import kotlinx.serialization.DeserializationStrategy

/**
 * What the game API answered: its payload, or why it refused.
 */
sealed interface ServerResponse<out T> {

    class Success<out T>(val value: T) : ServerResponse<T>

    /**
     * @param message What to show the player.
     * @param hint What to do next, when the server says (e.g. a login's `RETRY after=5`).
     */
    class Failure(val message: String, val hint: String?) : ServerResponse<Nothing>
}

/**
 * How the game API's responses are read. [LineResponseFormat] is osu!droid's; a JSON one would decode the same
 * `@Serializable` payloads.
 */
interface ResponseFormat {

    /**
     * Reads [text], decoding a successful payload with [deserializer].
     *
     * @throws kotlinx.serialization.SerializationException If [text] isn't a response or its payload isn't a [T].
     */
    fun <T> decode(deserializer: DeserializationStrategy<T>, text: String): ServerResponse<T>
}

/**
 * The line format's responses: `SUCCESS` and the payload's lines, or `FAIL`, the message and an optional hint.
 */
object LineResponseFormat : ResponseFormat {

    override fun <T> decode(deserializer: DeserializationStrategy<T>, text: String): ServerResponse<T> {
        val lines = text.lines().let { if (it.lastOrNull()?.isEmpty() == true) it.dropLast(1) else it }.map { it.trimEnd('\r') }

        return when (lines.firstOrNull()) {
            "SUCCESS" -> ServerResponse.Success(LineFormat.decodeFromLines(deserializer, lines.drop(1)))
            "FAIL" -> ServerResponse.Failure(
                message = lines.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "Unknown server error",
                hint = lines.getOrNull(2)?.takeIf { it.isNotBlank() },
            )
            else -> throw LineFormatException("Not a response: '${lines.firstOrNull()?.take(64)}'.")
        }
    }
}
