package com.osudroid.ui.notifications

import com.reco1l.verktex.data.fill
import com.osudroid.notifications.Notification
import com.osudroid.notifications.Notifications
import com.osudroid.resources.Res
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.px
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Modal
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import kotlin.time.Clock

/**
 * The list of [Notifications], below the button that opens it ([trigger]), or at the top right corner
 * without one: the tasks running, with their progress, and the messages and tasks that ended, until
 * they're cleared, closed or swiped away. Tapping one hides the center and does what it's for
 * ([Notification.onTap]).
 */
class NotificationCenter(internal val trigger: Button? = null) : Modal() {

    private lateinit var list: LinearContainer
    private lateinit var emptyText: Text
    private lateinit var scroll: ScrollableContainer

    // The row of each notification shown, in the order of the list.
    private val rows = LinkedHashMap<Notification, NotificationRow>()

    private var shownRevision = -1

    // The ages of the rows are updated every few seconds.
    private var ageUpdateTime = 0f


    init {
        // Without the dimmed backdrop of modals.
        background = Background.Color(Color4.Transparent)
        // Placed below its trigger, in the modal's space over the whole window.
        isCardInSafeArea = false

        card.apply {
            anchor = Anchor.TopLeft
            origin = Anchor.TopRight
            scaleOrigin = Anchor.Center
            width = 360f.dip
            padding = Padding(12f.dip)

            linearContainer {
                width = fill()
                orientation = LinearContainer.Orientation.Vertical
                spacing = 8f.dip

                container {
                    width = fill()

                    text {
                        anchor = Anchor.CenterLeft
                        origin = Anchor.CenterLeft
                        text = Res.string.notifications_title
                        color = themed { palette.accent }
                    }

                    textButton {
                        anchor = Anchor.CenterRight
                        origin = Anchor.CenterRight
                        variant = Button.Variant.Ghost
                        density = Button.Density.Small
                        text = Res.string.notifications_clear
                        onActionUp = { Notifications.clearFinished() }
                    }
                }

                emptyText = text {
                    width = fill()
                    alignment = Anchor.Center
                    padding = Padding(top = 16f.dip, bottom = 16f.dip)
                    fontSettings = themed { typography.smallBody }
                    color = themed { palette.contentSecondary }
                    text = Res.string.notifications_empty
                }

                scroll = scrollableContainer {
                    width = fill()
                    // The rows scrolled out of it stay under the header.
                    clipping = ClipMode.Bounds
                    scrollAxes = Axis.Y
                    showHorizontalIndicator = false

                    list = linearContainer {
                        width = fill()
                        orientation = LinearContainer.Orientation.Vertical
                        spacing = 6f.dip
                    }
                }
            }
        }
    }

    override fun onShow() {
        // It lists what the previews show.
        shown = this
        NotificationPreviews.clear()

        place()
        Notifications.markAllRead()
        updateRows()
        super.onShow()
    }

    private fun place() {
        val trigger = trigger
        val cardX: Float
        val cardY: Float

        if (trigger != null) {
            // Below the button that opens this modal, right edges aligned, as the music player.
            val (sceneX, sceneY) = trigger.toSceneSpace(trigger.bounds.width, trigger.bounds.height)

            // The card is laid out over the whole modal, as the trigger is placed.
            val (x, y) = toLocalSpaceFromScene(sceneX, sceneY)
            cardX = x
            cardY = y + 12f.dip.toPixels()
        } else {
            cardX = bounds.width - safeArea.z - 16f.dip.toPixels()
            cardY = safeArea.y + 16f.dip.toPixels()
        }

        card.x = cardX.px
        card.y = cardY.px

        // The list scrolls within what's left of the window below it, the header and the margins.
        val available = bounds.height - safeArea.w - cardY - 96f.dip.toPixels()
        scroll.maxHeight = available.coerceAtLeast(96f.dip.toPixels()).px
    }

    override fun onUpdate(clock: FrameClock) {
        if (isShown) {
            place()

            ageUpdateTime += clock.elapsedFrameTime

            // What's posted while it's open is seen.
            if (Notifications.revision != shownRevision || ageUpdateTime >= 5f) {
                if (Notifications.unreadCount > 0) {
                    Notifications.markAllRead()
                }
                updateRows()
            }
        }

        super.onUpdate(clock)
    }

    /**
     * Shows the notifications as they are now, reusing the rows of those already shown.
     */
    private fun updateRows() {
        shownRevision = Notifications.revision
        ageUpdateTime = 0f

        val entries = Notifications.entries
        val now = Clock.System.now().toEpochMilliseconds()

        // The order changes only when one is posted or removed.
        if (entries != rows.keys.toList()) {
            val previous = HashMap(rows)
            rows.clear()
            list.clearChildren()

            for (notification in entries) {
                val row = previous[notification] ?: createRow()
                rows[notification] = row
                list += row
            }
        }

        for ((notification, row) in rows) {
            row.show(notification, now)
            // The action may open a scene, which the center would cover.
            row.setAction(notification.actionLabel) {
                hide()
                notification.onAction()
            }

            row.onTap = notification.onTap?.let { onTap ->
                {
                    hide()
                    onTap()
                }
            }
            row.onDismiss = { notification.dismiss() }
        }

        emptyText.isVisible = entries.isEmpty()
    }

    private fun createRow() = NotificationRow().apply {
        width = fill()
        maxWidth = null
        background = Background.Color(themed { palette.controlInactiveBackground })
    }

    companion object {

        // The one shown last.
        private var shown: NotificationCenter? = null

        /**
         * Whether a notification center is open.
         */
        val isOpen: Boolean
            get() = shown?.let { it.isShown && it.parent != null } == true

        /**
         * The title of a notification, with how long ago it ended for those that did.
         */
        fun titleOf(notification: Notification, now: Long): CharSequence {
            if (notification.state == Notification.State.Active) {
                return notification.title
            }

            val minutes = (now - notification.time) / 60_000
            val age = when {
                minutes < 1 -> Res.string.notifications_just_now
                minutes < 60 -> Res.string.notifications_minutes_ago.format(minutes)
                else -> Res.string.notifications_hours_ago.format(minutes / 60)
            }
            return "${notification.title} · $age"
        }
    }
}
