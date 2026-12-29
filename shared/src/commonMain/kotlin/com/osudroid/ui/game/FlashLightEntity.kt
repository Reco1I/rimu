package com.osudroid.ui.game

import com.osudroid.mods.implementations.ModFlashlight
import com.osudroid.game.GameplayOverlay
import com.reco1l.verktex.data.Colors
import com.osudroid.skinning.SkinTextures
import com.osudroid.game.Playfield
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.math.FloatInterpolation
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.shape.Box

private const val FLASHLIGHT_BASE_SIZE = 6f
private const val FLASHLIGHT_AREA_CHANGE_DURATION = 0.8f
private const val FLASHLIGHT_SLIDER_DIM_ALPHA = 0.8f

/**
 * The area around the cursor that remains visible with the Flashlight mod. It's placed in the playfield, in
 * osu!pixels, and sized for osu!droid's 1280x720 screen, scaled by [Playfield.SCREEN_PIXEL] around its position.
 */
class FlashLightEntity(flashlight: ModFlashlight) : Container(), GameplayOverlay {

    override val component get() = this

    init {
        scale = Playfield.SCREEN_PIXEL
        scaleOrigin = Anchor.TopLeft
        setPosition(Playfield.WIDTH / 2f, Playfield.HEIGHT / 2f)
    }

    private val followDelay = flashlight.followDelay
    private val sizeMultiplier = flashlight.sizeMultiplier
    private val comboBasedSize = flashlight.comboBasedSize

    private val mainSprite = Sprite(SkinTextures["flashlight_cursor"]).also {
        it.origin = Anchor.Center
        it.scale = FLASHLIGHT_BASE_SIZE
        +it
    }

    private val dimLayer = Box().also {
        val region = mainSprite.texture?.region

        it.origin = Anchor.Center
        it.scale = FLASHLIGHT_BASE_SIZE
        it.color = Colors.Black
        it.alpha = 0f
        it.setSize(region?.displayWidth ?: 0f, region?.displayHeight ?: 0f)
        +it
    }

    private var isTrackingSliders = false
    private var isBreak = false
    private var currentSize = FLASHLIGHT_BASE_SIZE
    // Where the area goes in its parent, the playfield: its center until the cursor moves.
    private var nextX = Playfield.WIDTH / 2f
    private var nextY = Playfield.HEIGHT / 2f


    // It keeps its size, much bigger than the playfield.
    override fun adjustParentConstraints(constraints: LayoutConstraints) =
        LayoutConstraints(0f, Float.POSITIVE_INFINITY, 0f, Float.POSITIVE_INFINITY)


    private fun changeArea(fromScale: Float, toScale: Float) {
        mainSprite.clearTransforms()
        mainSprite.scale = fromScale * sizeMultiplier
        mainSprite.scaleTo(toScale * sizeMultiplier, FLASHLIGHT_AREA_CHANGE_DURATION)
    }

    override fun onBreak(isBreak: Boolean) {
        if (this.isBreak == isBreak) {
            return
        }

        this.isBreak = isBreak

        val fromScale = if (isBreak) currentSize else 1.5f * FLASHLIGHT_BASE_SIZE
        val toScale = if (isBreak) 1.5f * FLASHLIGHT_BASE_SIZE else currentSize

        changeArea(fromScale, toScale)
    }

    /**
     * Moves the area to the cursor, at [x] and [y] in the playfield.
     */
    override fun onCursorMoved(x: Float, y: Float) {
        nextX = x
        nextY = y
    }

    override fun onTrackingSliders(isTracking: Boolean) {
        this.isTrackingSliders = isTracking
    }

    override fun onCombo(combo: Int) {
        updateDim()

        // Area stops shrinking at 200 combo
        if (!comboBasedSize || combo > 200 || combo % 100 != 0) {
            return
        }

        // For every 100 combo, the size is decreased by 10%
        val newSize = (1 - 0.1f * combo / 100f) * FLASHLIGHT_BASE_SIZE

        // Only change the area when gameplay is not in break period
        if (!isBreak) {
            changeArea(currentSize, newSize)
        }

        currentSize = newSize
    }

    private var isDimmed = false

    private fun updateDim() {
        if (isDimmed != isTrackingSliders) {
            isDimmed = isTrackingSliders

            dimLayer.clearTransforms()
            dimLayer.fadeTo(if (isDimmed) FLASHLIGHT_SLIDER_DIM_ALPHA else 0f, 0.05f)
        }
    }

    override fun onUpdate(clock: com.reco1l.verktex.time.FrameClock) {
        super.onUpdate(clock)

        if (followDelay == 0f) {
            setPosition(nextX, nextY)
            return
        }

        val deltaTime = minOf(clock.elapsedFrameTime, followDelay)

        setPosition(
            FloatInterpolation.floatAt(deltaTime, x.resolve(0f), nextX, 0f, followDelay, Easing.OutQuad),
            FloatInterpolation.floatAt(deltaTime, y.resolve(0f), nextY, 0f, followDelay, Easing.OutQuad)
        )
    }
}
