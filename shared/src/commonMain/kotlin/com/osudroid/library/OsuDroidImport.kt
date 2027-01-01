package com.osudroid.library

import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.data.DatabaseManager
import com.osudroid.data.OsuDroidImportRecord
import com.osudroid.library.store.ImportSource
import com.osudroid.library.store.LibraryFiles
import com.osudroid.library.store.StoreImporter
import com.osudroid.notifications.Notification
import com.osudroid.notifications.Notifications
import com.osudroid.resources.Res
import com.osudroid.settings.GameFolders
import com.osudroid.skinning.SkinElements
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.localization.formatString
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * Imports the beatmap sets and skins of osu!droid's folder ([GameFolders.osuDroidBeatmapPath],
 * [GameFolders.osuDroidSkinPath], and the archives of [GameFolders.osuDroidPath]) into rimu!'s library, only
 * when the player asks to: as the game starts, a notification tells when there's something to
 * import ([notifyIfPending]), and the settings import it at any time ([importAll]). On Android it's read with
 * access to the shared storage, which [importAll] asks for ([OsuGameHost.requestStorageAccess]).
 *
 * osu!droid's files are copied (through the import's filter), never moved nor deleted: osu!droid
 * keeps its library. Each folder or archive imported is remembered with when it was last modified,
 * so it's only offered again once it changes.
 *
 * The copies take space: when they may not fit ([RESERVED_SPACE] is always left free) nothing is imported until the
 * player asks for what fits. What doesn't fit isn't remembered as imported, so it's offered again.
 */
object OsuDroidImport {

    private const val TAG = "OsuDroidImport"

    /**
     * The name of the skin made of the files at the root of osu!droid's skins folder, which
     * osu!droid uses as its own skin.
     */
    const val ROOT_SKIN_NAME = "osu!droid"

    /**
     * Why osu!droid's folder can't be imported without access to the storage.
     */
    const val STORAGE_ACCESS_NEEDED = "rimu! needs access to the storage to read osu!droid's folder."

    /**
     * The free space an import leaves, in bytes: the game's database and the system need some too.
     */
    const val RESERVED_SPACE = 512L * 1024 * 1024

    // The free space where the library is kept, in bytes, null if it can't be told. Tests give their own.
    internal var freeSpace: () -> Long? = ::libraryFreeSpace

    internal fun libraryFreeSpace(): Long? = Platform.getFreeSpace(LibraryFiles.store.root)

    /**
     * A beatmap set or skin of osu!droid's folder: a folder or an archive at [path].
     */
    data class Item(val path: Path, val isSkin: Boolean, val lastModified: Long, val isRootSkin: Boolean = false)


    /**
     * Whether osu!droid's folder is on the device, which can be told without access to the storage where
     * [OsuGameHost.canSeeSharedFolders].
     */
    fun isFolderPresent(): Boolean = try {
        Platform.fileSystem.metadataOrNull(GameFolders.osuDroidPath.toPath())?.isDirectory == true
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        false
    }

    /**
     * What osu!droid's folder has that wasn't imported, or has changed since. Without access to the storage
     * ([OsuGameHost.hasStorageAccess]) its files can't be read, and there's nothing.
     */
    suspend fun findPending(): List<Item> {
        val imported = DatabaseManager.storedFilesTable.getOsuDroidImports().associate { it.path to it.lastModified }
        return findItems().filter { imported[it.path.toString()] != it.lastModified }
    }

    /**
     * Tells, in a notification, how many beatmap sets and skins osu!droid's folder has to import,
     * if any, with a button that imports them.
     */
    suspend fun notifyIfPending() {
        // Access isn't asked for as the game starts: the settings or the setup guide import, asking for it.
        if (!OsuGameHost.current.hasStorageAccess) {
            return
        }

        val pending = try {
            findPending()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.e(TAG, "Failed to look into osu!droid's folder", e)
            return
        }

        if (pending.isEmpty()) {
            return
        }

        var notification: Notification? = null
        notification = Notifications.post(
            title = Res.string.notification_osudroid_title,
            text = Res.string.notification_osudroid_found.format(pending.count { !it.isSkin }, pending.count { it.isSkin }),
            action = Res.string.notification_osudroid_import,
            onAction = {
                notification?.dismiss()
                importAll()
            }
        )
    }

    /**
     * Imports what osu!droid's folder has that wasn't imported, once no refresh or import runs,
     * telling its progress in a notification. Asks for access to the storage first, without which it
     * tells it can't.
     *
     * @param onlyWhatFits Whether to import what fits when there isn't enough free space for everything, otherwise
     * nothing is imported then, and a notification offers to.
     */
    fun importAll(onlyWhatFits: Boolean = false): Job = OsuGame.scope.launch {
        if (!OsuGameHost.current.requestStorageAccess()) {
            Notifications.post(Res.string.notification_osudroid_title, STORAGE_ACCESS_NEEDED, isError = true)
            return@launch
        }

        importPending(onlyWhatFits).join()
    }

