package com.osudroid.ui.hud.elements

import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.data.CornerRadius

import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.Circle
import com.reco1l.verktex.data.Color4
import com.osudroid.ui.hud.HUDElement
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Dimension
import com.osudroid.ui.hud.GameplayState
import kotlin.math.roundToInt

sealed class HUDSongProgress : HUDElement() {
    abstract fun setProgress(progress: Float, isIntro: Boolean)

    override fun onGameplayUpdate(game: GameplayState, secondsElapsed: Float) {
        if (game.elapsedTime < game.firstObjectStartTime) {
            setProgress((game.elapsedTime - game.initialStartTime) / (game.firstObjectStartTime - game.initialStartTime), true)
        } else {
            setProgress((game.elapsedTime - game.firstObjectStartTime) / (game.lastObjectEndTime - game.firstObjectStartTime), false)
        }
    }
}

class HUDLinearSongProgress : HUDSongProgress() {

    private val backgroundRect = Box().apply {
        anchor = Anchor.BottomLeft
        origin = Anchor.BottomLeft
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
        color = Colors.Black
        alpha = 0.3f
    }

    private val progressRect = Box().apply {
        anchor = Anchor.BottomLeft
        origin = Anchor.BottomLeft
        width = (0f).px
        height = Dimension.FillAvailable
        alpha = 0.4f
    }

    // The bars, below the padding that makes them easier to grab.
    private val bars = Container().apply {
        anchor = Anchor.BottomLeft
        origin = Anchor.BottomLeft
        width = Dimension.FillAvailable
        +backgroundRect
        +progressRect
    }

    // Laid out in its size: the bars as wide as it, and as high as it but the padding, which shrinks on short bars.
    override val isLaidOutInBox
        get() = true

    override val minimumSize
        get() = Vec2(MIN_WIDTH * scaleX, MIN_HEIGHT * scaleY)

    // As wide as the HUD.
    override val naturalSize
        get() = Vec2(parent?.bounds?.width ?: measuredSize.x, BAR_HEIGHT + PADDING)

    override fun applyLayoutSize(size: Vec2?) {
        val height = size?.y ?: (BAR_HEIGHT + PADDING)
        width = size?.x?.px ?: Dimension.FillAvailable
        this.height = height.px
        bars.height = (height * BAR_HEIGHT / (BAR_HEIGHT + PADDING)).coerceAtLeast(minOf(height, BAR_HEIGHT)).px
    }


    init {
        applyLayoutSize(null)
        +bars
    }


    override fun setProgress(progress: Float, isIntro: Boolean) {

        progressRect.color = if (isIntro) Color3(153f / 255f, 204f / 255f, 51f / 255f) else Color3(1f, 1f, 150f / 255f)
        progressRect.alpha = 0.4f

        progressRect.width = (bounds.width * progress).px
    }


    companion object {
        private const val BAR_HEIGHT = 7f
        private const val PADDING = 20f
        private const val MIN_WIDTH = 40f
        private const val MIN_HEIGHT = 8f
    }

}

class HUDPieSongProgress : HUDSongProgress() {

    private val circularProgress: Circle


    init {
        width = Dimension.WrapContent
        height = Dimension.WrapContent

        // Reference: https://github.com/ppy/osu/blob/6455c0583b5e607baeca7f584410bc63515aa619/osu.Game/Skinning/LegacySongProgress.cs

        circularProgress = Circle().also { progress ->

            progress.width = (SIZE * 0.95f).px
            progress.height = (SIZE * 0.95f).px
            progress.anchor = Anchor.Center
            progress.origin = Anchor.Center

            +progress
        }

        Container().also { ring ->

            ring.width = SIZE.px
            ring.height = SIZE.px
            ring.anchor = Anchor.Center
            ring.origin = Anchor.Center
            ring.radius = CornerRadius((SIZE / 2f).px)
            ring.border = Border(2f.px, Color4.White)

            +ring
        }

        Circle().also { dot ->

            dot.width = 4f.px
            dot.height = 4f.px
            dot.anchor = Anchor.Center
            dot.origin = Anchor.Center
            dot.color = Colors.White
            +dot
        }
    }


    override fun setProgress(progress: Float, isIntro: Boolean) {
        // Snapping the progress to fixed steps lets Circle skip rebuilding its vertex buffer on frames where the
        // visible arc would not change.
        val snappedProgress = (progress * PROGRESS_STEPS).roundToInt() / PROGRESS_STEPS

        if (isIntro) {
            circularProgress.color = Color3(199f / 255f, 1f, 47f / 255f)
            circularProgress.alpha = PROGRESS_ALPHA
            circularProgress.setPortion(-1f + snappedProgress)
        } else {
            circularProgress.color = Color3(1f, 1f, 1f)
            circularProgress.alpha = PROGRESS_ALPHA
            circularProgress.setPortion(snappedProgress)
        }
    }

    companion object {
        /**
         * The size of the ring, as lazer's legacy song progress.
         */
        private const val SIZE = 33f

        /**
         * The alpha of the pie.
         */
        private const val PROGRESS_ALPHA = 0.6f

        /**
         * The number of steps a full circle is divided into (0.5 degrees per step).
         */
        private const val PROGRESS_STEPS = 720f
    }

}