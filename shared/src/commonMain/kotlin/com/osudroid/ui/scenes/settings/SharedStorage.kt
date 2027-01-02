package com.osudroid.ui.scenes.settings

import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.UpdateDispatcher
import com.osudroid.library.LibraryImport
import com.osudroid.notifications.Notifications
import com.osudroid.resources.Res
import com.osudroid.settings.DataFolder
import com.osudroid.settings.OsuSettings
import com.osudroid.utils.formatFileSize
import com.reco1l.verktex.Logger
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.dialog.MessageDialog
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.IOException

/**
 * What the player is asked and told as the game's data changes of folder ([DataFolder]), on the hosts that have one
 * ([OsuGameHost.dataFolder]): from the settings' checkbox ([change]) and as the game starts ([checkOnStart]).
 */
object SharedStorage {

    private const val TAG = "SharedStorage"

    /**
     * Moves the data to the shared storage ([toShared]) or back, once the player confirms, and restarts the game.
     *
     * @param onUnchanged Called when it isn't done, on the update thread.
     */
    fun change(folder: DataFolder, toShared: Boolean, onUnchanged: () -> Unit) {
        ask(
            title = Res.string.opt_shared_storage_title,
            message = if (toShared) Res.string.shared_storage_enable_message else Res.string.shared_storage_disable_message,
            onDismissed = onUnchanged,
            Res.string.shared_storage_move to {
                OsuGame.scope.launch {
                    if (!OsuGameHost.current.requestStorageAccess()) {
                        withContext(UpdateDispatcher) {
                            Toasts.showLong(Res.string.shared_storage_no_access)
                            onUnchanged()
                        }
                        return@launch
                    }

                    val hasData = toShared && folder.hasSharedData()
                    withContext(UpdateDispatcher) {
                        if (hasData) askWhichData(folder, onUnchanged) else move(folder, onUnchanged)
                    }
                }
            }
        )
    }

    // Both folders have data, and only one of them is kept.
    private fun askWhichData(folder: DataFolder, onUnchanged: () -> Unit) = ask(
        title = Res.string.shared_storage_found_title,
        message = Res.string.shared_storage_conflict_message,
        onDismissed = onUnchanged,
        Res.string.shared_storage_use_found to { use(folder, onUnchanged) },
        Res.string.shared_storage_replace_found to { move(folder, onUnchanged) }
    )

    private fun use(folder: DataFolder, onFailed: () -> Unit) {
        try {
            folder.scheduleUse()
        } catch (e: IOException) {
            Logger.e(TAG, "Failed to use the shared folder", e)
            Toasts.showLong(Res.string.shared_storage_failed)
            onFailed()
            return
        }
        OsuGameHost.current.restart()
    }

    private fun move(folder: DataFolder, onUnchanged: () -> Unit) {
        var job: Job? = null

        // Nothing can be played nor changed meanwhile.
        val dialog = MessageDialog().apply {
            staticBackdrop = true
            title = Res.string.shared_storage_moving_title
            text = Res.string.shared_storage_moving.format(0)
            addButton {
                text = Res.string.shared_storage_cancel
                onActionUp = { job?.cancel() }
            }
        }
        dialog.show()

        // No import nor deletion of files runs while they're copied, nor until the game restarts.
        job = LibraryImport.runExclusively {
            val missingSpace = folder.findMissingSpace()
            if (missingSpace != null) {
                withContext(UpdateDispatcher) { Toasts.showLong(Res.string.shared_storage_no_space.format(formatFileSize(missingSpace))) }
                return@runExclusively
            }

            try {
                var shown = 0
                folder.copyLibrary { progress ->
                    val percentage = (progress * 100).toInt()
                    if (percentage != shown) {
                        shown = percentage
                        OsuGame.scope.launch(UpdateDispatcher) { dialog.text = Res.string.shared_storage_moving.format(percentage) }
                    }
                }
                folder.scheduleMove()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Logger.e(TAG, "Failed to copy the library", e)
                withContext(UpdateDispatcher) { Toasts.showLong(Res.string.shared_storage_failed) }
                return@runExclusively
            }

            OsuGameHost.current.restart()
        }

        // The game is gone by then if it succeeded.
        job.invokeOnCompletion {
            OsuGame.scope.launch(UpdateDispatcher) {
                dialog.hide()
                onUnchanged()
            }
        }
    }


