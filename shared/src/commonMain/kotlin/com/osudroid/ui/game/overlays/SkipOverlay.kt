package com.osudroid.ui.game.overlays

import com.osudroid.resources.Res
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.data.px
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.container.ClickableContainer
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed
import kotlin.math.max

/**
 * The button skipping the intro of a play, in the bottom right corner of the HUD, as osu!lazer's: "Skip" with
 * chevrons over a bar emptying as the time it can be pressed runs out. It takes its own press, skipping as it's
 * pressed down, and once [follow]ing the time of the intro it empties with its clock (the gameplay's, its
 * [timing]) and hides itself as the intro ends.
 */
class SkipOverlay(onSkip: () -> Unit) : ClickableContainer() {

    // The time the intro started at and the one it can't be skipped after, in seconds, NaN until followed.
    private var startTime = Float.NaN
    private var endTime = Float.NaN

    /**
     * Whether it was hidden, taken out of its parent.
     */
    var isHidden = false
        private set

    private val bar = Box().apply {
        anchor = Anchor.BottomLeft
        origin = Anchor.BottomLeft
        height = 6f.px
        width = 1f.pct
        radius = CornerRadius(3f.px)
        color = themed { palette.accent }
    }

    /**
     * The part of the time to skip that's left, from 1 to 0: the bar's width.
     */
    var remaining = 1f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                bar.width = clamped.pct
            }
        }


    init {
        anchor = Anchor.BottomRight
        origin = Anchor.BottomRight
        setSize(220f, 80f)
        radius = CornerRadius(12f.px)
        background = Background.Color(Color4(0f, 0f, 0f, 0.5f))

        +Text().apply {
            color = themed { palette.accent }
            anchor = Anchor.Center
            origin = Anchor.Center
            fontSize = 32f.px
            text = Res.string.gameplay_skip
            trailingIcon = faSolidIcon(FAIcon.AnglesRight)
        }
        +bar

        onActionDown = onSkip
    }


    /**
     * Empties the bar from [startTime] to [endTime], in seconds of the clock pacing it, after which it hides itself.
     */
    fun follow(startTime: Float, endTime: Float) {
        this.startTime = startTime
        this.endTime = endTime
    }

    /**
     * Takes it away, as the intro was skipped or can't be anymore.
     */
    fun hide() {
        if (isHidden) {
            return
        }
        isHidden = true
        onActionDown = null
        removeSelf()
    }

    override fun onUpdate(clock: FrameClock) {
        super.onUpdate(clock)

        if (endTime.isNaN() || isHidden) {
            return
        }

        val time = timing.time
        if (time > endTime) {
            hide()
        } else {
            remaining = (endTime - time) / max(endTime - startTime, 0.001f)
        }
    }
}
