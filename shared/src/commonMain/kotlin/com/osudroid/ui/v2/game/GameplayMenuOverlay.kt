package com.osudroid.ui.v2.game

import com.osudroid.OsuGame
import com.osudroid.game.play.Player
import com.reco1l.verktex.data.ScaleType
import com.osudroid.game.Playfield
import com.osudroid.ui.v2.SkinSounds
import com.osudroid.ui.v2.SkinTextures
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScalingContainer
import com.reco1l.verktex.ui.fadeIn
import kotlin.math.hypot

/**
 * A menu shown on top of the frozen gameplay, as osu!lazer's `GameplayMenuOverlay`: [PauseOverlay] and [FailOverlay].
 * Each adds its own items first ([addLeadingItems]), then Retry and Back, which every menu has. It takes the presses,
 * none reaching the gameplay below while it's shown.
 *
 * @param background The skin texture shown behind the items.
 */
sealed class GameplayMenuOverlay(protected val player: Player, background: String) : Container() {

    // Laid out for a screen 1280 wide, as gameplay is.
    private val items = LinearContainer().apply {
        orientation = LinearContainer.Orientation.Vertical
        anchor = Anchor.Center
        origin = Anchor.Center
    }


    init {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable

        SkinTextures[background]?.let {
            +Sprite(it).apply {
                width = Dimension.FillAvailable
                height = Dimension.FillAvailable
                scaleType = ScaleType.Crop
            }
        }

        +ScalingContainer().apply {
            referenceSize = Vec2(Playfield.SPACE_WIDTH, 720f)
            +items
        }

        @Suppress("LeakingThis")
        addLeadingItems()

        addItem("pause-retry") {
            SkinSounds["failsound"].stop()
            SkinSounds["menuhit"].play()
            player.loader.retry()
        }

        addItem("pause-back") {
            player.loader.results.replayID = -1
            SkinSounds["menuback"].play()
            player.loader.quit()
        }
    }


    /**
     * Adds the items of this menu shown above Retry and Back, with [addItem]. Called as the menu is made.
     */
    protected abstract fun addLeadingItems()

    /**
     * Adds an item, the skin's [texture], calling [onClick] when pressed.
     */
    protected fun addItem(texture: String, onClick: () -> Unit) {
        items += MenuItem(texture, onClick)
    }

    fun show() {
        alpha = 0f
        Verktex.addOverlay(this)
        fadeIn(0.4f)
    }

    fun hide() {
        Verktex.removeOverlay(this)
    }

    override fun onUpdate(clock: FrameClock) {
        if (Verktex.scene != player) {
            hide()
            return
        }

        super.onUpdate(clock)
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        super.onInputEvent(event)

        // The gameplay below must not receive anything while paused.
        return event is PointerEvent
    }


    private class MenuItem(texture: String, private val onClick: () -> Unit) : Sprite(SkinTextures[texture]) {

        private var isPressed = false
        private var pressX = 0f
        private var pressY = 0f


        init {
            anchor = Anchor.TopCenter
            origin = Anchor.TopCenter
        }


        override fun onInputEvent(event: InputEvent): Boolean {
            if (event !is PointerEvent) {
                return false
            }

            when (event.action) {
                PointerEvent.Action.Down -> {
                    isPressed = containsScenePoint(event.x, event.y)
                    pressX = event.x
                    pressY = event.y
                }

                PointerEvent.Action.Move -> {
                    if (isPressed && hypot(event.x - pressX, event.y - pressY) > 50f) {
                        isPressed = false
                    }
                }

                PointerEvent.Action.Up -> {
                    if (isPressed && containsScenePoint(event.x, event.y)) {
                        isPressed = false
                        onClick()
                    }

                    isPressed = false
                }

                else -> isPressed = false
            }

            return isPressed
        }
    }
}
