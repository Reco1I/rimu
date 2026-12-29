package com.osudroid.ui.game.overlays

import com.osudroid.game.rules.HealthProcessor
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.osudroid.skinning.SkinSounds
import com.osudroid.skinning.SkinTextures
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.transformsNow
import com.reco1l.verktex.ui.container.Container
import kotlin.jvm.JvmOverloads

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

    // Dims the background to a brightness: the game's, or the video and storyboard over it, or both.
    private var dim: (brightness: Float) -> Unit = {}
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


    /**
     * Sets how the background is dimmed to a brightness, which the breaks light.
     */
    fun setDim(dim: (brightness: Float) -> Unit) {
        this.dim = dim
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
            dim(1 - (1 - dimBrightness) * (1 - percent))
        }
    }

    private fun resumeBgFade() {
        if (!Settings[OsuSettings.NoChangeDimInBreaks]) {
            dim(dimBrightness)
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
