package com.osudroid.editor.document

import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.constants.SampleBank
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.reco1l.verktex.data.Vec2
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * A hit object of a beatmap, as its file has it. What only a slider or a spinner has is in its [shape].
 */
data class EditorHitObject(

    /**
     * Identifies the object through its changes, see [BeatmapDocument.nextId].
     */
    val id: Int,

    /**
     * The time it's hit at, in milliseconds.
     */
    val time: Double,

    /**
     * Where it is in the playfield, in osu!pixels.
     */
    val position: Vec2,

    val shape: Shape = Circle,

    /**
     * Whether it starts a combo. The first object and those after a spinner always do in the game.
     */
    val isNewCombo: Boolean = false,

    /**
     * How many combo colours are skipped as it starts a combo, from 0 to 7.
     */
    val comboOffset: Int = 0,

    /**
     * The hit sounds it adds to the normal one, as the bits of [HitSounds].
     */
    val sounds: Int = 0,

    val sample: HitSample = HitSample()
) {

    /**
     * What kind of object it is.
     */
    sealed interface Shape

    data object Circle : Shape

    data class Spinner(val endTime: Double) : Shape

    data class Slider(

        /**
         * How the curve goes through its anchors.
         */
        val pathType: SliderPathType,

        /**
         * The anchors after the head, relative to it. Two equal in a row split the curve there.
         */
        val anchors: List<Vec2>,

        /**
         * How many times it's gone through: 1 without repeats.
         */
        val slides: Int,

        /**
         * The length of one slide, in osu!pixels.
         */
        val length: Double,

        /**
         * The hit sounds of the head, each repeat and the tail, as [EditorHitObject.sounds]. The object's for those
         * it doesn't have.
         */
        val nodeSounds: List<Int> = emptyList(),

        /**
         * The banks of the head, each repeat and the tail, as the file has them (`normal:addition`). The object's
         * for those it doesn't have.
         */
        val nodeBanks: List<String> = emptyList()
    ) : Shape {

        /**
         * This slider going through its curve [value] times. The head's and the tail's hit sounds stay theirs, and
         * the repeats added sound as the object.
         */
        fun withSlides(value: Int, sounds: Int, sample: HitSample): Slider {
            val count = value.coerceIn(1, MAX_SLIDES)

            return copy(
                slides = count,
                nodeSounds = nodeSounds.resizeNodes(slides + 1, count + 1, sounds),
                nodeBanks = nodeBanks.resizeNodes(slides + 1, count + 1, sample.banks)
            )
        }

        private fun <T> List<T>.resizeNodes(current: Int, nodes: Int, default: T): List<T> {
            if (isEmpty() || current == nodes) {
                return this
            }
            val all = List(current) { getOrElse(it) { default } }
            val kept = all.dropLast(1).take(nodes - 1)

            return kept + List(nodes - 1 - kept.size) { default } + all.last()
        }
    }

    /**
     * Whether it adds the hit sound of [bit], one of [HitSounds].
     */
    fun hasSound(bit: Int) = sounds and bit != 0

    /**
     * This object with the hit sound of [bit], or without it, on every node of a slider.
     */
    fun withSound(bit: Int, enabled: Boolean): EditorHitObject {
        fun Int.with() = if (enabled) this or bit else this and bit.inv()

        return copy(
            sounds = sounds.with(),
            shape = if (shape is Slider) shape.copy(nodeSounds = shape.nodeSounds.map { it.with() }) else shape
        )
    }

    /**
     * This object with the sample [value]. A slider's nodes take its banks if they changed.
     */
    fun withSample(value: HitSample) = copy(
        sample = value,
        shape = if (shape is Slider && value.banks != sample.banks) shape.copy(nodeBanks = shape.nodeBanks.map { value.banks }) else shape
    )

    /**
     * The hit sounds of the edge [node] of a slider, as [sounds]: 0 is its head, and the last its tail.
     */
    fun nodeSoundsAt(node: Int): Int = (shape as? Slider)?.nodeSounds?.getOrNull(node) ?: sounds

    /**
     * The sample of the edge [node] of a slider: [sample] with the banks that edge has.
     */
    fun nodeSampleAt(node: Int): HitSample {
        val banks = (shape as? Slider)?.nodeBanks?.getOrNull(node)?.let { HitSample.decode(it) } ?: return sample
        return sample.copy(normalBank = banks.normalBank, additionBank = banks.additionBank)
    }

    /**
     * This slider with the hit sound of [bit], or without it, on its edge [node] alone.
     */
    fun withNodeSound(node: Int, bit: Int, enabled: Boolean): EditorHitObject {
        if (shape !is Slider) {
            return this
        }
        val nodes = List(shape.slides + 1, ::nodeSoundsAt)
        return copy(shape = shape.copy(nodeSounds = nodes.mapIndexed { i, sounds -> if (i != node) sounds else if (enabled) sounds or bit else sounds and bit.inv() }))
    }

    /**
     * This slider with the banks of [value] on its edge [node] alone.
     */
    fun withNodeSample(node: Int, value: HitSample): EditorHitObject {
        if (shape !is Slider) {
            return this
        }
        return copy(shape = shape.copy(nodeBanks = List(shape.slides + 1) { if (it == node) value.banks else nodeSampleAt(it).banks }))
    }

    /**
     * This object [delta] milliseconds later, a spinner's end too.
     */
    fun movedInTime(delta: Double) = copy(
        time = time + delta,
        shape = if (shape is Spinner) Spinner(shape.endTime + delta) else shape
    )


    internal fun encode(formatVersion: Int, timeOffset: Int): String {
        fun coordinate(value: Float) =
            if (formatVersion >= FIRST_DECIMAL_VERSION) formatNumber(value) else value.toInt().toString()

        val typeBit = when (shape) {
            is Circle -> HitObjectType.Normal.value
            is Slider -> HitObjectType.Slider.value
            is Spinner -> HitObjectType.Spinner.value
        }
        val type = typeBit or (if (isNewCombo) HitObjectType.NewCombo.value else 0) or (comboOffset shl 4)

        return buildString {
            append(coordinate(position.x)).append(',').append(coordinate(position.y)).append(',')
            append(formatNumber(time - timeOffset)).append(',').append(type).append(',').append(sounds).append(',')

            when (shape) {
                is Circle -> Unit

                is Slider -> {
                    append(shape.pathType.name[0])
                    for (anchor in shape.anchors) {
                        append('|').append(coordinate(position.x + anchor.x))
                        append(':').append(coordinate(position.y + anchor.y))
                    }
                    append(',').append(shape.slides).append(',').append(formatNumber(shape.length)).append(',')

                    val nodes = shape.slides + 1
                    append(List(nodes) { shape.nodeSounds.getOrElse(it) { sounds } }.joinToString("|")).append(',')
                    append(List(nodes) { shape.nodeBanks.getOrElse(it) { sample.banks } }.joinToString("|")).append(',')
                }

                // The game only reads whole ends.
                is Spinner -> append((shape.endTime - timeOffset).roundToLong()).append(',')
            }

            append(sample.encode())
        }
    }

    companion object {

        /**
         * The first version of the format, osu!lazer's, whose positions have decimals.
         */
        const val FIRST_DECIMAL_VERSION = 128

        /**
         * The most slides the game reads.
         */
        const val MAX_SLIDES = 9000

        /**
         * The hit object of [line], `null` for one the game doesn't read.
         */
        internal fun decode(line: String, id: Int, formatVersion: Int, timeOffset: Int): EditorHitObject? {
            val fields = line.trim().split(',').dropLastWhile { it.isEmpty() }
            if (fields.size < 5) {
                return null
            }

            val type = fields[3].toIntOrNull() ?: return null
            val head = decodePosition(fields[0], fields[1], formatVersion) ?: return null
            // As the game reads it, down to 512 too.
            val position = Vec2(head.x.coerceIn(0f, 512f), head.y.coerceIn(0f, 512f))

            val shape: Shape
            val sampleField: Int

            when (HitObjectType.valueOf(type % 16)) {
                HitObjectType.Normal, HitObjectType.NormalNewCombo -> {
                    shape = Circle
                    sampleField = 5
                }

                HitObjectType.Slider, HitObjectType.SliderNewCombo -> {
                    shape = decodeSlider(fields, position, formatVersion) ?: return null
                    sampleField = 10
                }

                // The rest is read as a spinner, but for a new combo alone. osu!mania's holds would be too.
                HitObjectType.Spinner -> {
                    if (type and HitObjectType.Spinner.value == 0) {
                        return null
                    }
                    shape = Spinner((fields.getOrNull(5)?.toIntOrNull() ?: return null).toDouble() + timeOffset)
                    sampleField = 6
                }

                else -> return null
            }

            return EditorHitObject(
                id = id,
                time = (fields[2].toFiniteDoubleOrNull() ?: return null) + timeOffset,
                position = position,
                shape = shape,
                isNewCombo = type and HitObjectType.NewCombo.value != 0,
                comboOffset = type and HitObjectType.ComboColorOffset.value shr 4,
                sounds = fields[4].toIntOrNull() ?: return null,
                sample = HitSample.decode(fields.getOrNull(sampleField)) ?: return null
            )
        }

        private fun decodeSlider(fields: List<String>, position: Vec2, formatVersion: Int): Slider? {
            if (fields.size < 8) {
                return null
            }

            val curve = fields[5].split('|').dropLastWhile { it.isEmpty() }
            val anchors = curve.drop(1).map { point ->
                val coordinates = point.split(':')
                if (coordinates.size < 2) {
                    return null
                }
                (decodePosition(coordinates[0], coordinates[1], formatVersion) ?: return null) - position
            }

            val slides = fields[6].toIntOrNull()?.takeIf { it <= MAX_SLIDES } ?: return null
            val nodeSounds = fields.getOrNull(8)?.takeIf { it.isNotEmpty() }?.split('|')?.map { it.toIntOrNull() ?: return null }

            return Slider(
                pathType = SliderPathType.parse(curve.firstOrNull()?.firstOrNull() ?: return null),
                anchors = anchors,
                slides = max(1, slides),
                length = max(0.0, fields[7].toFiniteDoubleOrNull() ?: return null),
                nodeSounds = nodeSounds.orEmpty(),
                nodeBanks = fields.getOrNull(9)?.takeIf { it.isNotEmpty() }?.split('|').orEmpty()
            )
        }

        private fun decodePosition(x: String, y: String, formatVersion: Int): Vec2? {
            val position = Vec2(x.toFloatOrNull() ?: return null, y.toFloatOrNull() ?: return null)
            if (position.x.isNaN() || position.y.isNaN()) {
                return null
            }
            return if (formatVersion >= FIRST_DECIMAL_VERSION) position else position.truncated()
        }
    }
}

