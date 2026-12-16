package com.osudroid.game.play

import com.osudroid.game.Cursor
import com.osudroid.game.CursorEvent
import com.osudroid.game.GameplayContext
import com.osudroid.ui.game.GameplayPlayfield
import com.reco1l.verktex.Platform
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.Clock
import com.reco1l.verktex.ui.Component

/**
 * The layer taking the player's touches, filling the scene below the HUD and the replay's controls: through the
 * engine's routing it gets the presses none of them took, given to the [cursors] as cursor events in osu!pixels,
 * placed in time on the gameplay clock, and recorded into the replay of the attempt.
 *
 * The hit objects never take input themselves: they're judged in the gameplay steps from the state of the cursors,
 * which a replay's [ReplayInputSource] moves instead of this.
 *
 * @param cursors The cursors of the player, one for each pointer.
 * @param clock The gameplay clock, which the events are placed on.
 * @param context The context of the attempt, made again as the HUD editor plays it again.
 * @param isEnabled Whether the cursors take touches: not while a replay plays nor once the game is over.
 * @param recorder Records the replay of the player's input, null when none is recorded.
 * @param onTouchDown Called with the time of each press, in seconds, for the HUD.
 */
class PlayerInput(
    private val cursors: Array<Cursor?>,
    private val cursorPresenter: CursorPresenter,
    private val playfield: GameplayPlayfield,
    private val clock: Clock,
    private val context: () -> GameplayContext,
    private val isEnabled: () -> Boolean,
    private val recorder: ReplayRecorder?,
    private val onTouchDown: (time: Float) -> Unit
) : Component() {

    /**
     * When the last gameplay step ran, in [Platform.uptimeMillis], 0 before the first: events are placed in time
     * from it.
     */
    var lastStepTime = 0L

    init {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    override fun onDraw(renderer: Renderer) = Unit

    override fun onInputEvent(event: InputEvent): Boolean {
        return event is PointerEvent && isEnabled() && onPointerEvent(event)
    }

    // Gives [event] to its cursor. Returns whether it was taken.
    private fun onPointerEvent(event: PointerEvent): Boolean {
        val id = event.pointerId
        if (id < 0 || id >= cursors.size) {
            return false
        }

        val cursor = cursors[id]!!
        val action = event.action

        if (action == PointerEvent.Action.Down && isAtPressLimit()) {
            return false
        }

        val context = context()
        val time = clock.time
        val offset = offsetSinceStep(event.time, context)
        val eventTime = (time * 1000 + offset).toInt()

        val sprite = cursorPresenter.sprite(id)
        val position = playfield.toPlayfield(event.x, event.y)
        val cursorEvent = CursorEvent.obtain(event, position.x, position.y, playfield.visibleArea, context.reflectsInput)

        cursorEvent.trackTime = time * 1000
        cursorEvent.offset = offset.toDouble()

        // Smoothed when the setting asks, but for a press: the finger was put down there.
        sprite?.moveTo(cursorEvent.playfieldPosition.x, cursorEvent.playfieldPosition.y, snaps = action == PointerEvent.Action.Down)

        when {
            action == PointerEvent.Action.Down -> {
                sprite?.setShowing(true)
                onTouchDown(eventTime / 1000f)
                cursor.addEvent(cursorEvent)
                recorder?.addPress(eventTime, cursorEvent.trackPosition, id)
            }

            cursor.mouseDown && action == PointerEvent.Action.Move -> {
                sprite?.setShowing(true)
                cursor.addEvent(cursorEvent)
                recorder?.addMove(eventTime, cursorEvent.trackPosition, id)
            }

            cursor.mouseDown && action == PointerEvent.Action.Up -> {
                sprite?.setShowing(false)
                cursor.addEvent(cursorEvent)
                recorder?.addUp(eventTime, id)
            }

            action == PointerEvent.Action.Cancel -> releaseAll()

            else -> return false
        }
        return true
    }

    /**
     * Releases every cursor pressed, as the play pauses or ends.
     */
    fun releaseAll() {
        val currentTime = Platform.uptimeMillis
        val trackTime = clock.time * 1000 + offsetSinceStep(currentTime, context())

        for (i in cursors.indices) {
            val cursor = cursors[i]!!

            if (cursor.mouseDown) {
                val upEvent = CursorEvent.obtain()

                upEvent.systemTime = currentTime
                upEvent.trackTime = trackTime
                upEvent.action = PointerEvent.Action.Up

                cursor.addEvent(upEvent)

                recorder?.addUp(trackTime.toInt(), i)
            }

            cursorPresenter.sprite(i)?.setShowing(false)
        }
    }

    // Whether as many cursors as can be pressed at once are pressed.
    private fun isAtPressLimit(): Boolean {
        var pressed = 0

        for (i in cursors.indices) {
            if (cursors[i]!!.mouseDown && ++pressed >= MAX_PRESSED_CURSORS) {
                return true
            }
        }
        return false
    }

    // The time from the last gameplay step to [uptime], in milliseconds of the play.
    private fun offsetSinceStep(uptime: Long, context: GameplayContext): Float =
        if (lastStepTime > 0) (uptime - lastStepTime) * context.timing.speedMultiplier else 0f

    private companion object {
        // How many cursors can be pressed at once.
        const val MAX_PRESSED_CURSORS = 3
    }
}
