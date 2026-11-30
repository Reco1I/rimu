package com.osudroid.ui.v2.hud.elements

import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Color3
import com.osudroid.ui.v2.hud.GameplayState
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.px
import com.reco1l.verktex.graphics.Renderer

import com.reco1l.verktex.data.Color4
import com.osudroid.beatmaps.constants.HitObjectType

class HUDColorHitErrorMeter(game: GameplayState) : HUDHitErrorMeter(game) {
    private val indicators = MutableList(20) { Indicator(it, 0f, Colors.Black) }
    private var currentIndicatorIndex = 0

    init {
        // Extra 2 to indicator spacing for left and right padding.
        val totalWidth = INDICATOR_SIZE * indicators.size + INDICATOR_SPACING * (indicators.size + 2)

        width = totalWidth.px

        height = (INDICATOR_SIZE).px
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

        val y = (bounds.height - INDICATOR_SIZE) / 2f

        indicators.forEach {
            renderer.drawRect(
                x = INDICATOR_SPACING + it.index * (INDICATOR_SIZE + INDICATOR_SPACING),
                y = y,
                width = INDICATOR_SIZE,
                height = INDICATOR_SIZE,
                color = it.color.alpha(it.alpha)
            )
        }
    }

    private data class Indicator(val index: Int, var alpha: Float, var color: Color3)

    companion object {
        private const val INDICATOR_SIZE = 30f
        private const val INDICATOR_SPACING = 3f
        private const val ALPHA_RAMP = 0.08f
    }
}