/**
 * The bits of the hit sounds an object adds to the normal one.
 */
object HitSounds {
    const val WHISTLE = 2
    const val FINISH = 4
    const val CLAP = 8
}

/**
 * The hit sounds' samples of an object. What's 0 or [SampleBank.None] is the timing point's.
 */
data class HitSample(

    /**
     * The bank of the normal hit sound.
     */
    val normalBank: SampleBank = SampleBank.None,

    /**
     * The bank of the hit sounds added, the normal one's for none.
     */
    val additionBank: SampleBank = SampleBank.None,

    val index: Int = 0,
    val volume: Int = 0,

    /**
     * The file played instead of the normal hit sound, empty for none.
     */
    val filename: String = ""
) {

    /**
     * Its banks as a slider's nodes have them.
     */
    val banks: String
        get() = "${normalBank.ordinal}:${additionBank.ordinal}"

    internal fun encode() = "$banks:$index:$volume:$filename"

    companion object {

        internal fun decode(field: String?): HitSample? {
            if (field.isNullOrEmpty()) {
                return HitSample()
            }
            val parts = field.split(':')
            if (parts.size < 2) {
                return null
            }

            return HitSample(
                normalBank = SampleBank.parse(parts[0].toIntOrNull() ?: return null),
                additionBank = SampleBank.parse(parts[1].toIntOrNull() ?: return null),
                index = if (parts.size > 2) parts[2].toIntOrNull() ?: return null else 0,
                volume = if (parts.size > 3) max(0, parts[3].toIntOrNull() ?: return null) else 0,
                filename = parts.getOrElse(4) { "" }
            )
        }
    }
}

internal fun Vec2.truncated() = Vec2(x.toInt().toFloat(), y.toInt().toFloat())

internal fun Vec2.rounded() = Vec2(x.roundToInt().toFloat(), y.roundToInt().toFloat())
