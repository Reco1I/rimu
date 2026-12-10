package com.osudroid.ui.hud

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Vec2
import kotlin.jvm.JvmField
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import com.reco1l.verktex.Logger

/**
 * The layout of the HUD, a skin.json's `HUD`: an array of its elements, each with its `type`, its
 * position (`x`, `y`), `anchor`, `origin` and `scale`, as osu!droid has them, and the size, transforms and
 * properties only rimu! reads (see [HUDSkinDataSerializer]). Elements of types the HUD doesn't know
 * are kept, the HUD skips them.
 */
@Serializable(with = HUDSkinDataSerializer::class)
data class HUDSkinData(val elements: List<HUDElementSkinData>) {


    /**
     * Whether the layout has an element of the type named [type], see [HUDElementSkinData.type].
     */
    fun hasElement(type: String) = elements.any { it.type == type }


    companion object {

        /**
         * The default layout data for the HUD.
         *
         * Based on the default skin layout from osu!droid version 1.8.2.1.
         */
        @JvmField
        val Default = HUDSkinData(
            listOf(
                HUDElementSkinData(
                    type = "accuracy_counter",
                    anchor = Anchor.TopRight,
                    origin = Anchor.TopRight,
                    scaleX = 0.6f * 0.96f,
                    scaleY = 0.6f * 0.96f,
                    position = Vec2(-17f, 9f)
                ),
                HUDElementSkinData(
                    type = "leaderboard",
                    anchor = Anchor.TopLeft,
                    origin = Anchor.TopLeft,
                    position = Vec2(0f, 83f)
                ),
                HUDElementSkinData(
                    type = "combo_counter",
                    anchor = Anchor.BottomLeft,
                    origin = Anchor.BottomLeft,
                    position = Vec2(10f, -10f),
                    scaleX = 1.28f,
                    scaleY = 1.28f
                ),
                HUDElementSkinData(
                    type = "pie_song_progress",
                    anchor = Anchor.TopRight,
                    origin = Anchor.CenterRight
                ),
                HUDElementSkinData(
                    type = "health_bar",
                    anchor = Anchor.TopLeft,
                    origin = Anchor.TopLeft
                ),
                HUDElementSkinData(
                    type = "score_counter",
                    anchor = Anchor.TopRight,
                    origin = Anchor.TopRight,
                    scaleX = 0.96f,
                    scaleY = 0.96f,
                    position = Vec2(-10f, 0f)
                ),
                HUDElementSkinData(
                    type = "back_button",
                    anchor = Anchor.CenterRight,
                    origin = Anchor.CenterRight,
                    position = Vec2(-20f, 0f)
                ),
                HUDElementSkinData(
                    type = "ur_counter",
                    anchor = Anchor.BottomRight,
                    origin = Anchor.BottomRight,
                    position = Vec2(-10f, -32f)
                ),
                HUDElementSkinData(
                    type = "avg_offset_counter",
                    anchor = Anchor.BottomRight,
                    origin = Anchor.BottomRight,
                    position = Vec2(-10f, -59f)
                ),
                HUDElementSkinData(
                    type = "hit_error_meter",
                    anchor = Anchor.BottomCenter,
                    origin = Anchor.BottomCenter
                )
            )
        )
    }

}

data class HUDElementSkinData(

    /**
     * The type of the element, by the name it has in skins (see `HUDElements`).
     */
    val type: String,

    /**
     * The offset of the element from the constraint.
     */
    val position: Vec2 = Vec2.Zero,

    /**
     * The anchor of the element.
     */
    val anchor: Vec2 = Anchor.Center,

    /**
     * The origin of the element.
     */
    val origin: Vec2 = Anchor.Center,

    /**
     * The scale applied to the element horizontally: what an element stretched to its size is drawn at, and what
     * osu!droid reads.
     */
    val scaleX: Float = 1f,

    /**
     * The scale applied to the element vertically, as [scaleX].
     */
    val scaleY: Float = 1f,

    /**
     * The width and height of an element laid out in its size (`HUDElement.isLaidOutInBox`), before its scale, or null
     * for its natural size.
     */
    val size: Vec2? = null,

    /**
     * The rotation of the element around each axis, in degrees.
     */
    val rotationX: Float = 0f,
    val rotationY: Float = 0f,
    val rotationZ: Float = 0f,

    /**
     * The skew of the element on each axis, in degrees.
     */
    val skewX: Float = 0f,
    val skewY: Float = 0f,

    /**
     * The opacity of the element.
     */
    val alpha: Float = 1f,

    /**
     * Whether the [anchor] was chosen by the player: the editor only picks the anchor closest to the element when it
     * wasn't.
     */
    val isAnchorManual: Boolean = false,

    /**
     * Whether the [origin] was chosen by the player, as [isAnchorManual].
     */
    val isOriginManual: Boolean = false,

    /**
     * The values of the element's own properties (see `HUDElementProperty`), by their keys.
     */
    val properties: JsonObject = EmptyJsonObject,

    /**
     * The keys of the element rimu! doesn't read, written back as they were.
     */
    val extra: JsonObject = EmptyJsonObject,
)

private val EmptyJsonObject = JsonObject(emptyMap())


