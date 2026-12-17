package com.osudroid.game.play

import com.osudroid.game.Playfield
import com.osudroid.math.Interpolation
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.game.GameplayPlayfield
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.extendIntoSafeArea
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.FrameStabilityContainer
import com.reco1l.verktex.ui.container.ScalingContainer

/**
 * The components of an attempt's scene, from the back to the front:
 *
 * - [backgroundLayer], over the game's background, dimmed with it: the video of the beatmap ([videoLayer]) and its
 *   storyboard ([storyboardLayer]), as osu!lazer's `DimmableStoryboard`;
 * - the gameplay space, 1280 wide as osu!droid's, scaled to the width of the window's safe area and kept in it, with
 *   the [playfield] in it, scaled and moved by the playfield size settings, which holds:
 *   - [behindObjects], the fail animation's;
 *   - [objectPlayfield], the hit objects and the cursors, in osu!pixels;
 *   - [overObjects], the break screen;
 * - [storyboardOverlayLayer], the storyboard's overlay layer, drawn there through a proxy.
 *
 * The cursors' layer ([PlayerInput]), the replay's gestures, the HUD and the replay's controls are added over them.
 * Neither the background nor the gameplay space take input, so it isn't dispatched through every hit object: the hit
 * objects are judged from the cursors.
 *
 * @param clock The gameplay clock, which the timelines of the hit objects and the HUD are on.
 */
class PlayerTree(clock: FrameStableClock) {

    val root = fillingLayer()

    /**
     * What lives on the gameplay clock, the background and the gameplay space, updated with it a frame-stable step at a
     * time, as osu!lazer's `GameplayClockContainer`. The player steps the gameplay in its [FrameStabilityContainer.onFrame].
     */
    val gameplay = FrameStabilityContainer(clock).apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    val backgroundLayer: Container = object : Container() {
        override fun onInputEvent(event: InputEvent) = false
    }

    val videoLayer = fillingLayer()

    val storyboardLayer = fillingLayer()

    val storyboardOverlayLayer: Container = object : Container() {
        override fun onInputEvent(event: InputEvent) = false
    }.apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    // Gameplay is laid out in a space 1280 wide, as osu!droid's, scaled to the width of the window.
    private val gameplaySpace: ScalingContainer = object : ScalingContainer() {
        override fun onInputEvent(event: InputEvent) = false
    }

    // Keeps the gameplay space out of the window's cutouts, the background still covering them.
    private val safeAreaLayer = fillingLayer().apply {
        padding = extendIntoSafeArea()
    }

    val playfield = fillingLayer()

    val behindObjects = fillingLayer()

    val objectPlayfield = GameplayPlayfield()

    val overObjects = fillingLayer()

    init {
        backgroundLayer.width = Dimension.FillAvailable
        backgroundLayer.height = Dimension.FillAvailable

        gameplaySpace.referenceSize = Vec2(Playfield.SPACE_WIDTH, 720f)
        playfield.scaleOrigin = Anchor.TopLeft

        // Objects can be loaded before the first layout, the space is as wide as the window's safe area in proportion.
        val window = Verktex.graphics.window
        val (left, top, right, bottom) = Verktex.windowSafeArea
        objectPlayfield.setSpaceSize(
            Playfield.SPACE_WIDTH,
            Playfield.SPACE_WIDTH * (window.windowHeight - top - bottom) /
                (window.windowWidth - left - right).coerceAtLeast(1f)
        )

        playfield += behindObjects
        playfield += objectPlayfield
        playfield += overObjects

        gameplaySpace += playfield

        safeAreaLayer += gameplaySpace

        backgroundLayer += videoLayer
        backgroundLayer += storyboardLayer

        gameplay += backgroundLayer
        gameplay += safeAreaLayer
        gameplay += storyboardOverlayLayer
        root += gameplay

        root.timing.source = clock
    }

    /**
     * Scales and moves the playfield in the gameplay space as the playfield size and position settings ask, once the
     * scene was laid out.
     */
    fun applyPlayfieldSize() {
        if (root.bounds.width <= 0f) {
            return
        }

        val playfieldSize = OsuSettings.playfieldSize

        // The space gameplay is laid out in, which the playfield fills.
        val spaceWidth = gameplaySpace.measuredSize.x
        val spaceHeight = gameplaySpace.measuredSize.y

        // The point of the playfield that ends up at the center of the window.
        val centerX = spaceWidth * centerOf(playfieldSize, OsuSettings.playfieldHorizontalPosition)
        val centerY = spaceHeight * centerOf(playfieldSize, OsuSettings.playfieldVerticalPosition)

        playfield.scale = playfieldSize
        playfield.translationX = (spaceWidth / 2f - centerX * playfieldSize).px
        playfield.translationY = (spaceHeight / 2f - centerY * playfieldSize).px
    }

    /**
     * Puts the playfield back to the size of the gameplay space, as the attempt ends.
     */
    fun resetPlayfieldSize() {
        playfield.scale = 1f
        playfield.translationX = Dimension.Zero
        playfield.translationY = Dimension.Zero
    }

    // Where the center of a playfield of [size], at [position] in its range, is in the space, relatively.
    private fun centerOf(size: Float, position: Float) = Interpolation.linear(
        Interpolation.linear(0f, 0.5f, size),
        Interpolation.linear(1f, 0.5f, size),
        1 - position
    )

    private fun fillingLayer() = Container().apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }
}
