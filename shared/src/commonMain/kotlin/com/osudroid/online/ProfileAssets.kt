package com.osudroid.online

import com.osudroid.downloadTo
import com.osudroid.httpClient
import com.osudroid.settings.GameFolders
import com.osudroid.skinning.CachedTextures
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.toHttpDate
import io.ktor.util.date.GMTDate
import kotlin.coroutines.cancellation.CancellationException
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
        val lastModified = Platform.fileSystem.metadataOrNull(file)?.let { it.lastModifiedAtMillis ?: 0L }

        if (lastModified == null || refresh) {
            try {
                httpClient.downloadTo(url, file, configure = {
                    // A 304 keeps the file there.
                    if (lastModified != null) {
                        header(HttpHeaders.IfModifiedSince, GMTDate(lastModified).toHttpDate())
                    }
                })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("ProfileAssets", "Couldn't download $url", e)
            }
        }

        return Platform.fileSystem.exists(file) && CachedTextures[url] != null
    }
}
