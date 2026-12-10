@file:OptIn(ExperimentalSerializationApi::class)

package com.osudroid.online.format

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialInfo
import kotlinx.serialization.SerializationException
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.StringFormat
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.AbstractDecoder
import kotlinx.serialization.encoding.AbstractEncoder
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.CompositeDecoder.Companion.DECODE_DONE
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule

/**
 * The format of osu!droid's game API: lines of *records*, each a class whose properties are written in their declaration
 * order, separated by whitespace (see docs/online-api.md).
 *
 * - A class is a record, one line. Its properties are primitives, enums (by their serial name), or anything a serializer
 *   reads and writes as a string. Booleans are `1` and `0` (`true` and `false` are read too).
 * - A record that runs out of fields before the end of its class leaves the rest to their defaults, which is how trailing
 *   optional fields are read; a property without a default then fails with a [SerializationException].
 * - Only a property marked [LineRest], its last, may contain whitespace: it takes the rest of the line. A record with
 *   more fields than its class has properties is malformed.
 * - A `List` of records is a record per line, blank lines left out.
 *
 * The same `@Serializable` classes can be read from JSON (by name rather than by position), so the server may switch
 * formats without the models changing.
 */
sealed class LineFormat(override val serializersModule: SerializersModule) : StringFormat {

    /**
     * The format without a serializers module.
     */
    companion object Default : LineFormat(EmptySerializersModule())

    override fun <T> decodeFromString(deserializer: DeserializationStrategy<T>, string: String): T =
        decodeFromLines(deserializer, string.lines())

    /**
     * Decodes [lines] (one record, or a list of them) with [deserializer].
     */
    fun <T> decodeFromLines(deserializer: DeserializationStrategy<T>, lines: List<String>): T =
        deserializer.deserialize(LinesDecoder(this, lines.filter { it.isNotBlank() }))

    override fun <T> encodeToString(serializer: SerializationStrategy<T>, value: T): String {
        val lines = mutableListOf<String>()
        serializer.serialize(LinesEncoder(this, lines), value)
        return lines.joinToString("\n")
    }
}

/**
 * Marks the last property of a record as the rest of its line, which may contain whitespace (such as a player's name).
 */
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class LineRest

/**
 * A response or a record that doesn't follow the line format.
 */
class LineFormatException(message: String) : SerializationException(message)

private val WHITESPACE = Regex("\\s+")

private fun SerialDescriptor.isRecord() = kind == StructureKind.CLASS || kind == StructureKind.OBJECT

private fun SerialDescriptor.restIndex(): Int {
    for (i in 0 until elementsCount) {
        if (getElementAnnotations(i).any { it is LineRest }) {
            if (i != elementsCount - 1) {
                throw LineFormatException("$serialName: only its last property can be @LineRest.")
            }
            return i
        }
    }
    return -1
}

//region Decoding

/**
 * The document: a record, or a list of them.
 */
private class LinesDecoder(private val format: LineFormat, private val lines: List<String>) : AbstractDecoder() {

    override val serializersModule: SerializersModule get() = format.serializersModule

    override fun decodeElementIndex(descriptor: SerialDescriptor): Int =
        throw LineFormatException("A document has no elements.")

    override fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder = when {
        descriptor.kind == StructureKind.LIST -> RecordListDecoder(format, lines)
        descriptor.isRecord() -> {
            if (lines.size != 1) throw LineFormatException("Expected a record, got ${lines.size} lines.")
            RecordDecoder(format, lines[0], descriptor)
        }
        else -> throw LineFormatException("${descriptor.serialName} isn't a record or a list of records.")
    }

    // A document of a single value.
    override fun decodeString(): String = lines.singleOrNull() ?: throw LineFormatException("Expected one line, got ${lines.size}.")
}

private class RecordListDecoder(private val format: LineFormat, private val lines: List<String>) : AbstractDecoder() {

    override val serializersModule: SerializersModule get() = format.serializersModule

    private var index = -1

    override fun decodeCollectionSize(descriptor: SerialDescriptor): Int = lines.size

    override fun decodeElementIndex(descriptor: SerialDescriptor): Int = if (++index < lines.size) index else DECODE_DONE

    override fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder {
        if (!descriptor.isRecord()) throw LineFormatException("A list's items must be records, not ${descriptor.serialName}.")
        return RecordDecoder(format, lines[index], descriptor)
    }
}

