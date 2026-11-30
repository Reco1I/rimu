package com.osudroid.ui.v2.hud.elements

import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.data.CornerRadius

import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.Circle
import com.reco1l.verktex.data.Color4
import com.osudroid.ui.v2.hud.HUDElement
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Dimension
import com.osudroid.ui.v2.hud.GameplayState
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
        height = BAR_HEIGHT.px
        color = Colors.Black
        alpha = 0.3f
    }

    private val progressRect = Box().apply {
        anchor = Anchor.BottomLeft
        origin = Anchor.BottomLeft
        width = (0f).px
        height = (BAR_HEIGHT).px
        alpha = 0.4f
    }


    init {
        // Adding a 20epx padding so the user can grab the progress bar more easily.
        width = Dimension.FillAvailable
        height = (BAR_HEIGHT + 20f).px
        +backgroundRect
        +progressRect
    }


    override fun setProgress(progress: Float, isIntro: Boolean) {

        progressRect.color = if (isIntro) Color3(153f / 255f, 204f / 255f, 51f / 255f) else Color3(1f, 1f, 150f / 255f)
        progressRect.alpha = 0.4f

        progressRect.width = (bounds.width * progress).px
    }


    companion object {
        private const val BAR_HEIGHT = 7f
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