package com.osudroid.ui.game.overlays

import com.osudroid.resources.Res
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Shadow
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.data.px
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed
import kotlin.math.max

/**
 * The button skipping the intro of a play, or a storyboard's outro, with bars emptying as the time it can be pressed
 * runs out, placed by its [layout]. The button takes its own press, shrinking and lighting up while it's held and
 * skipping as it's released, and once [follow]ing the time of the intro it empties with its clock (the gameplay's, its [timing]) and hides itself as the
 * intro ends.
 *
 * It's laid out in the HUD, whose space is 1280 wide.
 */
class SkipOverlay(private val layout: Layout, onSkip: () -> Unit) : Container() {

    enum class Layout {
        /**
         * For a play, as osu!lazer's: at the bottom center, between two bars that shrink towards it.
         */
        Center,

        /**
         * For a replay, as a video player's: at the bottom left corner, above the controls ([controlsTop]), with the
         * bar along its bottom.
         */
        Corner
    }

    // The time the intro started at and the one it can't be skipped after, in seconds, NaN until followed.
    private var startTime = Float.NaN
    private var endTime = Float.NaN

    /**
     * Whether it was hidden, taken out of its parent.
     */
    var isHidden = false
        private set

    /**
     * How far above the bottom of its parent it is, besides its margin.
     */
    var bottomPadding = 0f

    /**
     * The top of what it stays above of, in the scene's space, null for nothing but the bottom of its parent.
     */
    var controlsTop: (() -> Float)? = null

    private val button = Button().apply {
        padding = Padding.Zero
        radius = CornerRadius(12f.px)
        border = Border.None
        shadow = Shadow.None
        background = Background.Color(Color4(0f, 0f, 0f, 0.5f))
        onActionUp = onSkip

        +Text().apply {
            color = themed { palette.accent }
            anchor = Anchor.Center
            origin = Anchor.Center
            fontSize = 32f.px
            text = Res.string.gameplay_skip
            trailingIcon = faSolidIcon(FAIcon.AnglesRight)
        }
    }

    private val bars = List(if (layout == Layout.Center) 2 else 1) {
        Box().apply {
            height = 6f.px
            radius = CornerRadius(3f.px)
            color = themed { palette.accent }
        }
    }

    /**
     * The part of the time to skip that's left, from 1 to 0: the width of the bars.
     */
    var remaining = 1f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                updateBars()
            }
        }


    init {
        when (layout) {
            Layout.Center -> {
                anchor = Anchor.BottomCenter
                origin = Anchor.BottomCenter
                setSize(BUTTON_WIDTH + 2 * (BAR_WIDTH + BAR_SPACING), 64f)

                button.anchor = Anchor.Center
                button.origin = Anchor.Center
                button.setSize(BUTTON_WIDTH, 64f)

                // Each from its side of the button outwards.
                val (left, right) = bars
                left.anchor = Anchor.Center
                left.origin = Anchor.CenterRight
                left.x = (-BUTTON_WIDTH / 2 - BAR_SPACING).px
                right.anchor = Anchor.Center
                right.origin = Anchor.CenterLeft
                right.x = (BUTTON_WIDTH / 2 + BAR_SPACING).px

                // Beside the button: presses on them are the play's.
                +left
                +right
            }

            Layout.Corner -> {
                anchor = Anchor.BottomLeft
                origin = Anchor.BottomLeft
                setSize(BUTTON_WIDTH, 72f)
                x = MARGIN.px

                button.setSize(BUTTON_WIDTH, 72f)

                bars[0].anchor = Anchor.BottomLeft
                bars[0].origin = Anchor.BottomLeft
                button += bars[0]
            }
        }

        +button
        updateBars()
        updatePosition()
    }

    private fun updateBars() {
        for (bar in bars) {
            bar.width = if (layout == Layout.Center) (BAR_WIDTH * remaining).px else remaining.pct
        }
    }

    private fun updatePosition() {
        // The controls are laid out in their own space, which the HUD's is scaled from.
        val parent = parent
        val top = controlsTop?.invoke()
        val covered = if (parent != null && top != null) {
            (parent.bounds.height - parent.toLocalSpaceFromScene(0f, top).y).coerceAtLeast(0f)
        } else 0f

        val margin = if (layout == Layout.Center) CENTER_MARGIN else MARGIN
        y = (-margin - bottomPadding - covered).px
    }


    /**
     * Empties the bars from [startTime] to [endTime], in seconds of the clock pacing it, after which it hides itself.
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
        button.onActionUp = null
        removeSelf()
    }

    override fun onUpdate(clock: FrameClock) {
        super.onUpdate(clock)
        updatePosition()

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


    private companion object {
        const val BUTTON_WIDTH = 220f
        const val BAR_WIDTH = 260f
        const val BAR_SPACING = 16f

        const val MARGIN = 20f

        // Above the hit error meter and the other elements skins have at the bottom center.
        const val CENTER_MARGIN = 72f
    }
}
