package com.osudroid.storyboard

import com.osudroid.data.BeatmapInfo
import com.osudroid.library.store.LibraryFiles
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.texture.Textures
import com.reco1l.verktex.texture.storedTexture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import okio.Path.Companion.toPath

/**
 * Reads the storyboard of a beatmap and loads its textures.
 */
object StoryboardLoader {

    private const val TAG = "StoryboardLoader"

    /**
     * The name of the texture store storyboards' textures are kept in.
     */
    const val TEXTURE_STORE = "storyboard"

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
 * The textures of a [storyboard], loaded into the [StoryboardLoader.TEXTURE_STORE] store by their path, as the
 * storyboard names them whatever their case.
 */
class StoryboardTextures(private val storyboard: Storyboard, private val beatmap: BeatmapInfo) : StoryboardTextureLookup {

    // Looked up each time: the store is forgotten as it's unloaded.
    private val store
        get() = Textures.store(StoryboardLoader.TEXTURE_STORE)

    /**
     * Loads the textures of the sprites drawn and of their frames, those already loaded kept.
     */
    fun load(scope: CoroutineScope? = null) {
        val paths = LinkedHashSet<String>()

        for (layer in storyboard.allLayers) {
            for (element in layer.elements) {
                when {
                    !element.isDrawable -> Unit
                    element is StoryboardAnimation -> repeat(element.frameCount) { paths += element.framePath(it) }
                    element is StoryboardSprite -> paths += element.path
                }
            }
        }

        for (path in paths) {
            scope?.ensureActive()

            val key = Storyboard.normalizePath(path)
            if (key in store) {
                continue
            }

            val file = StoryboardLoader.resolveFile(beatmap, path)
            if (file == null) {
                Logger.w(TAG, "The storyboard's image $path isn't in its beatmap set")
                continue
            }
            store.load(key, file)
        }
    }

    override fun texture(path: String): TextureReference? {
        val key = Storyboard.normalizePath(path)
        return if (key in store) storedTexture(key, store) else null
    }

    /**
     * Unloads every storyboard's texture, as the play is left.
     */
    fun unload() = Textures.remove(StoryboardLoader.TEXTURE_STORE)

    private companion object {
        const val TAG = "StoryboardTextures"
    }
}

/**
 * Gives the texture of a storyboard's file by its path, as the storyboard names it, null when it has none.
 */
fun interface StoryboardTextureLookup {
    fun texture(path: String): TextureReference?
}
