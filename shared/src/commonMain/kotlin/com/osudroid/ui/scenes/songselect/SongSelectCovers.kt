package com.osudroid.ui.scenes.songselect

import com.osudroid.OsuGame
import com.osudroid.UpdateDispatcher
import com.osudroid.library.store.FileStore
import com.osudroid.settings.GameFolders
import com.osudroid.settings.OsuSettings
import com.osudroid.utils.MD5Calculator
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.texture.TextureStore
import com.reco1l.verktex.texture.Textures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path
import okio.Path.Companion.toPath
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

/**
 * The backgrounds the panels of song select show, as osu!lazer's carousel does: small thumbnails of the beatmaps'
 * backgrounds, made once and cached on disk (`covers/` in the cache folder, as players' avatars are), loaded in their own
 * [store] while panels show them and a few more ([MAX_UNUSED]) are kept for the panels scrolled back to.
 *
 * Covers are keyed by the background's path: the file store's are content-addressed, so a key never goes stale and sets
 * sharing a background share a cover. Everything but the decoding happens on the update thread.
 */
object SongSelectCovers {

    private const val TAG = "SongSelectCovers"

    /**
     * The size the thumbnails are scaled down to fit, in pixels.
     */
    private const val COVER_WIDTH = 480
    private const val COVER_HEIGHT = 270

    private const val JPEG_QUALITY = 80

    /**
     * How many covers no panel shows are kept loaded.
     */
    private const val MAX_UNUSED = 40

    // Decoding is bounded, so a fast scroll can't take every core from the update and draw threads.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val decodeDispatcher = Dispatchers.Default.limitedParallelism(2)


    /**
     * The store of the covers, keyed by the background's path.
     */
    val store: TextureStore
        get() = Textures.store("covers")

    /**
     * Whether the panels show covers: the setting is on, and the safe background setting doesn't hide backgrounds.
     */
    val isEnabled: Boolean
        get() = Settings[OsuSettings.SongSelectCovers] && !Settings[OsuSettings.SafeBeatmapBackground]


    private class Entry {
        var references = 0
        var job: Job? = null
        val waiting = mutableListOf<(TextureReference?) -> Unit>()
    }

    private val entries = HashMap<String, Entry>()

    /**
     * The carrousels attached, whose panels [refresh] shows the covers of again.
     */
    internal val carrousels = mutableSetOf<BeatmapCarrousel>()

    // The backgrounds that couldn't be loaded, not tried again until the covers are cleared.
    private val failed = HashSet<String>()

    // The loaded covers no panel shows, the least recently shown first.
    private val unused = LinkedHashSet<String>()


    /**
     * Shows the cover of the background at [path]: [onLoaded] is called with it on the update thread once it's loaded, or
     * with null if it couldn't be. Returns it when it's already loaded, without calling [onLoaded]. Each call is followed
     * by one to [release] once the cover isn't shown anymore.
     */
    fun acquire(path: String, onLoaded: (TextureReference?) -> Unit): TextureReference? {
        val entry = entries.getOrPut(path) { Entry() }
        entry.references++
        unused.remove(path)

        store[path]?.let { return it }

        if (path in failed) {
            return null
        }

        entry.waiting += onLoaded
        if (entry.job == null) {
            entry.job = load(path, entry)
        }
        return null
    }

    /**
     * Stops showing the cover of the background at [path]. One no panel waits for anymore isn't loaded, and one loaded is
     * kept a while, see [MAX_UNUSED].
     */
    fun release(path: String, onLoaded: (TextureReference?) -> Unit) {
        val entry = entries[path] ?: return
        entry.waiting -= onLoaded

        if (--entry.references > 0) {
            return
        }

        if (entry.job != null) {
            entry.job?.cancel()
            entries.remove(path)
            return
        }

        if (path in store) {
            unused += path
            trimTo(MAX_UNUSED)
        } else {
            entries.remove(path)
        }
    }

    /**
     * Unloads every cover no panel shows, e.g. as a play starts.
     */
    fun trim() = trimTo(0)

