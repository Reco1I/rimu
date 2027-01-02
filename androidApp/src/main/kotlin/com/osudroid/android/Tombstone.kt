package com.osudroid.android

/**
 * Reads what matters of a tombstone, what Android writes of a native crash: a protocol buffer, of AOSP's
 * `system/core/debuggerd/proto/tombstone.proto`, whose field numbers these are.
 */
internal object Tombstone {

    /**
     * The signal, the abort message, the causes Android guesses and the backtrace of the thread that crashed.
     */
    fun describe(bytes: ByteArray): String {
        val tombstone = Message(bytes)
        val crashedThread = tombstone.number(6)

        return buildString {
            tombstone.message(10)?.let { signal ->
                append("Signal ${signal.number(1)} (${signal.text(2)}), code ${signal.number(3)} (${signal.text(4)})")
                if (signal.number(8) != 0L) {
                    append(", fault address 0x${signal.number(9).toULong().toString(16)}")
                }
                appendLine()
            }
            tombstone.text(14).ifEmpty { null }?.let { appendLine("Abort message: $it") }
            tombstone.messages(15).forEach { appendLine("Cause: ${it.text(1)}") }

            // A map: its entries have the thread's id as their key and the thread as their value.
            val thread = tombstone.messages(16).firstOrNull { it.number(1) == crashedThread }?.message(2)
            appendLine("Thread: ${thread?.text(2)}")

            thread?.messages(4)?.forEachIndexed { index, frame ->
                append("#${index.toString().padStart(2, '0')} pc ${frame.number(1).toULong().toString(16).padStart(16, '0')} ${frame.text(6)}")
                frame.text(4).ifEmpty { null }?.let { append(" ($it+${frame.number(5)})") }
                frame.text(8).ifEmpty { null }?.let { append(" (BuildId: $it)") }
                appendLine()
            }
        }.trim()
    }


    /**
     * The fields of a protocol buffer message, by their number: numbers as [Long]s and the rest as [ByteArray]s.
     */
    private class Message(private val bytes: ByteArray) {

        private val fields = mutableListOf<Pair<Int, Any>>()
        private var position = 0

        init {
            while (position < bytes.size) {
                val tag = readVarint()
                val field = (tag ushr 3).toInt()

                when (val type = (tag and 7).toInt()) {
                    0 -> fields += field to readVarint()
                    1 -> position += 8
                    2 -> {
                        val length = readVarint().toInt()
                        require(length in 0..bytes.size - position) { "A field of $length bytes" }
                        fields += field to bytes.copyOfRange(position, position + length)
                        position += length
                    }
                    5 -> position += 4
                    else -> throw IllegalArgumentException("A field of type $type")
                }
            }
        }

        private fun readVarint(): Long {
            var value = 0L
            var shift = 0

            while (true) {
                val byte = bytes[position++].toInt()
                value = value or ((byte and 0x7F).toLong() shl shift)
                if (byte and 0x80 == 0) return value
                shift += 7
            }
        }

        fun number(field: Int) = fields.firstOrNull { it.first == field }?.second as? Long ?: 0L

        fun text(field: Int) = (fields.firstOrNull { it.first == field }?.second as? ByteArray)?.decodeToString().orEmpty()

        fun message(field: Int) = messages(field).firstOrNull()

        fun messages(field: Int) = fields.filter { it.first == field }.mapNotNull { (_, value) -> (value as? ByteArray)?.let(::Message) }
    }
}
