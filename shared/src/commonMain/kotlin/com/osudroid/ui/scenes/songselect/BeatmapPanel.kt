package com.osudroid.ui.scenes.songselect

import com.reco1l.verktex.data.fill
import com.osudroid.data.*
import com.osudroid.skinning.SkinSounds
import com.osudroid.ui.OsuColors
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Shadow
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.px
import com.reco1l.verktex.math.ColorInterpolation
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.math.toFixed
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.InteractionState
import com.reco1l.verktex.ui.StateHighlight
import com.reco1l.verktex.ui.animatableColor
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.ui.animate
import com.reco1l.verktex.ui.animateColor
import com.reco1l.verktex.ui.container.ClickableContainer
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transitionSlot
import com.reco1l.verktex.ui.transformSequence

@Suppress("LeakingThis")
open class BeatmapPanel(val beatmapSetPanel: BeatmapSetPanel, val beatmapInfo: BeatmapInfo) : ClickableContainer() {

    private var isExpanded = false
        set(value) {
            if (field != value) {
                field = value
                animateExpansion(value)
            }
        }

    private var currentExtraWidth = 0f

    /**
     * The horizontal offset given by the curve of the carrousel.
     */
    var curveOffset = 0f
        set(value) {
            field = value
            updateTranslation()
        }

    private var glow = 0f

    // How far to the right the entrance still has the panel, see playEntrance.
    private var entranceOffset = 0f


    init {
        val rating = beatmapInfo.getStarRating().toDouble()
        val ratingColor = OsuColors.getStarRatingColorOnDark(rating)

        width = fill()
        anchor = Anchor.TopRight
        origin = Anchor.TopRight
        radius = themed { CornerRadius(radius.xl) }
        background = Background.Color(themed {
            // Black as the badge's for the highest ratings, whose color is the text's alone.
            val color = if (OsuColors.isStarRatingBlack(rating)) Colors.Black else ColorInterpolation.colorAt(RATING_TINT, palette.surface, ratingColor, 0f, 1f)
            color.alpha(0.6f)
        })
        border = Border(1f.dip, themed { palette.accent.alpha(0.3f) })

        linearContainer {
            orientation = LinearContainer.Orientation.Horizontal
            padding = Padding(16f.dip)
            spacing = 8f.dip

            text {
                text = rating.toFixed(2)
                leadingIcon = faSolidIcon(FAIcon.Star)
                iconSpacing = 4f.dip
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                fontSettings = themed { typography.h3 }
                fontSize = themed { typography.body.size }
                color = ratingColor
            }

            text {
                text = beatmapInfo.version
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                fontSettings = themed { typography.h3 }
                fontSize = themed { typography.body.size }
                color = themed { palette.accent }
            }
        }

        onActionUp = {
            if (beatmapSetPanel.selectedPanel == this) {
                beatmapSetPanel.beatmapCarrousel.onBeatmapConfirmed?.invoke(beatmapInfo)
            } else {
                SkinSounds["menuclick"]?.play()
            }

            beatmapSetPanel.selectedPanel = this
        }
        onActionLongPress = { beatmapSetPanel.beatmapCarrousel.onBeatmapLongPress?.invoke(this) }
    }

    // Pressing highlights the panel as it does a button.
    private val highlight = StateHighlight(this)

    override val tracksInteractionState
        get() = true

    override fun onInteractionStateChanged(state: InteractionState) {
        highlight.onStateChanged(state)
    }

    override fun drawOverBackground(renderer: Renderer) {
        highlight.draw(renderer, Verktex.theme.palette.accent)
    }

    override fun onUpdate(clock: FrameClock) {
        // The overhang of the carrousel can change while scrolling.
        updateTranslation()
        super.onUpdate(clock)
    }

    private val expansion = transitionSlot()

    private val extraWidthProperty = animatableFloat({ currentExtraWidth }, {
        currentExtraWidth = it
        updateTranslation()
    })

    private val glowProperty = animatableFloat({ glow }, {
        glow = it
        val accent = Verktex.theme.palette.accent
        shadow = if (it > 0f) Shadow(accent.alpha(GLOW_ALPHA * it), blur = GLOW_BLUR.dip, cutout = true) else Shadow.None
    })

    private val entranceOffsetProperty = animatableFloat({ entranceOffset }, {
        entranceOffset = it
        updateTranslation()
    })

    private val borderColorProperty = animatableColor({ border.color }, { border = border.withColor(it) })

    private fun animateExpansion(expanded: Boolean) {
        val accent = Verktex.theme.palette.accent

        expansion.run {
            animateColor(borderColorProperty, accent.alpha(if (expanded) 1f else 0.3f), EXPANSION_DURATION, Easing.OutQuint)
            animate(extraWidthProperty, if (expanded) EXPANDED_EXTRA_WIDTH.dip.toPixels() else 0f, EXPANSION_DURATION, Easing.OutQuint)
            animate(glowProperty, if (expanded) 1f else 0f, EXPANSION_DURATION, Easing.OutQuint)
        }
    }


    private fun updateTranslation() {
        translationX = (curveOffset + beatmapSetPanel.beatmapCarrousel.panelOverhang - currentExtraWidth + entranceOffset).px
    }


    /**
     * Swipes the panel in from the right with a fade after [delay] seconds, as its set expands.
     */
    fun playEntrance(delay: Float) {
        alpha = 0f
        entranceOffsetProperty.value = ENTRANCE_DISTANCE.dip.toPixels()

        transformSequence(delay) {
            fadeIn(ENTRANCE_FADE_DURATION, Easing.OutQuad)
            animate(entranceOffsetProperty, 0f, ENTRANCE_SWIPE_DURATION, Easing.OutQuint)
        }
    }


    fun expand() {
        isExpanded = true
    }

    fun collapse() {
        isExpanded = false
    }


    private companion object {
        const val EXPANDED_EXTRA_WIDTH = 96f

        // How much of the star rating's color the background takes, in linear light: it looks like more.
        const val RATING_TINT = 0.05f

        const val GLOW_ALPHA = 0.15f
        const val GLOW_BLUR = 24f
        const val EXPANSION_DURATION = 0.25f
        const val ENTRANCE_DISTANCE = 96f
        const val ENTRANCE_FADE_DURATION = 0.2f
        const val ENTRANCE_SWIPE_DURATION = 0.35f
    }
}