    /**
     * Unloads every cover, after the panels released them. The thumbnails stay on disk.
     */
    fun clear() {
        entries.values.forEach { it.job?.cancel() }
        entries.clear()
        unused.clear()
        failed.clear()
        store.unloadAll()
    }


    /**
     * Unloads every cover and has the panels shown show theirs again, after the settings of the covers changed.
     */
    fun refresh() {
        val panels = carrousels.flatMap { it.boundComponents.values }
        panels.forEach { it.releaseCover() }
        clear()
        panels.forEach { it.refreshCover() }
    }


    private fun trimTo(count: Int) {
        val iterator = unused.iterator()

        while (unused.size > count && iterator.hasNext()) {
            val path = iterator.next()
            iterator.remove()
            entries.remove(path)
            store.unload(path)
        }
    }

    private fun load(path: String, entry: Entry): Job = OsuGame.scope.launch(decodeDispatcher) {
        val source = try {
            decode(path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(TAG, "Couldn't load the cover of $path", e)
            null
        }
        ensureActive()

        withContext(UpdateDispatcher) {
            // Released and acquired again meanwhile: the new entry loads it.
            if (entries[path] !== entry) {
                return@withContext
            }
            entry.job = null

            val texture = source?.let { store.load(path, it) }
            val waiting = entry.waiting.toList()
            entry.waiting.clear()

            if (texture == null) {
                // Nothing to keep: the panels waiting for it show none, and release it later.
                failed += path
                waiting.forEach { it(null) }
                return@withContext
            }
            waiting.forEach { it(texture) }
        }
    }

    // The thumbnail, made from the background if it isn't cached.
    private fun decode(path: String): Texture.Source? {
        val provider = Platform.provider
        val thumbnail = thumbnailPath(path)

        if (Platform.fileSystem.exists(thumbnail)) {
            provider.createTextureSource(thumbnail.toString(), true)?.let { return it }

            // Not a JPEG anymore (an interrupted write): made again.
            Platform.fileSystem.delete(thumbnail, mustExist = false)
        }

        val source = provider.createTextureSource(path, true, COVER_WIDTH, COVER_HEIGHT) ?: return null

        // Written to a temporary file of its own first, so an interrupted write never leaves half a thumbnail, nor do a
        // cancelled job and the one that replaced it write into the same file.
        Platform.fileSystem.createDirectories(folder)
        val temporary = folder / "${thumbnail.name}.${Random.nextLong().toULong()}.tmp"
        if (provider.writeImage(source, temporary.toString(), JPEG_QUALITY)) {
            Platform.fileSystem.atomicMove(temporary, thumbnail)
        }
        return source
    }


    /**
     * The folder of the thumbnails, in the cache folder.
     */
    val folder: Path
        get() = GameFolders.cachePath.toPath() / "covers"

    /**
     * The thumbnail of the background at [path]: named by the file store's hash of the background, or by the MD5 of its
     * path for one outside it (the UI test browsers' sets).
     */
    private fun thumbnailPath(path: String): Path {
        val name = path.toPath().name
        return folder / ((if (FileStore.isHash(name)) name else MD5Calculator.getStringMD5(path)) + ".jpg")
    }

    /**
     * Deletes the thumbnails of the backgrounds no beatmap set has anymore, those whose hash [isUsed] doesn't know. The
     * thumbnails of backgrounds outside the file store are kept.
     */
    fun cleanup(isUsed: (hash: String) -> Boolean) {
        val files = Platform.fileSystem.listOrNull(folder) ?: return

        for (file in files) {
            // Leftovers of interrupted writes go too.
            if (file.name.endsWith(".tmp")) {
                Platform.fileSystem.delete(file, mustExist = false)
                continue
            }
            val hash = file.name.removeSuffix(".jpg")

            if (FileStore.isHash(hash) && !isUsed(hash)) {
                try {
                    Platform.fileSystem.delete(file)
                } catch (e: Exception) {
                    Logger.e(TAG, "Couldn't delete $file", e)
                }
            }
        }
    }
}
