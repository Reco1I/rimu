package com.osudroid.ui

import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.math.toFixed
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.ui.Theme
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Badge
import com.reco1l.verktex.ui.text.faSolidIcon
import com.osudroid.utils.RollingDoubleCounter
import kotlin.math.abs
import com.reco1l.verktex.ui.themed


/**
 * The font of the star ratings and what's shown next to them, for a badge of [density].
 */
fun Theme.starRatingFont(density: Badge.Density) = Theme.FontSettings(
    size = badgeStyle[density].fontSize,
    family = typography.h3.family,
    weight = typography.h3.weight,
)

/**
 * A [Badge] for displaying star ratings. Automatically adjusts its styling according to the rating.
 */
class StarRatingBadge : Badge() {

    private val counter = RollingDoubleCounter(0.0).apply {
        rollingEasing = Easing.OutQuint
    }

    /**
     * The star rating value displayed by this [StarRatingBadge].
     *
     * Visuals may not reflect this value due to rolling animation.
     */
    var rating
        get() = counter.targetValue
        set(value) {
            val prev = counter.targetValue

            if (prev != value) {
                counter.targetValue = value
                counter.rollingDuration = 0.1f + 0.08f * abs(value - prev).toFloat()
            }
        }

    init {
        // Sized like any badge, with a bolder font. The colors are determined by the rating, so
        // they replace the ones of the badge style.
        fontSettings = themed { starRatingFont(density) }
        applyRating(counter.currentValue)
        text = "0.00"
        leadingIcon = faSolidIcon(FAIcon.Star)
    }


    private fun applyRating(value: Double) {
        text = value.toFixed(2)
        background = Background.Color(OsuColors.getStarRatingColor(value))

        if (value >= 6.5) {
            color = OsuColors.getStarRatingTextColor(value)
            alpha = 1f
        } else {
            color = Colors.Black
            alpha = 0.75f
        }
    }

    /**
     * Skips the rolling animation, jumping to the colors and text of the current rating.
     */
    fun applyColorsInstantly() {
        counter.setValueWithoutRolling(counter.targetValue)
        applyRating(counter.currentValue)
    }

    override fun onUpdate(clock: FrameClock) {
        counter.onUpdate(clock.elapsedFrameTime)

        if (counter.isRolling) {
            applyRating(counter.currentValue)
        }

        super.onUpdate(clock)
    }

}