    private fun importPending(onlyWhatFits: Boolean): Job = LibraryImport.runExclusively {
        val pending = findPending()
        val title = Res.string.notification_osudroid_title

        if (pending.isEmpty()) {
            Notifications.post(title, Res.string.notification_osudroid_nothing)
            return@runExclusively
        }

        val task = Notifications.startTask(title, Res.string.notification_osudroid_measuring)
        val skipped = AtomicInt(0)

        // Each beatmap set can be played as soon as it's imported, without waiting for the rest.
        val names = try {
            val sizes = pending.associateWith { sizeOf(it) }

            if (!onlyWhatFits && !fits(sizes.values.sum())) {
                notifyNoSpace(sizes.values.sum())
                return@runExclusively
            }

            task.isIndeterminate = false
            LibraryImport.importEach(pending, onProgress = { done ->
                task.text = Res.string.notification_osudroid_importing.format(done, pending.size)
                task.progress = done.toFloat() / pending.size
            }) { item ->
                // Checked for each: other applications use the space too while it runs.
                if (!fits(sizes.getValue(item))) {
                    skipped.incrementAndFetch()
                    return@importEach null
                }

                val name = try {
                    import(item)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Errors too: one that runs out of memory would close the game, at each import.
                    Logger.e(TAG, "Failed to import ${item.path}", e)

                    // It may be the space that ran out, not the item that's wrong.
                    if (!fits(0)) {
                        skipped.incrementAndFetch()
                        return@importEach null
                    }
                    null
                }

                // Remembered even when it couldn't be imported, it'd fail again until it changes.
                DatabaseManager.storedFilesTable.insertOsuDroidImport(OsuDroidImportRecord(item.path.toString(), item.lastModified))
                name
            }
        } finally {
            task.dismiss()
        }

        val (skins, sets) = pending.zip(names).filter { (_, name) -> name != null }.partition { (item, _) -> item.isSkin }

        LibraryImport.onImported(sets.mapNotNull { it.second }, skins.mapNotNull { it.second })

        if (skipped.load() > 0) {
            // What was copied of those that failed takes space.
            StoreImporter.cleanup()
            Notifications.post(title, Res.string.notification_osudroid_skipped.format(skipped.load()), isError = true)
        }
    }

    // Whether size bytes can be copied leaving the reserved space, or it can't be told.
    private fun fits(size: Long): Boolean {
        val free = freeSpace() ?: return true
        return free - RESERVED_SPACE >= size
    }

    private fun notifyNoSpace(size: Long) {
        var notification: Notification? = null
        notification = Notifications.post(
            title = Res.string.notification_osudroid_title,
            text = Res.string.notification_osudroid_no_space.format(formatSize(size + RESERVED_SPACE), formatSize(freeSpace() ?: 0L)),
            isError = true,
            action = Res.string.notification_osudroid_import_fitting,
            onAction = {
                notification?.dismiss()
                importAll(onlyWhatFits = true)
            }
        )
    }

    private fun formatSize(bytes: Long): String {
        val mebibytes = bytes / (1024.0 * 1024.0)
        return if (mebibytes < 1024) formatString("%.0f MB", mebibytes) else formatString("%.1f GB", mebibytes / 1024)
    }

    // The most importing the item can take, 0 if it can't be read, which the import then tells.
    private fun sizeOf(item: Item): Long = try {
        sourceOf(item).size
    } catch (e: IOException) {
        Logger.e(TAG, "Failed to measure ${item.path}", e)
        0L
    }

    // Imports an item, returning its name in the library, null if it couldn't be.
    private suspend fun import(item: Item): String? {
        val path = item.path
        val source = sourceOf(item)
        val name = if (isArchive(path)) path.name.substringBeforeLast('.') else path.name

        return when {
            item.isRootSkin -> StoreImporter.importSkin(source, ROOT_SKIN_NAME)
            item.isSkin -> StoreImporter.importSkin(source, name)
            else -> StoreImporter.importBeatmapSet(source, LibraryImport.beatmapSetName(name))
        }
    }

    private fun sourceOf(item: Item) = when {
        item.isRootSkin -> ImportSource.folder(item.path, recursive = false)
        isArchive(item.path) -> ImportSource.zip(item.path)
        else -> ImportSource.folder(item.path)
    }

    private fun isArchive(path: Path) = Platform.fileSystem.metadataOrNull(path)?.isRegularFile == true

    // Every beatmap set and skin of osu!droid's folder.
    private fun findItems(): List<Item> {
        val fileSystem = Platform.fileSystem
        val items = ArrayList<Item>()

        fun add(path: Path, isSkin: Boolean, isRootSkin: Boolean = false) {
            val modified = fileSystem.metadataOrNull(path)?.lastModifiedAtMillis ?: 0L
            items += Item(path, isSkin, modified, isRootSkin)
        }

        fun folders(folder: Path) = (fileSystem.listOrNull(folder) ?: emptyList()).filter {
            !it.name.startsWith(".") && fileSystem.metadataOrNull(it)?.isDirectory == true
        }

        val songs = GameFolders.osuDroidBeatmapPath.toPath()
        val skins = GameFolders.osuDroidSkinPath.toPath()
        val core = GameFolders.osuDroidPath.toPath()

        folders(songs).forEach { add(it, isSkin = false) }
        (LibraryImport.findArchives(songs, "osz") + LibraryImport.findArchives(core, "osz")).forEach { add(it, isSkin = false) }

        folders(skins).forEach { add(it, isSkin = true) }
        LibraryImport.findArchives(skins, "osk").forEach { add(it, isSkin = true) }

        // osu!droid's own skin, the files at the root of its skins folder.
        val hasRootSkin = (fileSystem.listOrNull(skins) ?: emptyList()).any {
            fileSystem.metadataOrNull(it)?.isRegularFile == true && !it.name.endsWith(".osk", ignoreCase = true) && SkinElements.isSkinFile(it.name)
        }
        if (hasRootSkin) {
            add(skins, isSkin = true, isRootSkin = true)
        }

        return items
    }
}
