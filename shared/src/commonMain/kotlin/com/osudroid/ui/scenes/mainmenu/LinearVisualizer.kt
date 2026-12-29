package com.osudroid.ui.scenes.mainmenu

import com.osudroid.OsuGame
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Canvas
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * The spectrum of the music playing as osu!lazer's logo visualisation draws it, laid along an edge
 * instead of around the logo: bars growing from the top edge down when [fromTop], from the bottom
 * one up otherwise.
 *
 * As lazer's, each of its [BARS] bars is a band of the spectrum. Every [UPDATE_INTERVAL] a bar rises
 * to its band if that's louder, the bands written a few bars further each time, so the spectrum
 * travels along the edge, and bars fall back in proportion to their height, the tall ones fast and
 * the short ones slowly. The bars are drawn [ROUNDS] times, each copy a part of the width further
 * along, translucent and additive: where copies overlap the bars are brighter, the tallest showing
 * fainter past the others. What overlaps is drawn once, as bright as the copies add up to, rather
 * than blended a copy at a time, which cost most of a frame on slow GPUs. Through kiai sections the
 * bars are twice as tall.
 *
 * The bars may reach past the component's height, up to [MAX_LENGTH] times it, which they approach
 * smoothly instead of being cut flat.
 */
class LinearVisualizer : Canvas() {

    /**
     * Whether the bars hang from the top edge instead of rising from the bottom one.
     */
    var fromTop = false

    /**
     * Whether the spectrum travels from right to left instead of from left to right.
     */
    var reverse = false

    /**
     * The thickest a bar is drawn, thinner when the width doesn't leave room for it.
     */
    var barThickness: Dimension.Fixed = 3f.dip

    /**
     * The height of a band of the spectrum at its loudest, relative to the component's height.
     */
    var magnitudeMultiplier = 7f


    private val music = OsuGame.music

    // Heights in relative units, 1 filling the height.
    private val amplitudes = FloatArray(BARS)

    // The lengths of the bars drawn, in pixels, and those of the bars sharing a slot.
    private val lengths = FloatArray(BARS)
    private val slotLengths = FloatArray(ROUNDS)

    // What 1, 2… overlapping bars add up to, made again when the color changes.
    private val layerColors = Array(ROUNDS) { Color4.White }
    private var layersColor: Color3? = null

    private var indexOffset = 0
    private var updateTimer = 0f


    init {
        blendMode = BlendMode.Additive
    }


    override fun onUpdate(clock: FrameClock) {
        val deltaTimeSec = clock.elapsedFrameTime

        updateTimer += deltaTimeSec
        if (updateTimer >= UPDATE_INTERVAL) {
            // Missed updates aren't caught up with, as lazer's.
            updateTimer %= UPDATE_INTERVAL
            updateAmplitudes()
        }

        // Proportional, with a little more so a short bar doesn't linger.
        val decay = deltaTimeSec * 1000f * DECAY_PER_MILLISECOND
        for (i in 0 until BARS) {
            amplitudes[i] = max(0f, amplitudes[i] - decay * (amplitudes[i] + 0.03f))
        }

        super.onUpdate(clock)
    }

    private fun updateAmplitudes() {
        // The raw spectrum of a 1024 points FFT, whose bands are half as wide as those of lazer's
        // 512 points: two of them make one of its bars.
        val spectrum = music.spectrum ?: return
        val multiplier = magnitudeMultiplier * if (RhythmManager.isKiai) 1f else NON_KIAI_FACTOR

        for (i in 0 until BARS) {
            val band = (i + indexOffset) % BARS
            val first = band * 2

            val magnitude = when {
                first + 1 < spectrum.size -> max(spectrum[first], spectrum[first + 1])
                first < spectrum.size -> spectrum[first]
                else -> 0f
            }
            val target = magnitude * multiplier

            if (target > amplitudes[i]) {
                amplitudes[i] = target
            }
        }

        indexOffset = (indexOffset + INDEX_CHANGE) % BARS
    }

    override fun onDraw(renderer: Renderer) {
        val width = bounds.width
        val height = bounds.height
        if (width <= 0f || height <= 0f) {
            return
        }

        val step = width / BARS
        // Whole pixels, as the edges of plain rectangles aren't antialiased.
        val thickness = max(1f, round(min(barThickness.toPixels(), step * 0.75f)))
        updateLayerColors()

        for (i in 0 until BARS) {
            lengths[i] = round(height * softLimit(amplitudes[i]))
        }

        for (slot in 0 until BARS) {
            // The rounds share the bars' slots, so their bars overlap rather than interleave: the
            // bars of the slot, from the shortest to the tallest.
            for (round in 0 until ROUNDS) {
                slotLengths[round] = lengths[(slot + round * BARS / ROUNDS) % BARS]
            }
            slotLengths.sort()

            val x = round(step * ((if (reverse) BARS - 1 - slot else slot) + 0.5f) - thickness / 2f)
            var start = 0f

            // From the end of a bar to the next one's, only the taller ones are left.
            for (shorter in 0 until ROUNDS) {
                val end = slotLengths[shorter]
                if (end <= start) {
                    continue
                }

                val color = layerColors[ROUNDS - shorter - 1]
                // Without a radius it's drawn by the color shader, much cheaper per pixel than the
                // one of boxes and lines.
                renderer.drawGradientRect(
                    x, if (fromTop) start else height - end, thickness, end - start,
                    color, color, color, color
                )
                start = end
            }
        }
    }

    private fun updateLayerColors() {
        val color = this.color
        if (color === layersColor) {
            return
        }
        layersColor = color

        for (i in 0 until ROUNDS) {
            // An alpha over 1 is multiplied by the component's before it's clamped.
            layerColors[i] = Color4(color.red, color.green, color.blue, i + 1f)
        }
    }

    // Approaches MAX_LENGTH instead of reaching it, as a limiter would: no bar is cut flat.
    private fun softLimit(amplitude: Float) = MAX_LENGTH * (1f - exp(-amplitude / MAX_LENGTH))


    private companion object {
        // osu!lazer's bars_per_visualiser, drawn over the whole width.
        const val BARS = 200

        // How many copies of the bars are drawn, a fraction of the width apart. Lazer's 5 go around
        // a circle, 4 along an edge.
        const val ROUNDS = 4

        const val UPDATE_INTERVAL = 0.05f

        // The bars the bands move along each update: lazer's 5 crosses the width in 2 seconds,
        // which is too fast along a straight edge.
        const val INDEX_CHANGE = 2

        // osu!lazer's.
        const val DECAY_PER_MILLISECOND = 0.0024f

        const val NON_KIAI_FACTOR = 0.5f

        const val MAX_LENGTH = 2f
    }
}
