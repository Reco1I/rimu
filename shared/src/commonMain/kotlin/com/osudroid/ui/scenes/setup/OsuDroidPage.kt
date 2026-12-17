package com.osudroid.ui.scenes.setup

import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.UpdateDispatcher
import com.osudroid.library.OsuDroidImport
import com.reco1l.verktex.Logger
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Importing osu!droid's beatmaps and skins, shown when its folder is on the device, or when that can't be told
 * without access to the storage (Android 10 and older). Its files are copied, never moved: osu!droid keeps them.
 *
 * The game only asks for access to the storage here, when the player chooses to: without it the page offers to
 * allow it, then counts what the folder has to import.
 */
class OsuDroidPage : SetupPage() {

    override val title = "osu!droid"

    private val statusText: Text
    private val button: TextButton

    // Whether the import was started from this page, which then doesn't offer it again.
    private var hasImported = false

    private var job: Job? = null


    init {
        heading(
            if (OsuGameHost.current.canSeeSharedFolders) "osu!droid's folder was found"
            else "Do you play osu!droid?"
        )
        paragraph(
            "rimu! can bring the beatmaps and skins you have in osu!droid into its own library. They're copied: " +
                "osu!droid keeps its files, scores and settings as they are."
        )

        statusText = subheading("")
        button = actionButton("", FAIcon.FileImport) { onAction() }

        paragraph("You can import them later too, from the settings (Library > Import from osu!droid).")
    }


    override fun onShown() = update()

    override fun onDetached() {
        job?.cancel()
        super.onDetached()
    }

    private fun onAction() {
        if (OsuGameHost.current.hasStorageAccess) {
            hasImported = true
            OsuDroidImport.importAll()
            update()
            return
        }

        button.isEnabled = false

        job?.cancel()
        job = OsuGame.scope.launch {
            OsuGameHost.current.requestStorageAccess()
            withContext(UpdateDispatcher) { update() }
        }
    }

    // Shows whether access is needed, or what the folder has to import.
    private fun update() {
        job?.cancel()

        if (hasImported) {
            statusText.text = "Importing in the background: its progress is in the notifications."
            button.isEnabled = false
            return
        }

        if (!OsuGameHost.current.hasStorageAccess) {
            statusText.text = "To read osu!droid's folder, rimu! needs access to your storage. It's only used to " +
                "import from osu!droid and to export your settings."
            button.text = "Allow storage access"
            button.leadingIcon = faSolidIcon(FAIcon.FolderOpen)
            button.isEnabled = true
            return
        }

        statusText.text = "Looking into osu!droid's folder..."
        button.text = "Import beatmaps and skins"
        button.leadingIcon = faSolidIcon(FAIcon.FileImport)
        button.isEnabled = false

        job = OsuGame.scope.launch {
            val pending = try {
                OsuDroidImport.findPending()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.e("SetupGuide", "Failed to look into osu!droid's folder", e)
                null
            }

            withContext(UpdateDispatcher) {
                val sets = pending?.count { !it.isSkin } ?: 0
                val skins = pending?.count { it.isSkin } ?: 0

                statusText.text = when {
                    pending == null -> "osu!droid's folder couldn't be read."
                    pending.isEmpty() -> "There's nothing new to import: your library already has everything in osu!droid's folder."
                    else -> "Found ${plural(sets, "beatmap set")} and ${plural(skins, "skin")} to import."
                }
                button.isEnabled = !pending.isNullOrEmpty()
            }
        }
    }

    private fun plural(count: Int, noun: String) = if (count == 1) "1 $noun" else "$count ${noun}s"
}
