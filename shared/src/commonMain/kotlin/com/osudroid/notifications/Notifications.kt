package com.osudroid.notifications

import com.osudroid.ui.notifications.NotificationPreviews
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.incrementAndFetch
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.time.Clock

/**
 * What the game tells the player outside of a scene: messages and the progress of the tasks that
 * run in the background (imports, difficulty calculation, downloads).
 *
 * Each message shows a [preview][NotificationPreviews] by the notification center's button for a few
 * seconds, and so does a task when it starts and when it ends. The
 * [notification center][com.osudroid.ui.notifications.NotificationCenter] lists them all until
 * they're cleared. It can be posted and changed from any thread, and works without the engine (e.g.
 * in tests), where nothing is shown.
 */
object Notifications {

    /**
     * How many notifications are kept, the oldest finished ones are forgotten first.
     */
    const val MAX_ENTRIES = 50

    private val lock = SynchronizedObject()

    // Newest first.
    private val list = ArrayList<Notification>()

    private val revisionCounter = AtomicInt(0)


    /**
     * Changes each time a notification is posted, changed or removed, so that the UI knows when to
     * show them again.
     */
    val revision: Int
        get() = revisionCounter.load()

    /**
     * The notifications, newest first.
     */
    val entries: List<Notification>
        get() = synchronized(lock) { list.toList() }

    /**
     * How many tasks are running.
     */
    val activeCount: Int
        get() = synchronized(lock) { list.count { it.state == Notification.State.Active } }

    /**
     * How many notifications weren't seen in the notification center.
     */
    val unreadCount: Int
        get() = synchronized(lock) { list.count { !it.isRead } }


    /**
     * Posts a message.
     *
     * @param isError Whether it tells of something that failed.
     * @param action The label of a button of the notification center's row, which calls
     * [onAction], none if null.
     * @param onTap What tapping it in the notification center does, see [Notification.onTap].
     */
    fun post(
        title: CharSequence,
        text: CharSequence,
        isError: Boolean = false,
        action: CharSequence? = null,
        onTap: (() -> Unit)? = null,
        onAction: () -> Unit = {}
    ): Notification {
        val notification = Notification(title, text, if (isError) Notification.State.Failed else Notification.State.Info)
        if (action != null) {
            notification.setAction(action, onAction)
        }
        notification.onTap = onTap
        add(notification)
        NotificationPreviews.show(notification)
        return notification
    }

    /**
     * Posts a task, which runs until [Notification.complete] or [Notification.fail] are called, or
     * until it's [dismissed][Notification.dismiss] without telling anything.
     *
     * @param showPreview Whether its preview shows as it starts, otherwise it's only listed in the
     * notification center while it runs.
     */
    fun startTask(
        title: CharSequence,
        text: CharSequence,
        isIndeterminate: Boolean = true,
        showPreview: Boolean = true
    ): Notification {
        val notification = Notification(title, text, Notification.State.Active)
        notification.isIndeterminate = isIndeterminate
        // Seen while it runs, it's unread again once it ends.
        notification.isRead = !showPreview
        add(notification)
        if (showPreview) {
            NotificationPreviews.show(notification)
        }
        return notification
    }

    /**
     * Marks every notification as seen.
     */
    fun markAllRead() {
        synchronized(lock) { list.forEach { it.isRead = true } }
        changed()
    }

    /**
     * Removes the notifications that aren't running tasks.
     */
    fun clearFinished() {
        synchronized(lock) { list.removeAll { it.state != Notification.State.Active } }
        changed()
    }

    /**
     * Removes every notification, for tests.
     */
    internal fun reset() {
        synchronized(lock) { list.clear() }
        changed()
    }


    private fun add(notification: Notification) {
        synchronized(lock) {
            list.add(0, notification)

            while (list.size > MAX_ENTRIES) {
                // The oldest finished one, or the oldest one if they're all running.
                val index = list.indexOfLast { it.state != Notification.State.Active }.takeIf { it >= 0 } ?: list.lastIndex
                list.removeAt(index)
            }
        }
        changed()
    }

    internal fun remove(notification: Notification) {
        synchronized(lock) { list.remove(notification) }
        changed()
    }

    internal fun changed() {
        revisionCounter.incrementAndFetch()
    }
}

/**
 * A message or a task of [Notifications]. Its properties can be changed from any thread.
 */
class Notification internal constructor(title: CharSequence, text: CharSequence, state: State) {

    enum class State {
        /** A message. */
        Info,
        /** A task that runs. */
        Active,
        /** A task that ended. */
        Completed,
        /** A task that failed, or an error message. */
        Failed
    }

    /**
     * When it was posted or, for a task that ended, when it did, in milliseconds since the epoch.
     */
    @Volatile
    var time = Clock.System.now().toEpochMilliseconds()
        private set

    /**
     * The state of the message or the task.
     */
    @Volatile
    var state = state
        private set

    /**
     * Whether it was seen in the notification center.
     */
    @Volatile
    var isRead = false
        internal set

    /**
     * The title above the message.
     */
    var title: CharSequence = title
        set(value) {
            field = value
            Notifications.changed()
        }

    /**
     * The message.
     */
    var text: CharSequence = text
        set(value) {
            field = value
            Notifications.changed()
        }

    /**
     * The progress of a task, from 0 to 1, or null for none.
     */
    @Volatile
    var progress: Float? = null
        set(value) {
            field = value
            Notifications.changed()
        }

    /**
     * Whether a task runs without a known progress.
     */
    @Volatile
    var isIndeterminate = false
        set(value) {
            field = value
            Notifications.changed()
        }

    /**
     * The label of its button in the notification center, null for none. A task's is removed
     * when it ends.
     */
    @Volatile
    var actionLabel: CharSequence? = null
        private set

    /**
     * What its button does.
     */
    @Volatile
    var onAction: () -> Unit = {}
        private set

    /**
     * What tapping it in the notification center does, besides closing the center, e.g. showing what
     * it tells of. Null for nothing.
     */
    @Volatile
    var onTap: (() -> Unit)? = null
        internal set(value) {
            field = value
            Notifications.changed()
        }


    /**
     * Shows a button labeled [label] in the notification center, which calls [onClick], or
     * removes it when [label] is null.
     */
    fun setAction(label: CharSequence?, onClick: () -> Unit = {}) {
        actionLabel = label
        onAction = onClick
        Notifications.changed()
    }

    /**
     * Ends the task, telling [text]. Tapping it calls [onTap] from then on.
     */
    fun complete(text: CharSequence = this.text, onTap: (() -> Unit)? = null) = finish(State.Completed, text, onTap)

    /**
     * Ends the task as failed, telling [text].
     */
    fun fail(text: CharSequence = this.text) = finish(State.Failed, text, null)

    /**
     * Forgets it, ending a task without telling anything, e.g. one that had nothing to do.
     */
    fun dismiss() {
        if (state == State.Active) {
            state = State.Completed
        }
        Notifications.remove(this)
    }

    private fun finish(state: State, text: CharSequence, onTap: (() -> Unit)?) {
        if (this.state != State.Active) {
            return
        }

        this.state = state
        time = Clock.System.now().toEpochMilliseconds()
        actionLabel = null
        onAction = {}
        this.onTap = onTap
        progress = null
        isIndeterminate = false
        isRead = false
        this.text = text

        NotificationPreviews.show(this)
    }
}
