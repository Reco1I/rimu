package com.osudroid.ui.hud

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull

/**
 * A setting of its own a kind of [HUDElement] has (see [HUDElement.properties]), such as the font of a counter: kept in
 * the element's `properties` of the skin.json by its [key], and edited from the HUD editor by its kind (a choice, a
 * number, a toggle).
 *
 * A value that can't be read (one of a newer version) leaves the property at its [default], and is kept in the skin as
 * it was until the property is changed.
 */
sealed class HUDElementProperty<T : Any>(

    /**
     * The key of the value in the element's `properties`.
     */
    val key: String,

    /**
     * What the HUD editor names the property.
     */
    val label: CharSequence,

    /**
     * The value of the property when the skin doesn't give one, not written to the skin.
     */
    val default: T,
) {

    /**
     * The value [json] is, null when it isn't one of this property.
     */
    abstract fun decode(json: JsonElement): T?

    /**
     * [value] as it's written to the skin.
     */
    abstract fun encode(value: T): JsonElement


    /**
     * One of [options], each written as its [Option.name].
     */
    class Choice<T : Any>(key: String, label: CharSequence, default: T, val options: List<Option<T>>) :
        HUDElementProperty<T>(key, label, default) {

        data class Option<T : Any>(val value: T, val name: String, val label: CharSequence)

        override fun decode(json: JsonElement) =
            (json as? JsonPrimitive)?.takeIf { it.isString }?.let { primitive -> options.find { it.name == primitive.content }?.value }

        override fun encode(value: T) = JsonPrimitive(options.first { it.value == value }.name)
    }

    /**
     * A number from [min] to [max], by [step]s.
     */
    class Number(key: String, label: CharSequence, default: Float, val min: Float, val max: Float, val step: Float) :
        HUDElementProperty<Float>(key, label, default) {

        override fun decode(json: JsonElement) = (json as? JsonPrimitive)?.floatOrNull?.coerceIn(min, max)

        override fun encode(value: Float) = JsonPrimitive(value)
    }

    /**
     * On or off.
     */
    class Toggle(key: String, label: CharSequence, default: Boolean) : HUDElementProperty<Boolean>(key, label, default) {

        override fun decode(json: JsonElement) = (json as? JsonPrimitive)?.booleanOrNull

        override fun encode(value: Boolean) = JsonPrimitive(value)
    }
}
