package com.osudroid.ui.scenes.setup

import com.osudroid.OsuGame
import com.osudroid.UpdateDispatcher
import com.osudroid.library.OsuDroidImport
import com.reco1l.verktex.Logger
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.text.Text
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Importing osu!droid's beatmaps and skins, shown when osu!droid is installed on the device
 * ([com.osudroid.OsuGameHost.isOsuDroidInstalled]). Its files are copied, never moved: osu!droid keeps them.
 */
class OsuDroidPage : SetupPage() {

    override val title = "osu!droid"

    private val statusText: Text
    private val importButton: TextButton

    // Whether the import was started from this page, which then doesn't offer it again.
    private var hasImported = false

    private var pendingJob: Job? = null


    init {
        heading("osu!droid is installed")
        paragraph(
            "rimu! can bring the beatmaps and skins you have in osu!droid into its own library. They're copied: " +
                "osu!droid keeps its files, scores and settings as they are."
        )

        statusText = subheading("Looking into osu!droid's folder...")

        importButton = actionButton("Import beatmaps and skins", FAIcon.FileImport) {
            hasImported = true
            OsuDroidImport.importAll()
            showImporting()
        }
        importButton.isEnabled = false

        paragraph("You can import them later too, from the settings (Library > Import from osu!droid).")
    }


    override fun onShown() {
        if (hasImported) {
            showImporting()
            return
        }

        pendingJob?.cancel()
        pendingJob = OsuGame.scope.launch {
            val pending = try {
                OsuDroidImport.findPending()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.e("SetupGuide", "Failed to look into osu!droid's folder", e)
                null
            }

            withContext(UpdateDispatcher) {
                if (hasImported) {
                    return@withContext
                }

                val sets = pending?.count { !it.isSkin } ?: 0
                val skins = pending?.count { it.isSkin } ?: 0

                statusText.text = when {
                    pending == null -> "osu!droid's folder couldn't be read."
                    pending.isEmpty() -> "There's nothing new to import: your library already has everything in osu!droid's folder."
                    else -> "Found ${plural(sets, "beatmap set")} and ${plural(skins, "skin")} to import."
                }
                importButton.isEnabled = !pending.isNullOrEmpty()
            }
        }
    }

    override fun onDetached() {
        pendingJob?.cancel()
        super.onDetached()
    }

    private fun showImporting() {
        statusText.text = "Importing in the background: its progress is in the notifications."
        importButton.isEnabled = false
    }

    private fun plural(count: Int, noun: String) = if (count == 1) "1 $noun" else "$count ${noun}s"
}
