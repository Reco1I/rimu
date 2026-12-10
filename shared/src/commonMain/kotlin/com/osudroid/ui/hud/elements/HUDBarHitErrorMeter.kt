package com.osudroid.ui.hud.elements

import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.osudroid.ui.hud.GameplayState
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.data.px
import com.reco1l.verktex.graphics.CompareFunction
import com.reco1l.verktex.graphics.DepthState
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.time.FrameClock

import com.reco1l.verktex.ui.shape.Box
import com.osudroid.utils.*
import com.osudroid.beatmaps.constants.HitObjectType
import com.reco1l.verktex.data.Anchor
import kotlin.math.abs

class HUDBarHitErrorMeter(game: GameplayState) : HUDHitErrorMeter(game) {

    private val expiredIndicators = SynchronizedPool<Indicator>(20)
    private val activeIndicators = mutableListOf<Indicator>()

    // Laid out in the meter's size: the windows' bars as wide as their share of the meh window, all as high as the
    // bars' share of the meter's height.
    private val mehWindow: Box

    override val isLaidOutInBox
        get() = true

    override val minimumSize
        get() = Vec2(MIN_WIDTH * scaleX, MIN_HEIGHT * scaleY)

    override val naturalSize
        get() = Vec2(WIDTH, INDICATOR_HEIGHT)

    override fun applyLayoutSize(size: Vec2?) {
        width = (size?.x ?: WIDTH).px
        height = (size?.y ?: INDICATOR_HEIGHT).px
        mehWindow.radius = CornerRadius(((size?.y ?: INDICATOR_HEIGHT) * BAR_PORTION / 2).px)
    }

    init {
        mehWindow = Box().apply {
            anchor = Anchor.Center
            origin = Anchor.Center
            color = mehColor
            width = Dimension.FillAvailable
            height = BAR_PORTION.pct
            depthState = DepthState(enabled = true, writeEnabled = true, function = CompareFunction.Less)
        }

        val okWindow = Box().apply {
            anchor = Anchor.Center
            origin = Anchor.Center
            color = okColor
            width = (hitWindow.okWindow / hitWindow.mehWindow).toFloat().pct
            height = BAR_PORTION.pct
            depthState = DepthState(enabled = true, writeEnabled = true, function = CompareFunction.Less)
        }

        val greatWindow = Box().apply {
            anchor = Anchor.Center
            origin = Anchor.Center
            width = (hitWindow.greatWindow / hitWindow.mehWindow).toFloat().pct
            height = BAR_PORTION.pct
            color = greatColor

            clearDepthBeforeDraw = true
            depthState = DepthState(enabled = true, writeEnabled = true, function = CompareFunction.Less)
        }

        +mehWindow
        add(0, okWindow)
        add(0, greatWindow)

        // Indicator
        +Box().apply {
            anchor = Anchor.Center
            origin = Anchor.Center
            width = (INDICATOR_WIDTH / 2).px
            height = Dimension.FillAvailable
            color = Colors.White
        }

        applyLayoutSize(null)

        mehWindow.alpha = 0.6f
        okWindow.alpha = 0.6f
        greatWindow.alpha = 0.6f
    }

    override fun addResult(type: HitObjectType, accuracy: Float, color: Color3) {
        if (type == HitObjectType.Spinner) {
            return
        }

        val accuracyMs = accuracy * 1000

        if (abs(accuracyMs) > hitWindow.mehWindow) {
            return
        }

        val indicator = expiredIndicators.acquire() ?: Indicator(0f, 0f, Colors.White)

        indicator.x = accuracyMs / hitWindow.mehWindow.toFloat()
        indicator.alpha = 1f
        indicator.color = color

        activeIndicators.add(indicator)
    }

    override fun onSeek() {
        // Note that this only clears current active indicators. While reconstructing indicators that should still be
        // active is possible, it is not worth the complexity.
        activeIndicators.forEach {
            if (!it.isRecycled) {
                expiredIndicators.release(it)
            }
        }
        activeIndicators.clear()
    }

    //region Indicator update & draw

    override fun onDraw(renderer: Renderer) {
        super.onDraw(renderer)

        val centerX = bounds.width / 2f
        val centerY = bounds.height / 2f
        val halfHeight = (bounds.height - 2f) / 2f

        activeIndicators.forEach {
            val x = centerX + centerX * it.x

            renderer.drawLine(x, centerY - halfHeight, x, centerY + halfHeight, INDICATOR_WIDTH, it.color.alpha(it.alpha))
        }
    }

    override fun onUpdate(clock: FrameClock) {
        // Faded indicators are removed in the same pass. Removing them later released them to the
        // pool again if they were updated in between, which threw, or removed them after they were
        // acquired again for another hit.
        var i = 0
        while (i < activeIndicators.size) {
            val indicator = activeIndicators[i]

            if (indicator.update()) {
                i++
            } else {
                activeIndicators.removeAt(i)
                expiredIndicators.release(indicator)
            }
        }

        super.onUpdate(clock)
    }

    //endregion


    // Its x is a fraction of the meter's half width, from its center.
    private inner class Indicator(var x: Float, var alpha: Float, var color: Color3) : IPoolable {
        override var isRecycled = false

        /**
         * Fades the indicator, returns whether it's still visible.
         */
        fun update(): Boolean {
            alpha = (alpha - 0.005f).coerceAtLeast(0f)
            return alpha > 0f
        }
    }


    companion object {

        private const val WIDTH = 400f
        private const val BAR_HEIGHT = 10f
        private const val INDICATOR_HEIGHT = BAR_HEIGHT + 14f
        private const val INDICATOR_WIDTH = 4f
        private const val BAR_PORTION = BAR_HEIGHT / INDICATOR_HEIGHT
        private const val MIN_WIDTH = 60f
        private const val MIN_HEIGHT = 10f

    }
}