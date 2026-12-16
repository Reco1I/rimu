package com.osudroid.ui.game

import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.osudroid.ui.skin.CursorTrailStyle
import com.osudroid.ui.skin.SkinComponent
import com.osudroid.ui.skin.SkinPieces
import com.osudroid.skinning.skinTexture
import com.reco1l.verktex.Verktex
import com.osudroid.game.Playfield
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.ParticleSystem
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.transformsNow
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.rotateTo
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.transitionSlot
import com.osudroid.skinning.config.OsuSkin
import kotlin.math.pow
import kotlin.math.sqrt
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.time.FrameClock

/**
 * A cursor's look, the skin's [CursorPiece], which grows while it's pressed.
 */
class CursorSprite : Container() {

    val baseSize = OsuSettings.cursorSize * 2

    // Whether the skin lets it grow while pressed.
    private val expands = OsuSkin.current.cursor.expandCursor

    // Pressing and releasing replace each other, leaving the rotation loop alone.
    private val expansion = transitionSlot()

    private var isPressed = false

    private val piece = SkinPieces.current.create(SkinComponent.Cursor)

    /**
     * Where the cursor is placed from its position: its centre, or its top left corner for skins that ask for it.
     */
    val cursorOrigin = if (piece.isCentred) Anchor.Center else Anchor.TopLeft

    init {
        anchor = Anchor.Center
        origin = cursorOrigin
        scaleOrigin = cursorOrigin
        scale = baseSize
        +piece
    }


    override fun onAttached() {
        super.onAttached()
        startRotationLoop()
    }

    /**
     * Grows the cursor while it's pressed, unless the skin says it doesn't.
     *
     * Reference: https://github.com/ppy/osu/blob/master/osu.Game.Rulesets.Osu/UI/Cursor/OsuCursor.cs
     */
    fun press() {
        if (!expands || isPressed) {
            return
        }
        isPressed = true

        expansion.run {
            scale = baseSize
            transformsNow { scaleTo(baseSize * PRESSED_SCALE, EXPAND_DURATION, Easing.OutElasticHalf) }
        }
    }

    /**
     * Shrinks the cursor back once it's released.
     */
    fun release() {
        if (!isPressed) {
            return
        }
        isPressed = false

        expansion.run { transformsNow { scaleTo(baseSize, EXPAND_DURATION, Easing.OutQuad) } }
    }

    private fun startRotationLoop() {
        if (OsuSkin.current.cursor.rotateCursor) {
            rotateTo(360f, 14f).after {
                rotationZ = 0f
                startRotationLoop()
            }
        }
    }

    private companion object {
        const val PRESSED_SCALE = 1.2f
        const val EXPAND_DURATION = 0.4f
    }
}

/**
 * A cursor in the playfield, leaving a trail behind if the skin has one. It's placed in osu!pixels and sized for
 * osu!droid's 1280x720 screen, scaled by [Playfield.SCREEN_PIXEL].
 */
open class CursorEntity : Container() {

    protected val cursorSprite = CursorSprite()

    // Drawn over the cursor, it neither rotates nor grows. Only texture skins have it.
    private val middleSprite = Sprite().apply {
        anchor = Anchor.Center
        origin = cursorSprite.cursorOrigin
        scale = cursorSprite.baseSize
        texture = skinTexture("cursormiddle")
    }

    private val trail = SkinPieces.current.createOrNull(SkinComponent.CursorTrail)
        ?.takeIf { it.texture != null }
        ?.let { CursorTrail(cursorSprite, it) }
    private var isShowing = false

    /**
     * How long the cursor takes to cover half the way to where it's moved ([moveTo]), in seconds of real time, 0 for
     * it to be there right away. It's only what's shown: the cursor's events are where the pointer is.
     */
    var smoothingHalfLife = 0f

    // Where the cursor goes, and where it's drawn on its way there, in the playfield.
    private var targetX = 0f
    private var targetY = 0f
    private var shownX = 0f
    private var shownY = 0f

    // The engine's time the cursor was last moved towards its target, NaN when it was put there.
    private var lastSmoothedTime = Float.NaN


    init {
        origin = Anchor.Center
        isVisible = false
        scale = Playfield.SCREEN_PIXEL
        +cursorSprite
        +middleSprite
    }


    // It keeps its size whatever the size of the layer, the cursor can be bigger than the playfield.
    override fun adjustParentConstraints(constraints: LayoutConstraints) =
        LayoutConstraints(0f, Float.POSITIVE_INFINITY, 0f, Float.POSITIVE_INFINITY)

    /**
     * Moves the cursor to [x] and [y], in the playfield: on its way there over the following frames when it's smoothed
     * ([smoothingHalfLife]), unless it [snaps] there, as when the pointer is put down.
     */
    fun moveTo(x: Float, y: Float, snaps: Boolean = false) {
        targetX = x
        targetY = y

        if (snaps || smoothingHalfLife <= 0f) {
            placeAt(x, y)
            lastSmoothedTime = Float.NaN
        }
    }

