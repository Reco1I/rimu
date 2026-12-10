package com.osudroid.ui.scenes.settings

import com.osudroid.replay.ReplayImporter
import com.osudroid.resources.Res
import com.reco1l.verktex.Logger
import com.reco1l.verktex.FileFilter
import com.reco1l.verktex.Platform
import com.osudroid.replay.Replay
import com.osudroid.library.LibraryImport
import com.osudroid.notifications.Notifications
import okio.Path
import com.osudroid.OsuGame
import kotlinx.coroutines.launch

// rimu!'s replays and osu!droid's.
private val REPLAY_FILES = FileFilter(extensions = listOf(Replay.FILE_EXTENSION, Replay.LEGACY_FILE_EXTENSION).map { it.removePrefix(".") })

// Beatmap set and skin archives, with the types they're shared as where the picker filters by type.
internal val ARCHIVE_FILES = FileFilter(
    extensions = listOf("osz", "osk"),
    mimeTypes = listOf("application/x-osu-beatmap-archive", "application/x-osu-skin-archive", "application/zip", "application/octet-stream")
)

/**
 * Asks the user for replay files and imports them.
 */
fun pickAndImportReplays() {
    Platform.pickFiles(REPLAY_FILES) { files -> OsuGame.scope.launch { importReplays(files) } }
}

/**
 * Asks the user for beatmap set and skin archives and imports them.
 */
fun pickAndImportArchives() {
    Platform.pickFiles(ARCHIVE_FILES) { files -> LibraryImport.importFiles(files, deleteAfter = true) }
}

// Called in a coroutine with copies of the picked files, deleted once imported.
private suspend fun importReplays(files: List<Path>) {
    val progress = Notifications.startTask(Res.string.replay_import_title, Res.string.replay_import_result.format(0, files.size), isIndeterminate = false)
    var importedCount = 0

    for ((i, file) in files.withIndex()) {
        try {
            ReplayImporter.import(file)
            importedCount++
        } catch (e: Exception) {
            Logger.e("ReplayImport", "Failed to import the replay $file", e)
            Notifications.post(Res.string.replay_import_title, Res.string.replay_import_error.format("#${i + 1}", e.message ?: "Unknown error"), isError = true)
        } finally {
            Platform.fileSystem.delete(file, mustExist = false)
        }

        progress.text = Res.string.replay_import_result.format(importedCount, files.size)
        progress.progress = (i + 1f) / files.size
    }

    progress.complete(Res.string.replay_import_result.format(importedCount, files.size))
}
