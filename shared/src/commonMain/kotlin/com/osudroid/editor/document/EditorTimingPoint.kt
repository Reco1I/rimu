package com.osudroid.editor.document

import com.osudroid.beatmaps.constants.SampleBank

/**
 * A timing point of a beatmap, as its file has it: a line sets the timing (the BPM and the meter) or the slider
 * velocity, and always the hit sounds and the effects, from its [time] on.
 */
data class EditorTimingPoint(

    /**
     * Identifies the point through its changes, see [BeatmapDocument.nextId].
     */
    val id: Int,

    /**
     * The time it starts at, in milliseconds.
     */
    val time: Double,

    /**
     * The length of a beat in milliseconds for a [timing change][isTimingChange], otherwise the slider velocity as
     * osu! writes it: -100 divided by it. Some beatmaps have a slider velocity of NaN, for sliders without ticks.
     */
    val beatLength: Double,

    /**
     * How many beats a measure has.
     */
    val meter: Int = 4,

    /**
     * The bank of the hit sounds that don't choose theirs.
     */
    val sampleBank: SampleBank = SampleBank.Normal,

    /**
     * The index of the beatmap's own hit sounds used, 0 for the skin's.
     */
    val sampleIndex: Int = 0,

    /**
     * The volume of the hit sounds, from 0 to 100.
     */
    val volume: Int = 100,

    /**
     * Whether it sets the timing rather than the slider velocity: an uninherited point.
     */
    val isTimingChange: Boolean = false,

    /**
     * The bits of its effects, see [isKiai].
     */
    val effects: Int = 0
) {

    val isKiai: Boolean
        get() = effects and KIAI_BIT != 0

    /**
     * The beats per minute of a timing change.
     */
    val bpm: Double
        get() = 60000 / beatLength

    /**
     * How much faster than the beatmap's its sliders are, as the game reads it.
     */
    val sliderVelocity: Double
        get() = if (beatLength < 0) (100 / -beatLength).coerceIn(MIN_SLIDER_VELOCITY, MAX_SLIDER_VELOCITY) else 1.0

    fun withKiai(value: Boolean) = copy(effects = if (value) effects or KIAI_BIT else effects and KIAI_BIT.inv())

    fun withBpm(value: Double) = copy(beatLength = 60000 / value)

    fun withSliderVelocity(value: Double) = copy(beatLength = -100 / value.coerceIn(MIN_SLIDER_VELOCITY, MAX_SLIDER_VELOCITY))


    internal fun encode(timeOffset: Int) = listOf(
        formatNumber(time - timeOffset),
        formatNumber(beatLength),
        meter,
        sampleBank.ordinal,
        sampleIndex,
        volume,
        if (isTimingChange) 1 else 0,
        effects
    ).joinToString(",")

    companion object {
        const val MIN_SLIDER_VELOCITY = 0.1
        const val MAX_SLIDER_VELOCITY = 10.0

        private const val KIAI_BIT = 1

        /**
         * The timing point of [line], `null` for one the game doesn't read. What an old beatmap's lines lack is
         * given by its general section: [defaultBank] and [defaultVolume].
         */
        internal fun decode(line: String, id: Int, timeOffset: Int, defaultBank: SampleBank, defaultVolume: Int): EditorTimingPoint? {
            val fields = line.trim().split(',').map { it.trim() }.dropLastWhile { it.isEmpty() }
            if (fields.size < 2) {
                return null
            }

            fun int(index: Int, default: Int): Int? = if (index < fields.size) fields[index].toIntOrNull() else default

            val point = EditorTimingPoint(
                id = id,
                time = (fields[0].toFiniteDoubleOrNull() ?: return null) + timeOffset,
                beatLength = fields[1].toDoubleOrNull()?.takeIf { it.isNaN() || it.isInParseLimit } ?: return null,
                meter = int(2, 4)?.takeIf { it >= 1 } ?: return null,
                sampleBank = SampleBank.parse(int(3, defaultBank.ordinal) ?: return null),
                sampleIndex = int(4, 0) ?: return null,
                volume = int(5, defaultVolume) ?: return null,
                isTimingChange = fields.getOrNull(6)?.let { it == "1" } ?: true,
                effects = int(7, 0) ?: return null
            )

            return point.takeUnless { it.isTimingChange && it.beatLength.isNaN() }
        }
    }
}