/**
 * Reads and writes the HUD's layout as osu!droid does, a skin.json's `HUD` array, so osu!droid reads the layouts rimu!
 * writes: `type`, `x`, `y`, `anchor`, `origin` and a single `scale` are always written, what only rimu! reads only when
 * it isn't its default (`scaleX` and `scaleY` when they differ, with `scale` their average, and the `width` and
 * `height` of an element laid out in its size), and the keys rimu! doesn't know are kept.
 */
object HUDSkinDataSerializer : KSerializer<HUDSkinData> {

    private const val TAG = "HUDSkinDataSerializer"

    // What coercion (`coercedTo`) reads the elements as.
    @Serializable
    private class Element(
        val type: String,
        val x: Float = 0f,
        val y: Float = 0f,
        val anchor: String = "Center",
        val origin: String = "Center",
        val scale: Float = 1f,
        val scaleX: Float? = null,
        val scaleY: Float? = null,
        val width: Float? = null,
        val height: Float? = null,
        val rotationX: Float = 0f,
        val rotationY: Float = 0f,
        val rotationZ: Float = 0f,
        val skewX: Float = 0f,
        val skewY: Float = 0f,
        val alpha: Float = 1f,
        val manualAnchor: Boolean = false,
        val manualOrigin: Boolean = false,
        val properties: JsonObject? = null,
    )

    private val elements = ListSerializer(Element.serializer())

    private val knownKeys = (0 until Element.serializer().descriptor.elementsCount)
        .map { Element.serializer().descriptor.getElementName(it) }
        .toSet()

    override val descriptor: SerialDescriptor = SerialDescriptor("com.osudroid.ui.hud.HUDSkinData", elements.descriptor)

    override fun deserialize(decoder: Decoder): HUDSkinData {
        if (decoder !is JsonDecoder) {
            return HUDSkinData(decoder.decodeSerializableValue(elements).map { it.toSkinData(EmptyJsonObject) })
        }

        val array = decoder.decodeJsonElement().jsonArray

        return HUDSkinData(
            array.map { item ->
                val element = decoder.json.decodeFromJsonElement(Element.serializer(), item)
                val extra = JsonObject(item.jsonObject.filterKeys { it !in knownKeys })
                element.toSkinData(extra)
            }
        )
    }

    override fun serialize(encoder: Encoder, value: HUDSkinData) {
        if (encoder !is JsonEncoder) {
            throw SerializationException("The HUD layout is only written as JSON")
        }

        encoder.encodeJsonElement(JsonArray(value.elements.map { it.toJson() }))
    }


    private fun Element.toSkinData(extra: JsonObject) = HUDElementSkinData(
        type = type,
        position = Vec2(x, y),
        anchor = anchorFromName(anchor),
        origin = anchorFromName(origin),
        scaleX = scaleX ?: scale,
        scaleY = scaleY ?: scale,
        size = if (width != null && height != null) Vec2(width, height) else null,
        rotationX = rotationX,
        rotationY = rotationY,
        rotationZ = rotationZ,
        skewX = skewX,
        skewY = skewY,
        alpha = alpha,
        isAnchorManual = manualAnchor,
        isOriginManual = manualOrigin,
        properties = properties ?: EmptyJsonObject,
        extra = extra,
    )

    private fun HUDElementSkinData.toJson(): JsonObject {
        val json = LinkedHashMap<String, JsonElement>()

        json["type"] = JsonPrimitive(type)
        json["x"] = JsonPrimitive(position.x)
        json["y"] = JsonPrimitive(position.y)
        json["anchor"] = JsonPrimitive(Anchor.getName(anchor))
        json["origin"] = JsonPrimitive(Anchor.getName(origin))

        if (scaleX == scaleY) {
            json["scale"] = JsonPrimitive(scaleX)
        } else {
            // osu!droid only reads a single scale.
            json["scale"] = JsonPrimitive((scaleX + scaleY) / 2f)
            json["scaleX"] = JsonPrimitive(scaleX)
            json["scaleY"] = JsonPrimitive(scaleY)
        }

        size?.let {
            json["width"] = JsonPrimitive(it.x)
            json["height"] = JsonPrimitive(it.y)
        }

        fun putUnlessDefault(key: String, value: Float, default: Float) {
            if (value != default) json[key] = JsonPrimitive(value)
        }
        putUnlessDefault("rotationX", rotationX, 0f)
        putUnlessDefault("rotationY", rotationY, 0f)
        putUnlessDefault("rotationZ", rotationZ, 0f)
        putUnlessDefault("skewX", skewX, 0f)
        putUnlessDefault("skewY", skewY, 0f)
        putUnlessDefault("alpha", alpha, 1f)

        if (isAnchorManual) json["manualAnchor"] = JsonPrimitive(true)
        if (isOriginManual) json["manualOrigin"] = JsonPrimitive(true)
        if (properties.isNotEmpty()) json["properties"] = properties

        // The keys rimu! doesn't know, unless rimu! wrote them itself.
        extra.forEach { (key, value) -> if (key !in json && key !in knownKeys) json[key] = value }

        return JsonObject(json)
    }

    // A skin with an anchor rimu! doesn't know keeps the rest of its configuration.
    private fun anchorFromName(name: String) = try {
        Anchor.getFromName(name)
    } catch (_: IllegalArgumentException) {
        Logger.w(TAG, "Unknown anchor \"$name\", using Center instead")
        Anchor.Center
    }
}
