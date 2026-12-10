package com.osudroid.online

import com.osudroid.settings.GameFolders
import com.osudroid.skinning.CachedTextures
import com.reco1l.verktex.Platform
import okio.Path.Companion.toPath

/**
 * Downloads the images of players' profiles into the cache, where [CachedTextures] finds them by their address.
 */
object ProfileAssets {

    /**
     * Downloads the image at [url] unless the cache has it, or again when the server has a newer one with
     * [refresh]. Returns whether its texture can be shown.
     */
    suspend fun load(url: String?, refresh: Boolean = false): Boolean {
        if (url.isNullOrBlank()) {
            return false
        }

        if (!refresh && CachedTextures.store[CachedTextures.keyOf(url)] != null) {
            return true
        }

        val file = GameFolders.cachePath.toPath() / CachedTextures.keyOf(url)
        OnlineFileOperator.downloadFile(url, file.toString(), checkModificationDate = refresh)

        return Platform.fileSystem.exists(file) && CachedTextures[url] != null
    }
}
