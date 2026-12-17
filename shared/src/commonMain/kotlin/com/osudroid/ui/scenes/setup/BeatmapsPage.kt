package com.osudroid.ui.scenes.setup

import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.UpdateDispatcher
import com.osudroid.beatmaplisting.BeatmapListing
import com.osudroid.library.LibraryManager
import com.osudroid.library.OsuDroidImport
import com.osudroid.ui.scenes.settings.pickAndImportArchives
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.text.Text
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Getting beatmaps: importing osu!droid's (when its folder has some that weren't), importing archives
 * the player picks, or downloading from the beatmap listing. The size of the library follows the
 * imports as they end.
 *
 * @param offersOsuDroidImport Whether the page offers osu!droid's beatmaps and skins, which it doesn't
 * when the guide has an [OsuDroidPage] for them.
 */
class BeatmapsPage(private val offersOsuDroidImport: Boolean = true) : SetupPage() {

    override val title = "Get beatmaps"

    private val libraryText: Text
    private val osuDroidButton: TextButton

    // The size the library text shows, -1 before it shows one.
    private var shownSize = -1

    private var pendingJob: Job? = null


    init {
        heading("Get some beatmaps")
        paragraph(
            "rimu! doesn't come with beatmaps. Bring the ones you have, or download new ones from a " +
                "beatmap mirror."
        )

        libraryText = subheading("")

        osuDroidButton = actionButton("Import from osu!droid", FAIcon.FolderOpen) {
            OsuDroidImport.importAll()
            osuDroidButton.isVisible = false
        }
        osuDroidButton.isVisible = false

        actionButton("Import beatmap and skin files (.osz, .osk)", FAIcon.FileImport) {
            pickAndImportArchives()
        }.isVisible = Platform.canPickFiles

        actionButton("Download beatmaps", FAIcon.Download) { BeatmapListing.show() }

        paragraph("Imports and downloads go on in the background: their progress is in the notifications.")
    }


    override fun onShown() {
        updateLibrarySize()

        // Without access to the storage osu!droid's folder can't be read, and its import asks for it.
        if (!offersOsuDroidImport || !OsuGameHost.current.hasStorageAccess) {
            return
        }

        // Whether osu!droid's folder has anything rimu! didn't import, which the button then counts.
        pendingJob?.cancel()
        pendingJob = OsuGame.scope.launch {
            val pending = try {
                OsuDroidImport.findPending()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.e("SetupGuide", "Failed to look into osu!droid's folder", e)
                emptyList()
            }

            withContext(UpdateDispatcher) {
                osuDroidButton.isVisible = pending.isNotEmpty()
                val sets = pending.count { !it.isSkin }
                val skins = pending.count { it.isSkin }
                osuDroidButton.text = "Import from osu!droid (${plural(sets, "beatmap set")}, ${plural(skins, "skin")})"
            }
        }
    }

    override fun onDetached() {
        pendingJob?.cancel()
        super.onDetached()
    }

    // The library grows as imports end, in the background.
    override fun onUpdate(clock: FrameClock) {
        updateLibrarySize()
        super.onUpdate(clock)
    }

    private fun plural(count: Int, noun: String) = if (count == 1) "1 $noun" else "$count ${noun}s"

    private fun updateLibrarySize() {
        val size = LibraryManager.getSizeOfBeatmaps()

        if (size != shownSize) {
            shownSize = size
            libraryText.text = when (size) {
                0 -> "Your library is empty."
                1 -> "Your library has 1 beatmap set."
                else -> "Your library has $size beatmap sets."
            }
        }
    }
}