    /**
     * Tells what's to tell of the data's folder once the menu shows: that it can't be used, that the data couldn't be
     * moved, or, on the first run, that there's one of an installation before this one.
     *
     * @param onReady Called unless the game has to restart, on the update thread.
     */
    fun checkOnStart(onReady: () -> Unit) {
        val folder = OsuGameHost.current.dataFolder

        if (folder == null) {
            onReady()
            return
        }

        OsuGame.scope.launch {
            folder.deleteLeftovers()

            if (folder.hasMoveFailed) {
                Notifications.post(Res.string.opt_shared_storage_title, Res.string.shared_storage_failed, isError = true)
            }

            val isFound = !folder.isShared && !Settings[OsuSettings.SetupGuideShown] && folder.isSharedFolderPresent()

            withContext(UpdateDispatcher) {
                when {
                    folder.isUnavailable -> askForAccess(folder, onReady)
                    isFound -> offerFound(folder, onReady)
                    else -> onReady()
                }
            }
        }
    }

    // The game runs without its data: it can't be left like this, or what's played would be kept apart.
    private fun askForAccess(folder: DataFolder, onReady: () -> Unit) {
        MessageDialog().apply {
            staticBackdrop = true
            title = Res.string.opt_shared_storage_title
            text = Res.string.shared_storage_unavailable_message

            addButton {
                text = Res.string.shared_storage_allow
                variant = Button.Variant.Solid
                onActionUp = {
                    OsuGame.scope.launch {
                        if (OsuGameHost.current.requestStorageAccess()) {
                            OsuGameHost.current.restart()
                        }
                    }
                }
            }
            addButton {
                text = Res.string.shared_storage_use_private
                onActionUp = {
                    try {
                        folder.giveUpShared()
                        hide()
                        onReady()
                    } catch (e: IOException) {
                        Logger.e(TAG, "Failed to go back to the private folder", e)
                        Toasts.showLong(Res.string.shared_storage_failed)
                    }
                }
            }
        }.show()
    }

    private fun offerFound(folder: DataFolder, onReady: () -> Unit) = ask(
        title = Res.string.shared_storage_found_title,
        message = Res.string.shared_storage_found_message,
        onDismissed = onReady,
        Res.string.shared_storage_use_found to {
            OsuGame.scope.launch {
                // Its files are only seen with access.
                val hasAccess = OsuGameHost.current.requestStorageAccess()
                val hasData = hasAccess && folder.hasSharedData()

                withContext(UpdateDispatcher) {
                    if (hasData) {
                        use(folder, onReady)
                    } else {
                        Toasts.showLong(if (hasAccess) Res.string.shared_storage_nothing_found else Res.string.shared_storage_no_access)
                        onReady()
                    }
                }
            }
        }
    )


    // A dialog with a button for each of the choices and another that dismisses it, as its backdrop does.
    private fun ask(title: CharSequence, message: CharSequence, onDismissed: () -> Unit, vararg choices: Pair<CharSequence, () -> Unit>) {
        var isChosen = false

        object : MessageDialog() {
            override fun onHide() {
                super.onHide()
                if (!isChosen) {
                    onDismissed()
                }
            }
        }.apply {
            this.title = title
            text = message

            choices.forEachIndexed { i, (label, action) ->
                addButton {
                    text = label
                    if (i == 0) {
                        variant = Button.Variant.Solid
                    }
                    onActionUp = {
                        isChosen = true
                        hide()
                        action()
                    }
                }
            }
            addButton {
                text = Res.string.shared_storage_cancel
                onActionUp = { hide() }
            }
        }.show()
    }
}
