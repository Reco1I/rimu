package com.osudroid.update

import com.osudroid.configureGameClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GameUpdaterTest {

    private fun release(tag: String) = GitHubRelease(tag, "https://a.b")

    private fun client(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        HttpClient(MockEngine { respond(body, status, headersOf(HttpHeaders.ContentType, "application/json; charset=utf-8")) }) { configureGameClient() }


    @Test
    fun `versions are compared by their numbers`() {
        assertTrue(GameUpdater.isUpdate(release("2026.1231.0"), "2026.1230.0"))
        assertTrue(GameUpdater.isUpdate(release("2027.101.0"), "2026.1231.0"))
        assertTrue(GameUpdater.isUpdate(release("2026.1001.0"), "2026.930.0"))
        assertTrue(GameUpdater.isUpdate(release("v2026.1231.1"), "2026.1231.0"))
    }

    @Test
    fun `the same version or an older one is no update`() {
        assertFalse(GameUpdater.isUpdate(release("2026.1231.0"), "2026.1231.0"))
        assertFalse(GameUpdater.isUpdate(release("v2026.1231"), "2026.1231.0"))
        assertFalse(GameUpdater.isUpdate(release("2026.1231.0"), "2027.101.0"))
    }

    @Test
    fun `names that are not versions`() {
        assertNull(GameVersion.parse("desktop"))
        assertNull(GameVersion.parse(""))
        assertNull(GameVersion.parse("2026.99999999999"))
        assertFalse(GameUpdater.isUpdate(release("nightly"), "2026.1231.0"))
        assertTrue(GameUpdater.isUpdate(release("2026.1231.0"), "desktop"))
    }

    @Test
    fun `the latest release is read from GitHub's answer`() = runBlocking {
        val release = GitHubRelease.latest(client("""{
            "tag_name": "2026.1231.0", "html_url": "https://github.com/page", "draft": false,
            "assets": [
                { "name": "rimu-2026.1231.0-linux-x86_64.AppImage", "browser_download_url": "https://github.com/appimage", "digest": null },
                { "name": "rimu-2026.1231.0-android.apk", "browser_download_url": "https://github.com/apk", "digest": "sha256:0499AB" }
            ]
        }"""))

        assertEquals("2026.1231.0", release.version.toString())
        assertEquals("https://github.com/page", release.pageUrl)
        assertEquals("https://github.com/apk", release.apk?.url)
        assertEquals("0499ab", release.apk?.sha256)
        assertNull(release.assets.first().sha256)
    }

    @Test
    fun `a failed request throws`() {
        assertThrows(ClientRequestException::class.java) {
            runBlocking { GitHubRelease.latest(client("{}", HttpStatusCode.Forbidden)) }
        }
    }
}
