package com.osudroid.ui.notifications

import com.osudroid.OsuGame
import com.osudroid.notifications.Notification
import com.osudroid.notifications.Notifications
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.px
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.transformSequence
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shows each notification for a few seconds as it's posted, as the [NotificationCenter] lists it but without its
 * button: below the menu's button that opens the center or, in the scenes without one, at the top right corner. Tapping
 * it opens the center; closing or swiping it away leaves the notification in the center.
 *
 * They show one at a time, over the scene. Those posted while the game is played wait for the play to end, and those
 * posted while the center is open only show there.
 */
object NotificationPreviews {

    // How many wait for their turn at most: the oldest are left to the center.
    private const val MAX_WAITING = 3

    /**
     * The center of the scene shown, which the previews show below the button of and open. Null when the scene
     * has none, one is then opened over it.
     */
    var center: NotificationCenter? = null

    // Changed under the tree lock, as the components.
    private val queue = ArrayDeque<Notification>()

    private var current: NotificationPreview? = null

    // Waits for the play to end.
    private var waitingJob: Job? = null


    /**
     * Shows the preview of [notification] after those shown before it, or for longer if it's the one showing. Called
     * from any thread; nothing is shown without the engine.
     */
    fun show(notification: Notification) {
        if (Verktex.isInitialized) {
            Verktex.withTreeLock { enqueue(notification) }
        }
    }

    /**
     * Hides the preview showing, and forgets those waiting.
     */
    internal fun clear() {
        queue.clear()
        current?.hide()
    }

    private fun enqueue(notification: Notification) {
        val current = current

        if (NotificationCenter.isOpen) {
            return
        }

        if (current != null && current.notification === notification && !current.isHiding) {
            current.restart()
            return
        }

        if (notification !in queue) {
            queue.addLast(notification)
            if (queue.size > MAX_WAITING) {
                queue.removeFirst()
            }
        }

        if (current == null) {
            showNext()
        }
    }

    private fun showNext() {
        if (queue.isEmpty()) {
            return
        }

        if (OsuGame.isPlaying) {
            waitForPlayEnd()
            return
        }

        // Those dismissed meanwhile have nothing to tell anymore.
        val entries = Notifications.entries
        var next = queue.removeFirstOrNull()
        while (next != null && next !in entries) {
            next = queue.removeFirstOrNull()
        }

        if (next != null) {
            current = NotificationPreview(next, ::onHidden).also {
                Verktex.addOverlay(it)
                it.playEntrance()
            }
        }
    }

    private fun onHidden(preview: NotificationPreview) {
        preview.removeSelf()

        if (current === preview) {
            current = null
            showNext()
        }
    }

    private fun waitForPlayEnd() {
        if (waitingJob?.isActive == true) {
            return
        }

        waitingJob = OsuGame.scope.launch {
            while (OsuGame.isPlaying) {
                delay(500.milliseconds)
            }
            Verktex.withTreeLock {
                waitingJob = null
                if (current == null) {
                    showNext()
                }
            }
        }
    }
}

/**
 * The preview of [notification], which follows it while it shows, see [NotificationPreviews].
 */
private class NotificationPreview(val notification: Notification, private val onHidden: (NotificationPreview) -> Unit) : NotificationRow() {

    var isHiding = false
        private set

    private var shownRevision = -1
    private var shownTime = 0f


    init {
        // As wide as the rows of the center.
        width = 336f.dip
        anchor = Anchor.TopRight
        origin = Anchor.TopRight
        x = (-MARGIN).dip
        alpha = 0f

        onDismiss = ::hide
        onTap = {
            hide()
            val center = NotificationPreviews.center ?: NotificationCenter().apply { detachOnHide = true }
            center.show()
        }
        update()
    }

    fun playEntrance() {
        translationY = (-ENTRANCE_DISTANCE).dip
        transformSequence {
            fadeIn(FADE_DURATION, Easing.OutCubic)
            translateToY(0f, ENTRANCE_DURATION, Easing.OutCubic)
        }
    }

    /**
     * Shows it for as long as if it had just been shown.
     */
    fun restart() {
        shownTime = 0f
    }

    fun hide() {
        if (!isHiding) {
            isHiding = true
            fadeTo(0f, FADE_DURATION, Easing.OutQuad).after { onHidden(this) }
        }
    }

    private fun update() {
        // Below the button of the center, or in its place.
        val button = NotificationPreviews.center?.trigger
        y = (MARGIN.dip.toPixels() + if (button != null) button.bounds.height + BUTTON_GAP.dip.toPixels() else 0f).px

        val revision = Notifications.revision
        if (revision != shownRevision) {
            shownRevision = revision
            show(notification, Clock.System.now().toEpochMilliseconds())
        }
    }

    override fun onUpdate(clock: FrameClock) {
        update()

        shownTime += clock.elapsedFrameTime

        // Over once its time is, the game is played or the notification is gone.
        if (!isHiding && (shownTime >= DURATION || OsuGame.isPlaying || notification !in Notifications.entries)) {
            hide()
        }
        super.onUpdate(clock)
    }


    private companion object {

        // How long it shows, in seconds.
        const val DURATION = 4f

        // The margins of the main menu's top bar, and the center's gap below its button, in dip.
        const val MARGIN = 16f
        const val BUTTON_GAP = 12f

        const val FADE_DURATION = 0.2f
        const val ENTRANCE_DURATION = 0.35f
        const val ENTRANCE_DISTANCE = 16f
    }
}
