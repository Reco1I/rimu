package com.osudroid.update

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A release of the game on GitHub, made by the Release workflow (`.github/workflows/release.yml`).
 */
@Serializable
class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    /** Its page, with its notes and its files. */
    @SerialName("html_url") val pageUrl: String,
    val assets: List<Asset> = emptyList(),
) {

    /**
     * The version released, null when its tag doesn't name one.
     */
    val version: GameVersion?
        get() = GameVersion.parse(tag)

    /**
     * The APK of the game, null if it was released without it.
     */
    val apk: Asset?
        get() = assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }


    /**
     * A file of a release.
     */
    @Serializable
    class Asset(
        val name: String,
        @SerialName("browser_download_url") val url: String,
        /** The hash of the file after its algorithm, `sha256:…`. */
        val digest: String? = null,
    ) {

        /**
         * The SHA-256 of the file, in lowercase hexadecimal digits, null when GitHub doesn't tell it.
         */
        val sha256: String?
            get() = digest?.takeIf { it.startsWith("sha256:") }?.substringAfter(':')?.lowercase()
    }


    companion object {

        private const val LATEST_URL = "https://api.github.com/repos/Reco1I/rimu/releases/latest"

        private const val TIMEOUT = 15_000L

        /**
         * Asks GitHub for the latest release, which is never a draft nor a pre-release.
         */
        suspend fun latest(client: HttpClient): GitHubRelease = client.get(LATEST_URL) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            timeout { requestTimeoutMillis = TIMEOUT }
        }.body()
    }
}
