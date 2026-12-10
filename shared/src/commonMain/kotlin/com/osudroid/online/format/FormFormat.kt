@file:OptIn(ExperimentalSerializationApi::class)

package com.osudroid.online.format

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.AbstractEncoder
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.serializer

/**
 * Writes a request's `@Serializable` class as form fields, in the order of its properties and named by their serial
 * names. Null properties are left out, numbers are written as Kotlin writes them, booleans as `1` and `0` and enums by
 * their serial names. Encode-only.
 */
object FormFormat {

    val serializersModule: SerializersModule = EmptySerializersModule()

    fun <T> encode(serializer: SerializationStrategy<T>, value: T): List<Pair<String, String>> {
        val fields = mutableListOf<Pair<String, String>>()
        serializer.serialize(FormEncoder(fields), value)
        return fields
    }

    inline fun <reified T> encode(value: T): List<Pair<String, String>> = encode(serializersModule.serializer<T>(), value)
}

private class FormEncoder(private val fields: MutableList<Pair<String, String>>) : AbstractEncoder() {

    override val serializersModule: SerializersModule get() = FormFormat.serializersModule

    private var descriptor: SerialDescriptor? = null
    private var name = ""

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder {
        if (this.descriptor != null || (descriptor.kind != StructureKind.CLASS && descriptor.kind != StructureKind.OBJECT)) {
            throw SerializationException("A form is a class of primitive fields, not ${descriptor.serialName} in ${this.descriptor?.serialName}.")
        }
        this.descriptor = descriptor
        return this
    }

    override fun encodeElement(descriptor: SerialDescriptor, index: Int): Boolean {
        name = descriptor.getElementName(index)
        return true
    }

    override fun encodeNull() {}

    override fun encodeValue(value: Any) {
        fields += name to value.toString()
    }

    override fun encodeBoolean(value: Boolean) {
        fields += name to if (value) "1" else "0"
    }

    override fun encodeEnum(enumDescriptor: SerialDescriptor, index: Int) {
        fields += name to enumDescriptor.getElementName(index)
    }

    override fun encodeInline(descriptor: SerialDescriptor): Encoder = this
}