    private fun placeAt(x: Float, y: Float) {
        shownX = x
        shownY = y
        setPosition(x, y)
    }

    override fun onUpdate(clock: FrameClock) {
        super.onUpdate(clock)

        if (smoothingHalfLife <= 0f) {
            return
        }

        // On the engine's clock: the gameplay's can be fast-forwarded or rate-adjusted, and updates this more than
        // once a frame while it catches up.
        val now = Verktex.clock.time
        val elapsed = if (lastSmoothedTime.isNaN()) 0f else now - lastSmoothedTime
        lastSmoothedTime = now

        if (elapsed <= 0f || shownX == targetX && shownY == targetY) {
            return
        }

        val progress = 1f - 2f.pow(-elapsed / smoothingHalfLife)
        placeAt(shownX + (targetX - shownX) * progress, shownY + (targetY - shownY) * progress)
    }

    fun setShowing(showing: Boolean) {
        if (!showing) {
            trail?.breakPath()
        }

        isShowing = showing
        isVisible = showing
    }

    /**
     * Whether the cursor is pressed, it grows while it is.
     */
    fun setPressed(pressed: Boolean) {
        if (pressed) cursorSprite.press() else cursorSprite.release()
    }

    open fun update(secondsElapsed: Float) {
        if (isShowing) {
            trail?.spawn(x.resolve(0f), y.resolve(0f), secondsElapsed)
        }
    }

    fun attachToScene(layer: Container) {
        trail?.let { layer += it }
        layer += this
    }
}

/**
 * The trail left behind by a cursor, as osu!stable's, in the skin's [style]: separate images every frame, or a
 * continuous trail along the path of the cursor.
 *
 * Reference: https://github.com/ppy/osu/blob/master/osu.Game.Rulesets.Osu/Skinning/Legacy/LegacyCursorTrail.cs
 */
private class CursorTrail(private val cursor: CursorSprite, private val style: CursorTrailStyle) : ParticleSystem(MAX_PARTICLES) {

    // The scale of the parts, the cursor's in the playfield.
    private val partScale = cursor.baseSize * Playfield.SCREEN_PIXEL

    private val isContinuous = style.isContinuous

    private val lifetime = if (isContinuous) CONTINUOUS_LIFETIME else SEPARATE_LIFETIME

    private val isCentred = style.isCentred

    private var timeSinceLast = SEPARATE_INTERVAL

    // Where the last part of a continuous trail was put, NaN when it starts again.
    private var lastX = Float.NaN
    private var lastY = Float.NaN


    init {
        texture = style.texture

        if (isContinuous) {
            blendMode = BlendMode.Additive
        }
    }


    /**
     * Makes the next part start the trail again, e.g. when the cursor was hidden.
     */
    fun breakPath() {
        lastX = Float.NaN
        lastY = Float.NaN
    }

    fun spawn(x: Float, y: Float, secondsElapsed: Float) {
        val texture = texture ?: return

        if (!isContinuous) {
            timeSinceLast += secondsElapsed

            if (timeSinceLast >= SEPARATE_INTERVAL) {
                timeSinceLast = 0f
                emitPart(x, y, texture.displayWidth, texture.displayHeight)
            }
            return
        }

        if (lastX.isNaN()) {
            lastX = x
            lastY = y
            emitPart(x, y, texture.displayWidth, texture.displayHeight)
            return
        }

        // Parts along the way, overlapping so they look like one.
        val interval = texture.displayWidth * partScale / 2.5f
        val dx = x - lastX
        val dy = y - lastY
        var distance = sqrt(dx * dx + dy * dy)

        if (interval <= 0f || distance < interval) {
            return
        }

        val directionX = dx / distance
        val directionY = dy / distance

        while (distance >= interval) {
            lastX += directionX * interval
            lastY += directionY * interval
            distance -= interval
            emitPart(lastX, lastY, texture.displayWidth, texture.displayHeight)
        }
    }

    private fun emitPart(x: Float, y: Float, width: Float, height: Float) {
        // Particles are centred, a trail with its origin at the top left is offset by half their size.
        val offsetX = if (isCentred) 0f else width * partScale / 2f
        val offsetY = if (isCentred) 0f else height * partScale / 2f

        emit(
            x = x + offsetX,
            y = y + offsetY,
            lifetime = lifetime,
            startScale = partScale,
            startAlpha = 1f,
            endAlpha = 0f,
            rotation = if (style.rotates) cursor.rotationZ else 0f
        )
    }

    private companion object {
        const val MAX_PARTICLES = 512

        const val SEPARATE_INTERVAL = 1f / 60f
        const val SEPARATE_LIFETIME = 0.15f
        const val CONTINUOUS_LIFETIME = 0.5f
    }
}
