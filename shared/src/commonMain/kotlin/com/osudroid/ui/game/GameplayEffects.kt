package com.osudroid.ui.game

import com.osudroid.game.GameplayOverlay
import com.reco1l.verktex.data.Colors
import com.osudroid.game.rules.HealthProcessor
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.osudroid.mods.ModFlashlight
import com.osudroid.skinning.SkinSounds
import com.osudroid.skinning.SkinTextures
import com.osudroid.game.Playfield
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.math.FloatInterpolation
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.transformsNow
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.shape.Box
import kotlin.jvm.JvmOverloads

//region Flashlight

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
        val texture = mainSprite.textureRegion

        it.origin = Anchor.Center
        it.scale = FLASHLIGHT_BASE_SIZE
        it.color = Colors.Black
        it.alpha = 0f
        it.setSize(texture?.displayWidth ?: 0f, texture?.displayHeight ?: 0f)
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

//endregion

//region Breaks

/**
 * Shows the state of the player during breaks and fades the background in the meantime.
 */
class BreakOverlay(
    private val layer: Container,
    private val health: HealthProcessor,
    private val hud: Container
) {

    /**
     * Called when the warning arrows show up, a second before the break ends.
     */
    var onEnding: (() -> Unit)? = null

    private val arrows = Array(4) { i ->
        Sprite(SkinTextures["play-warningarrow"]).also { it.flippedHorizontal = i > 1 }
    }

    // The background, faded over black to dim it: the game's, or the video and storyboard over it, or both.
    private var dimmedLayers: List<Component> = emptyList()
    private var dimBrightness = OsuSettings.backgroundBrightness

    private var length = 0f
    private var time = 0f
    private var arrowTime = 0f
    private var ending = ""
    private var passFail: Sprite? = null
    private var isBreak = false
    private var over = false


    init {
        // In the corners of the layer: a margin from its sides, below its top and at its bottom.
        val margin = 64f
        val top = 72f

        arrows[0].setPosition(margin, top)

        arrows[1].anchor = Anchor.BottomLeft
        arrows[1].origin = Anchor.BottomLeft
        arrows[1].setPosition(margin, 0f)

        arrows[2].anchor = Anchor.TopRight
        arrows[2].origin = Anchor.TopRight
        arrows[2].setPosition(-margin, top)

        arrows[3].anchor = Anchor.BottomRight
        arrows[3].origin = Anchor.BottomRight
        arrows[3].setPosition(-margin, 0f)
    }


    fun setDimmedLayers(dimmedLayers: List<Component>) {
        this.dimmedLayers = dimmedLayers
    }

    fun setDimBrightness(brightness: Float) {
        dimBrightness = brightness
    }

    fun isBreak() = isBreak

    /**
     * Whether a break just finished, it's only true the first time it's checked.
     */
    fun isOver(): Boolean {
        val wasOver = over
        over = false
        return wasOver
    }

    fun reset() {
        isBreak = false
        over = false
        length = 0f
        time = 0f

        removeSprites()
        resumeBgFade()
    }

    private fun removeSprites() {

        passFail?.removeSelf()
        passFail = null

        arrows.forEach { it.removeSelf() }
    }

    @JvmOverloads
    fun init(length: Float, initialTime: Float = 0f) {
        if (this.length > 0 && time < this.length) {
            return
        }

        isBreak = true
        over = false
        this.length = length
        time = initialTime
        arrowTime = 0f
        ending = if (health.health.value > 0.5f) "pass" else "fail"

        passFail = Sprite(SkinTextures["section-$ending"]).also {
            it.anchor = Anchor.Center
            it.origin = Anchor.Center
            it.isVisible = false
            hud.add(0, it)
        }

        // If we are seeking into a break that is already within 1 second of ending,
        // the warning arrows should be visible immediately.
        val arrowsVisible = length - initialTime <= 1

        arrows.forEach {
            it.isVisible = arrowsVisible
            layer.add(0, it)
        }

        // Apply the background brightness that matches the current position within the break.
        // The update() loop only uses crossing-event checks to set this, so we must prime it
        // here for seek cases where time starts past those thresholds.
        if (length > 1) {
            setBgFade(
                when {
                    initialTime < 0.5f -> initialTime * 2
                    length - initialTime < 0.5f -> (length - initialTime) * 2
                    else -> 1f
                }
            )
        }
    }

    private fun setBgFade(percent: Float) {
        if (!Settings[OsuSettings.NoChangeDimInBreaks]) {
            val alpha = 1 - (1 - dimBrightness) * (1 - percent)
            for (layer in dimmedLayers) {
                layer.alpha = alpha
            }
        }
    }

    private fun resumeBgFade() {
        if (!Settings[OsuSettings.NoChangeDimInBreaks]) {
            for (layer in dimmedLayers) {
                layer.alpha = dimBrightness
            }
        }
    }

    fun update(dt: Float) {
        if (length == 0f || time >= length) {
            return
        }

        time += dt

        if (length > 3 && time > (length - 1) / 2 && time - dt < (length - 1) / 2) {
            passFail?.let {
                it.isVisible = true
                it.transformsNow {
                    delay(0.25f).fadeOut(0.025f)
                    then().delay(0.025f).fadeIn(0.025f)
                    then().delay(0.6725f).fadeOut(0.3f)
                }
            }

            SkinSounds.getBeatmap("section$ending", 1)?.play()
        }

        if (length - time <= 1 && length - time + dt > 1) {
            arrows.forEach { it.isVisible = true }

            onEnding?.invoke()
        }

        if (arrows[0].isVisible) {
            arrowTime = (arrowTime + dt) % ARROW_LOOP_DURATION

            val alpha = when {
                arrowTime < 0.05f -> arrowTime / 0.05f
                arrowTime < 0.15f -> 1f
                else -> 1 - (arrowTime - 0.15f) / 0.1f
            }

            arrows.forEach { it.alpha = alpha }
        }

        if (length > 1) {
            when {
                time < 0.5f -> setBgFade(time * 2)
                length - time < 0.5f -> setBgFade((length - time) * 2)
                time - dt < 0.5f -> setBgFade(1f)
            }
        }

        if (time >= length) {
            isBreak = false
            over = true
            resumeBgFade()
            removeSprites()
        }
    }

    private companion object {
        const val ARROW_LOOP_DURATION = 0.25f
    }
}

//endregion
