package com.osudroid.storyboard

import com.osudroid.data.BeatmapInfo
import com.osudroid.library.store.LibraryFiles
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.texture.Textures
import com.reco1l.verktex.audio.Sample
import com.reco1l.verktex.audio.Sounds
import com.osudroid.skinning.SkinTextures
import com.osudroid.skinning.skinTexture
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import okio.Path.Companion.toPath

/**
 * Reads the storyboard of a beatmap and loads its textures.
 */
object StoryboardLoader {

    private const val TAG = "StoryboardLoader"

    /**
     * The name of the texture and sound stores storyboards' files are kept in.
     */
    const val STORE = "storyboard"

    private val IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".png")

    /**
     * Reads the storyboard of [beatmap], from its `.osu` file and its set's `.osb`, as osu!lazer: the first `.osb`
     * among the set's files. Null when it neither draws nor plays anything, or it can't be read.
     */
    fun load(beatmap: BeatmapInfo, scope: CoroutineScope? = null): Storyboard? {
        val beatmapText = readText(beatmap.path)
        val sharedText = findStoryboardFile(beatmap)?.let(::readText)

        if (beatmapText == null && sharedText == null) {
            return null
        }

        scope?.ensureActive()

        val storyboard = StoryboardParser.parse(beatmapText, sharedText, scope)
        return storyboard.takeIf { it.hasDrawable || it.hasSamples }
    }

    // The path of the set's .osb, null without one.
    private fun findStoryboardFile(beatmap: BeatmapInfo): String? {
        val directory = beatmap.setDirectory

        // A folder, as the UI test browsers' sets.
        if (directory.toPath().isAbsolute) {
            val folder = directory.toPath()
            if (!Platform.fileSystem.exists(folder)) {
                return null
            }
            return Platform.fileSystem.list(folder).sortedBy { it.name }.firstOrNull { it.name.endsWith(".osb", ignoreCase = true) }?.toString()
        }

        return LibraryFiles.beatmapSetFiles(directory).entries
            .sortedBy { it.key }
            .firstOrNull { it.key.endsWith(".osb", ignoreCase = true) }
            ?.value
    }

    private fun readText(path: String?): String? {
        if (path.isNullOrEmpty()) {
            return null
        }
        return try {
            val file = path.toPath()
            if (Platform.fileSystem.exists(file)) Platform.fileSystem.read(file) { readUtf8() } else null
        } catch (e: Exception) {
            Logger.e(TAG, "Couldn't read $path", e)
            null
        }
    }

    /**
     * The path of the storyboard's file [path] in [beatmap]'s set, guessing an image's extension when it has none,
     * as osu!lazer's `GetStoragePathFromStoryboardPath`. Null when the set doesn't have it.
     */
    fun resolveFile(beatmap: BeatmapInfo, path: String): String? {
        val candidates = if (path.substringAfterLast('/').substringAfterLast('\\').contains('.')) {
            listOf(path)
        } else {
            IMAGE_EXTENSIONS.map { path + it }
        }

        for (candidate in candidates) {
            val resolved = beatmap.setFilePath(candidate.replace('\\', '/')) ?: continue
            if (Platform.fileSystem.exists(resolved.toPath())) {
                return resolved
            }
        }
        return null
    }
}

/**
 * The textures and sounds of a [storyboard], loaded into the [StoryboardLoader.STORE] stores by their path, as the
 * storyboard names them whatever their case. A storyboard using the skin's sprites (`UseSkinSprites`) takes the skin's
 * texture of a name first.
 */
class StoryboardResources(private val storyboard: Storyboard, private val beatmap: BeatmapInfo) : StoryboardTextureLookup {

    // Looked up each time: the stores are forgotten as they're unloaded.
    private val textureStore
        get() = Textures.store(StoryboardLoader.STORE)

    private val soundStore
        get() = Sounds.store(StoryboardLoader.STORE)

    private val samples = HashMap<String, Sample>()
    private val samplesLock = SynchronizedObject()

    /**
     * Whether [load] ran to its end since the files were last unloaded.
     */
    @Volatile
    var isLoaded = false
        private set

    /**
     * Loads the textures of the sprites drawn and of their frames, and the samples, those already loaded kept.
     */
    fun load(scope: CoroutineScope? = null) {
        val images = LinkedHashSet<String>()
        val sounds = LinkedHashSet<String>()

        for (layer in storyboard.allLayers) {
            for (element in layer.elements) {
                when {
                    element is StoryboardSample -> sounds += element.path
                    !element.isDrawable -> Unit
                    element is StoryboardAnimation -> repeat(element.frameCount) { images += element.framePath(it) }
                    element is StoryboardSprite -> images += element.path
                }
            }
        }

        for (path in images) {
            scope?.ensureActive()

            val key = Storyboard.normalizePath(path)
            if (key in textureStore || (storyboard.useSkinSprites && skinTextureName(path) != null)) {
                continue
            }

            val file = StoryboardLoader.resolveFile(beatmap, path)
            if (file == null) {
                Logger.w(TAG, "The storyboard's image $path isn't in its beatmap set")
                continue
            }
            textureStore.load(key, file)
        }

        val soundStore = soundStore
        for (path in sounds) {
            scope?.ensureActive()

            val key = Storyboard.normalizePath(path)
            if (synchronized(samplesLock) { key in samples }) {
                continue
            }

            val file = StoryboardLoader.resolveFile(beatmap, path) ?: continue
            val resource = soundStore.loadSampleResource(key, file) ?: continue
            synchronized(samplesLock) { samples[key] = Sample(resource) }
        }

        isLoaded = true
    }

    override fun texture(path: String): TextureReference? {
        if (storyboard.useSkinSprites) {
            skinTextureName(path)?.let { return skinTexture(it) }
        }

        val key = Storyboard.normalizePath(path)
        return textureStore[key]
    }

    /**
     * The sample of the storyboard's file [path], null when it couldn't be loaded.
     */
    fun sample(path: String): Sample? = synchronized(samplesLock) { samples[Storyboard.normalizePath(path)] }

    // The name of the skin's texture for [path], its name without extension, null when the skin has none.
    private fun skinTextureName(path: String): String? {
        val name = Storyboard.normalizePath(path).substringBeforeLast('.')
        return name.takeIf { SkinTextures[it] != null }
    }

    /**
     * Unloads every storyboard's texture and sound, as the play is left.
     */
    fun unload() {
        isLoaded = false
        synchronized(samplesLock) { samples.clear() }
        Textures.remove(StoryboardLoader.STORE)
        Sounds.remove(StoryboardLoader.STORE)
    }

    private companion object {
        const val TAG = "StoryboardResources"
    }
}

/**
 * Gives the texture of a storyboard's file by its path, as the storyboard names it, null when it has none.
 */
fun interface StoryboardTextureLookup {
    fun texture(path: String): TextureReference?
}
