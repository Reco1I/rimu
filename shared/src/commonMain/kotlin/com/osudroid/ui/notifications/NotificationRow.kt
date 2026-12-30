package com.osudroid.ui.notifications

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.osudroid.notifications.Notification
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.LoadingIndicator
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.toast.Toast
import kotlin.math.abs

/**
 * A notification in the [NotificationCenter] or its [preview][NotificationPreviews]: a [Toast] with what a task shows while it runs, a
 * loading indicator ([isIndeterminate]) or a progress bar ([progress]), and a button below the text
 * ([setAction]). Tapping it anywhere else calls [onTap].
 */
open class NotificationRow : Toast() {

    private val loadingIndicator = LoadingIndicator().apply {
        width = 20f.dip
        height = 20f.dip
        anchor = Anchor.CenterLeft
        origin = Anchor.CenterLeft
        isVisible = false
    }

    private val progressFill = Box().apply {
        height = fill()
        width = fill(0f)
        color = themed { palette.accent }
        radius = CornerRadius(2f.dip)
    }

    private val progressTrack = Container().apply {
        width = fill()
        height = 4f.dip
        background = Background.Color(themed { palette.controlInactiveBackground })
        radius = CornerRadius(2f.dip)
        isVisible = false
        +progressFill
    }

    private val actionButton = TextButton().apply {
        variant = Button.Variant.Soft
        density = Button.Density.Small
        isVisible = false
    }

    /**
     * The progress of a task, from 0 to 1, shown as a bar below the text, or null for no bar.
     */
    var progress: Float? = null
        set(value) {
            field = value
            progressTrack.isVisible = value != null
            progressFill.width = fill(value?.coerceIn(0f, 1f) ?: 0f)
        }

    /**
     * Whether a task runs without a known progress, shown as a loading indicator.
     */
    var isIndeterminate: Boolean
        get() = loadingIndicator.isVisible
        set(value) {
            loadingIndicator.isVisible = value
        }

    /**
     * Called when it's tapped, but for its buttons and swiping it away. Null when tapping it does nothing.
     */
    var onTap: (() -> Unit)? = null

    // The pointer that may be tapping it, -1 if none, and where it went down.
    private var tapPointerId = -1
    private var tapStartX = 0f
    private var tapStartY = 0f


    init {
        scaleOrigin = Anchor.Center

        // Before the text, and the progress and the button below it.
        add(0, loadingIndicator)
        addToBody(progressTrack)
        addToBody(actionButton)
    }


    /**
     * Shows a button labeled [text] below the text, which calls [onClick], or removes it when
     * [text] is null.
     */
    fun setAction(text: CharSequence?, onClick: () -> Unit = {}) {
        actionButton.isVisible = text != null
        actionButton.text = text ?: ""
        actionButton.onActionUp = { onClick() }
    }

    /**
     * Shows what [notification] tells as of [now], in milliseconds since the epoch, without its button nor what
     * tapping it does.
     */
    fun show(notification: Notification, now: Long) {
        title = NotificationCenter.titleOf(notification, now)
        text = notification.text
        progress = notification.progress
        isIndeterminate = notification.isIndeterminate
        // Running tasks stay until they end, the others can be closed or swiped away.
        isDismissible = notification.state != Notification.State.Active
    }


    override fun onInputEvent(event: InputEvent): Boolean {
        val isConsumed = super.onInputEvent(event)

        if (event !is PointerEvent) {
            return isConsumed
        }

        if (event.action == PointerEvent.Action.Down) {
            // The press of one of its buttons is the button's.
            if (onTap == null || actionButton.isPressed || any { it is Button && it.isPressed }) {
                return isConsumed
            }
            tapPointerId = event.pointerId
            tapStartX = event.x
            tapStartY = event.y
            scaleTo(PRESSED_SCALE, PRESS_DURATION, Easing.OutQuint)
            return true
        }

        if (event.pointerId != tapPointerId) {
            return isConsumed
        }

        when (event.action) {
            // A swipe, or a scroll of the list.
            PointerEvent.Action.Move -> {
                val tolerance = TAP_TOLERANCE.toPixels()
                if (abs(event.x - tapStartX) > tolerance || abs(event.y - tapStartY) > tolerance) {
                    endTap()
                }
            }

            PointerEvent.Action.Up -> {
                endTap()
                if (containsScenePoint(event.x, event.y)) {
                    onTap?.invoke()
                    return true
                }
            }

            else -> endTap()
        }
        return isConsumed
    }

    private fun endTap() {
        tapPointerId = -1
        scaleTo(1f, PRESS_DURATION, Easing.OutQuint)
    }


    private companion object {
        const val PRESSED_SCALE = 0.97f
        const val PRESS_DURATION = 0.2f

        // How far a tap can move.
        val TAP_TOLERANCE = 12f.dip
    }
}