private class RecordDecoder(
    private val format: LineFormat,
    line: String,
    private val descriptor: SerialDescriptor,
) : AbstractDecoder() {

    override val serializersModule: SerializersModule get() = format.serializersModule

    private val fields: List<String>

    private var index = -1

    init {
        val tokens = line.trim().split(WHITESPACE)
        val rest = descriptor.restIndex()

        fields = when {
            rest >= 0 && tokens.size > rest -> tokens.take(rest) + tokens.drop(rest).joinToString(" ")
            tokens.size > descriptor.elementsCount -> throw LineFormatException(
                "${descriptor.serialName}: ${tokens.size} fields for ${descriptor.elementsCount} properties in '$line'."
            )
            else -> tokens
        }
    }

    override fun decodeElementIndex(descriptor: SerialDescriptor): Int = if (index + 1 < fields.size) ++index else DECODE_DONE

    private val field: String get() = fields[index]

    private fun invalid(expected: String): Nothing =
        throw LineFormatException("${descriptor.serialName}.${descriptor.getElementName(index)}: '$field' isn't $expected.")

    override fun decodeNotNullMark(): Boolean = true

    override fun decodeString(): String = field

    override fun decodeBoolean(): Boolean = when (field) {
        "1", "true" -> true
        "0", "false" -> false
        else -> invalid("a boolean")
    }

    override fun decodeByte(): Byte = field.toByteOrNull() ?: invalid("a Byte")
    override fun decodeShort(): Short = field.toShortOrNull() ?: invalid("a Short")
    override fun decodeInt(): Int = field.toIntOrNull() ?: invalid("an Int")
    override fun decodeLong(): Long = field.toLongOrNull() ?: invalid("a Long")
    override fun decodeFloat(): Float = field.toFloatOrNull() ?: invalid("a Float")
    override fun decodeDouble(): Double = field.toDoubleOrNull() ?: invalid("a Double")
    override fun decodeChar(): Char = field.singleOrNull() ?: invalid("a single character")

    override fun decodeEnum(enumDescriptor: SerialDescriptor): Int =
        enumDescriptor.getElementIndex(field).takeIf { it >= 0 } ?: invalid("one of ${enumDescriptor.serialName}")

    override fun decodeInline(descriptor: SerialDescriptor): Decoder = this

    // The record began as it was made: anything else is a field that isn't one.
    override fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder =
        throw LineFormatException("${this.descriptor.serialName}.${this.descriptor.getElementName(index)}: a field can't be a ${descriptor.serialName}.")
}

//endregion

//region Encoding

private class LinesEncoder(private val format: LineFormat, private val lines: MutableList<String>) : AbstractEncoder() {

    override val serializersModule: SerializersModule get() = format.serializersModule

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder = when {
        descriptor.kind == StructureKind.LIST -> RecordListEncoder(format, lines)
        descriptor.isRecord() -> RecordEncoder(format, descriptor) { lines += it }
        else -> throw LineFormatException("${descriptor.serialName} isn't a record or a list of records.")
    }

    override fun encodeString(value: String) {
        lines += value
    }
}

private class RecordListEncoder(private val format: LineFormat, private val lines: MutableList<String>) : AbstractEncoder() {

    override val serializersModule: SerializersModule get() = format.serializersModule

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder {
        if (!descriptor.isRecord()) throw LineFormatException("A list's items must be records, not ${descriptor.serialName}.")
        return RecordEncoder(format, descriptor) { lines += it }
    }
}

private class RecordEncoder(
    private val format: LineFormat,
    private val descriptor: SerialDescriptor,
    private val onEnd: (String) -> Unit,
) : AbstractEncoder() {

    override val serializersModule: SerializersModule get() = format.serializersModule

    private val fields = mutableListOf<String>()
    private var index = -1
    private var hasOmitted = false

    override fun encodeElement(descriptor: SerialDescriptor, index: Int): Boolean {
        this.index = index
        return true
    }

    // The record began as it was made: anything else is a field that isn't one.
    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        throw LineFormatException("${this.descriptor.serialName}.${this.descriptor.getElementName(index)}: a field can't be a ${descriptor.serialName}.")

    override fun endStructure(descriptor: SerialDescriptor) {
        onEnd(fields.joinToString(" "))
    }

    override fun encodeNull() {
        hasOmitted = true
    }

    override fun encodeValue(value: Any) = field(value.toString())

    override fun encodeBoolean(value: Boolean) = field(if (value) "1" else "0")

    override fun encodeString(value: String) = field(value)

    override fun encodeEnum(enumDescriptor: SerialDescriptor, index: Int) = field(enumDescriptor.getElementName(index))

    override fun encodeInline(descriptor: SerialDescriptor): Encoder = this

    private fun field(value: String) {
        val name = "${descriptor.serialName}.${descriptor.getElementName(index)}"
        if (hasOmitted) throw LineFormatException("$name: only the last fields of a record can be null.")
        val isRest = descriptor.getElementAnnotations(index).any { it is LineRest }
        if (value.isEmpty() || (!isRest && value.any { it.isWhitespace() })) {
            throw LineFormatException("$name: '$value' can't be a field.")
        }
        fields += value
    }
}

//endregion
