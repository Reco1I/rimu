package com.osudroid.update

import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.downloadTo
import com.osudroid.httpClient
import com.osudroid.notifications.Notification
import com.osudroid.notifications.Notifications
import com.osudroid.resources.Res
import com.osudroid.settings.OsuSettings
import com.osudroid.utils.sha256Checksum
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.settings.Settings
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import okio.IOException
import okio.Path

/**
 * Tells the player, in a notification, when GitHub has a newer release of the game than the one running. Where the host
 * can install it ([OsuGameHost.canInstallUpdates]) the notification, or its button, downloads it and opens the installer
 * right away, elsewhere it opens the release's page.
 */
object GameUpdater {

    private const val TAG = "GameUpdater"

    // Held while it checks or downloads: one at a time.
    private val mutex = Mutex()

    // The notification of the update found, replaced when it's found again.
    @Volatile
    private var found: Notification? = null

    // Android shares this folder alone with the installer, see androidApp's update_paths.xml.
    private val folder: Path
        get() = Platform.storage.cacheDirectory / "updates"


    /**
     * Checks as the game starts, telling only of an update: not when there's none or the check fails. Only release
     * builds do, unless [OsuSettings.CheckForUpdates] is off.
     */
    fun checkOnStart() {
        launchExclusively {
            // What an earlier update left, installed or not.
            deleteDownloads()

            if (Platform.application.buildType != "release" || !Settings[OsuSettings.CheckForUpdates]) {
                return@launchExclusively
            }

            try {
                findUpdate()?.let(::notifyFound)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.w(TAG, "Failed to check for updates: ${e.message}")
            }
        }
    }

    /**
     * Checks because the player asked, telling the result whichever it is. Nothing happens while it already checks or
     * downloads an update.
     */
    fun check() {
        launchExclusively {
            val task = Notifications.startTask(Res.string.opt_category_updates, Res.string.update_info_checking)

            try {
                val release = findUpdate()

                if (release != null) {
                    task.dismiss()
                    notifyFound(release)
                } else {
                    task.complete(Res.string.update_info_latest)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.e(TAG, "Failed to check for updates", e)
                task.fail(Res.string.update_info_check_failed)
            }
        }
    }

    // The latest release if it's newer than the game, or than a development build without a version.
    private suspend fun findUpdate(): GitHubRelease? {
        val release = GitHubRelease.latest(httpClient)
        return release.takeIf { isUpdate(it, Platform.application.versionName) }
    }

    /**
     * Whether [release] is newer than the version named [current]. Every release is newer than a build whose version
     * isn't one, and a release whose tag isn't a version never is.
     */
    internal fun isUpdate(release: GitHubRelease, current: String): Boolean {
        val released = release.version ?: return false
        val running = GameVersion.parse(current) ?: return true
        return released > running
    }

    private fun notifyFound(release: GitHubRelease) {
        found?.dismiss()

        val apk = release.apk?.takeIf { OsuGameHost.current.canInstallUpdates }
        val update = { if (apk != null) download(release, apk) else Platform.openUrl(release.pageUrl) }

        found = Notifications.post(
            title = Res.string.opt_category_updates,
            text = "${Res.string.update_dialog_message}: rimu! ${release.version}",
            action = Res.string.update_dialog_button_update,
            onTap = update,
            onAction = update
        )
    }

    private fun download(release: GitHubRelease, apk: GitHubRelease.Asset) {
        launchExclusively { job ->
            found?.dismiss()
            found = null

            val task = Notifications.startTask(Res.string.opt_category_updates, Res.string.update_info_downloading.format(0))
            task.setAction(Res.string.beatmap_downloader_cancel) { job.cancel() }

            val file = folder / "rimu.apk"
            var shown = 0

            try {
                Platform.fileSystem.createDirectories(folder)

                httpClient.downloadTo(apk.url, file) { progress ->
                    val percentage = progress.percentage.toInt()
                    if (percentage > shown) {
                        shown = percentage
                        task.isIndeterminate = false
                        task.progress = percentage / 100f
                        task.text = Res.string.update_info_downloading.format(percentage)
                    }
                }

                val expected = apk.sha256
                if (expected != null && sha256Checksum(file.toString()) != expected) {
                    throw IOException("The checksum of ${apk.name} doesn't match the release's")
                }
            } catch (e: CancellationException) {
                task.fail(Res.string.update_info_download_canceled)
                notifyFound(release)
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, "Failed to download ${apk.url}", e)
                deleteDownloads()
                task.fail(Res.string.update_info_download_failed)
                // To try again.
                notifyFound(release)
                return@launchExclusively
            }

            // It can be tapped again if the installer is left without installing it.
            task.complete(Res.string.update_info_ready.format(release.version.toString()), onTap = { OsuGameHost.current.installUpdate(file) })

            // Never over a play.
            while (OsuGame.isPlaying) {
                delay(1.seconds)
            }
            OsuGameHost.current.installUpdate(file)
        }
    }

    private fun deleteDownloads() {
        try {
            Platform.fileSystem.deleteRecursively(folder, mustExist = false)
        } catch (e: IOException) {
            Logger.w(TAG, "Failed to delete $folder: ${e.message}")
        }
    }

    // Runs block, given its job, unless another one runs.
    private fun launchExclusively(block: suspend (Job) -> Unit) {
        if (!mutex.tryLock()) {
            return
        }

        lateinit var job: Job
        job = OsuGame.scope.launch(start = CoroutineStart.LAZY) { block(job) }
        // Also when it's cancelled before it starts.
        job.invokeOnCompletion { mutex.unlock() }
        job.start()
    }
}
