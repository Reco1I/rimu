package com.osudroid.ui

import com.osudroid.beatmaps.RankedStatus
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.math.ColorInterpolation
import kotlin.math.ceil
import kotlin.math.pow

/**
 * A collection of colors used in osu!.
 */
object OsuColors {

    // Source from: https://github.com/ppy/osu/blob/b9b341affd4faea65cd29c9678385176628ace5d/osu.Game/Graphics/OsuColour.cs#L26
    private val starRatingColorSpectrum = LinearColorScale(
        listOf(
            0.1f to Color3(0xaaaaaa),
            0.1f to Color3(0x4290fb),
            1.25f to Color3(0x4fc0ff),
            2.0f to Color3(0x4fffd5),
            2.5f to Color3(0x7cff4f),
            3.3f to Color3(0xf6f05c),
            4.2f to Color3(0xff8068),
            4.9f to Color3(0xff4e6f),
            5.8f to Color3(0xc645b8),
            6.7f to Color3(0x6563de),
            7.7f to Color3(0x18158e),
            9.0f to Color3(0x000000)
        )
    )

    // Sourced from https://github.com/ppy/osu-web/blob/e510645e16af97997d3ce97624472b3f1fbe12a2/resources/js/utils/beatmap-helper.ts#L28.
    // Do note that the source has one more color in the range than the domain, which is unused.
    // In addition to that, gamma correction is ignored, following similar spectrum behavior of the star rating color itself.
    private val starRatingTextColorSpectrum = LinearColorScale(
        listOf(
            9.0f to Color3(0xF6F05C),
            9.9f to Color3(0xFF8068),
            10.6f to Color3(0xFF4E6F),
            11.5f to Color3(0xC645B8),
            12.4f to Color3(0x6563DE)
        )
    )

    /**
     * Retrieves the colour for a given point in the star range.
     */
    fun getStarRatingColor(point: Double): Color3 {
        // Mimics the MidpointRounding.AwayFromZero rounding from C#
        val sr = ceil(point).toFloat()

        if (sr < 0.1f) {
            return Color3(0xAAAAAA)
        }

        return starRatingColorSpectrum.get(sr)
    }

    /**
     * The color of a star rating told by text or a mark over a dark background: [getStarRatingColor]'s, lightened when it's
     * too dark to read. Over 6 stars, where the spectrum goes to black, it's its last bright color, and once it's
     * black ([isStarRatingBlack]) the color of the text over it.
     */
    fun getStarRatingColorOnDark(point: Double): Color3 {
        val color = when {
            isStarRatingBlack(point) -> getStarRatingTextColor(point)
            point > 6.0 -> Color3(0x6563DE)
            else -> getStarRatingColor(point)
        }

        // Mixed with white, which keeps the hue.
        return (0..10).firstNotNullOf { step ->
            val white = step / 10f
            Color3(color.red + (1f - color.red) * white, color.green + (1f - color.green) * white, color.blue + (1f - color.blue) * white)
                .takeIf { it.luminance >= MIN_LUMINANCE_ON_DARK }
        }
    }

    /**
     * Whether [getStarRatingColor] is black, the rating's color being its text's ([getStarRatingTextColor]).
     */
    fun isStarRatingBlack(point: Double) = ceil(point) >= 9.0

    // The relative luminance contrasts are measured with, from 0 to 1.
    private val Color3.luminance
        get() = 0.2126f * red.pow(2.2f) + 0.7152f * green.pow(2.2f) + 0.0722f * blue.pow(2.2f)

    private const val MIN_LUMINANCE_ON_DARK = 0.25f

    /**
     * Retrieves the text colour for a given point in the star range.
     */
    fun getStarRatingTextColor(point: Double): Color3 {
        // Mimics the MidpointRounding.AwayFromZero rounding from C#
        val sr = ceil(point).toFloat()

        if (sr < 6.5) {
            return Colors.Black
        }

        return starRatingTextColorSpectrum.get(sr)
    }

    /**
     * The color of a beatmap's ranked status, null being a beatmap that isn't known.
     */
    // Source from: https://github.com/ppy/osu/blob/fbbb469a0f91864804a1bd2b1f39a03b020a8add/osu.Game/Graphics/OsuColour.cs#L192
    fun getStatusColor(status: RankedStatus?): Color3 = when (status) {
        RankedStatus.Ranked, RankedStatus.Approved -> Color3(0xB3FF66)
        RankedStatus.Loved -> Color3(0xFF66AB)
        RankedStatus.Qualified -> Color3(0x66CCFF)
        RankedStatus.Pending -> Color3(0xFFD966)
        RankedStatus.WorkInProgress -> Color3(0xFF9966)
        RankedStatus.Graveyard -> Colors.Black
        null -> Color3(0xBC8F8F)
    }

    /**
     * The color of the text over [getStatusColor].
     */
    fun getStatusTextColor(status: RankedStatus?): Color3 =
        if (status == RankedStatus.Graveyard) Color3(0x4D7365) else Colors.Black

    val green = Color3(0x88B300)
    val red = Color3(0xED1121)
    val blue = Color3(0x66CCFF)

    val redLight = Color3(0xED7787)
    val redDark = Color3(0xBA0011)

    val purple = Color3(0x8866EE)
    val purpleDark = Color3(0x441188)

    val yellow = Color3(0xFFCC22)
    val yellowDark = Color3(0xEEAA00)
    val yellowDarker = Color3(0xCC6600)
}

private class LinearColorScale(
    private val gradient: List<Pair<Float, Color3>>,
    private val clamp: Boolean = true
) {
    fun get(point: Float): Color3 {
        if (clamp) {
            if (point <= gradient.first().first) {
                return gradient.first().second
            }

            if (point >= gradient.last().first) {
                return gradient.last().second
            }
        }

        for (i in 0 until gradient.size - 1) {
            val (startDomain, startColor) = gradient[i]
            val (endDomain, endColor) = gradient[i + 1]

            if (point >= endDomain) {
                continue
            }

            return ColorInterpolation.colorAt(point, startColor.toLinear(), endColor.toLinear(), startDomain, endDomain)
        }

        return gradient.last().second
    }
}