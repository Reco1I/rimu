package com.osudroid.ui.hud.elements

import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Color3
import com.osudroid.ui.hud.GameplayState
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.px
import com.reco1l.verktex.graphics.Renderer

import com.reco1l.verktex.data.Color4
import com.osudroid.beatmaps.constants.HitObjectType

class HUDColorHitErrorMeter(game: GameplayState) : HUDHitErrorMeter(game) {
    private val indicators = MutableList(20) { Indicator(it, 0f, Colors.Black) }
    private var currentIndicatorIndex = 0

    // Extra 2 to indicator spacing for left and right padding.
    private val spacingWidth = INDICATOR_SPACING * (indicators.size + 2)

    // Laid out in the meter's size: the indicators share its width and are as high as it.
    override val isLaidOutInBox
        get() = true

    override val minimumSize
        get() = Vec2((spacingWidth + indicators.size * MIN_INDICATOR_WIDTH) * scaleX, MIN_HEIGHT * scaleY)

    override val naturalSize
        get() = Vec2(INDICATOR_SIZE * indicators.size + spacingWidth, INDICATOR_SIZE)

    override fun applyLayoutSize(size: Vec2?) {
        width = (size ?: naturalSize).x.px
        height = (size ?: naturalSize).y.px
    }

    init {
        applyLayoutSize(null)
        background = Background.Color(Color4.Black.alpha(0.6f))
    }

    override fun addResult(type: HitObjectType, accuracy: Float, color: Color3) {
        indicators.forEach { it.alpha = (it.alpha - ALPHA_RAMP).coerceAtLeast(0f) }

        val indicator = indicators[currentIndicatorIndex]

        indicator.alpha = 1f
        indicator.color = color

        currentIndicatorIndex = (currentIndicatorIndex + 1) % indicators.size
    }

    override fun onSeek() {
        // Note that this only clears current active indicators. While reconstructing indicators that should still be
        // active is possible, it is not worth the complexity.
        indicators.forEach { it.alpha = 0f }
    }

    override fun onDraw(renderer: Renderer) {
        super.onDraw(renderer)

        val indicatorWidth = (bounds.width - spacingWidth) / indicators.size

        indicators.forEach {
            renderer.drawRect(
                x = INDICATOR_SPACING + it.index * (indicatorWidth + INDICATOR_SPACING),
                y = 0f,
                width = indicatorWidth,
                height = bounds.height,
                color = it.color.alpha(it.alpha)
            )
        }
    }

    private data class Indicator(val index: Int, var alpha: Float, var color: Color3)

    companion object {
        private const val INDICATOR_SIZE = 30f
        private const val INDICATOR_SPACING = 3f
        private const val ALPHA_RAMP = 0.08f
        private const val MIN_INDICATOR_WIDTH = 3f
        private const val MIN_HEIGHT = 6f
    }
}