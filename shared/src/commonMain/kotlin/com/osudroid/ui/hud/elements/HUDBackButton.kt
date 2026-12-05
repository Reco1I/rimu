package com.osudroid.ui.hud.elements

import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.osudroid.skinning.skinTexture
import com.osudroid.ui.hud.GameplayState
import com.osudroid.OsuGame
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.time.FrameClock

import com.reco1l.verktex.ui.shape.Circle
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.math.FloatInterpolation
import com.osudroid.ui.hud.HUDElement
import com.osudroid.ui.hud.HUDOverlay
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.graphics.CompareFunction
import com.reco1l.verktex.graphics.DepthState
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.container.Container

class HUDBackButton(private val game: GameplayState) : HUDElement() {

    override val shouldBeShown = true

    private val requiredPressTimeMs = Settings[OsuSettings.BackButtonPressTime].toFloat()

    private val arrow = Sprite().apply {
        texture = skinTexture("back-arrow")
        anchor = Anchor.Center
        origin = Anchor.Center
        width = 0.6f.pct
        height = 0.6f.pct
    }

    private val backCircle = Circle().apply {
        setPortion(0f)
        anchor = Anchor.Center
        origin = Anchor.Center
        color = Colors.White
        depthState = DepthState(enabled = true, writeEnabled = true, function = CompareFunction.Less)

        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    private val frontCircle = Circle().apply {
        anchor = Anchor.Center
        origin = Anchor.Center
        color = Color3(0x002626)
        clearDepthBeforeDraw = true
        depthState = DepthState(enabled = true, writeEnabled = true, function = CompareFunction.Less)

        width = 0.95f.pct
        height = 0.95f.pct
    }


    // Fades as the button is held, the element's own alpha being the skin's.
    private val content = Container().apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
        alpha = 0.25f
    }


    private var holdDurationMs = 0f
        set(value) {
            field = value.coerceIn(0f, requiredPressTimeMs)

            // The progress is intentionally kept at 0 for 0 activation time to keep the button in its initial state.
            val progress = if (requiredPressTimeMs > 0) field / requiredPressTimeMs else 0f
            val scale = 1f + progress / 2f

            content.alpha = FloatInterpolation.floatAt(holdDurationMs, 0.25f, 0.5f, 0f, requiredPressTimeMs, Easing.OutCubic)
            backCircle.setPortion(progress)
            backCircle.scale = scale
            frontCircle.scale = scale
            arrow.scale = scale
        }


    private var isPressed = false


    init {
        width = SIZE.px
        height = SIZE.px
        content += frontCircle
        content += backCircle
        content += arrow
        +content
    }


    // While the HUD is edited, the button is only placed.
    private val isEditing: Boolean
        get() = (parent as? HUDOverlay)?.isEditing == true

    override fun onUpdate(clock: FrameClock) {
        if (!isEditing) {
            val realMsElapsed = clock.elapsedFrameTime * 1000

            if (isPressed) {
                holdDurationMs += realMsElapsed

                if (holdDurationMs >= requiredPressTimeMs) {
                    isPressed = false
                    game.pause()
                }
            } else {
                holdDurationMs -= realMsElapsed * 2
            }
        }

        super.onUpdate(clock)
    }

    override fun onInputEvent(event: InputEvent): Boolean {

        if (isEditing || event !is PointerEvent) {
            return super.onInputEvent(event)
        }

        when (event.action) {
            PointerEvent.Action.Down -> {
                if (containsScenePoint(event.x, event.y)) {
                    isPressed = true
                    return true
                }
            }

            PointerEvent.Action.Move -> {
                if (isPressed) {
                    isPressed = containsScenePoint(event.x, event.y)
                    return true
                }
            }

            PointerEvent.Action.Up -> {
                if (isPressed) {
                    isPressed = false
                    return true
                }
            }

            else -> isPressed = false
        }

        return false
    }


    companion object {
        private const val SIZE = 72f
    }
}