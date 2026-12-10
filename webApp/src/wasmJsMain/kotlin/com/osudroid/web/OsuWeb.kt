package com.osudroid.web

import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.library.LibraryImport
import com.osudroid.replay.Replay
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.scenes.mainmenu.MainScene
import com.osudroid.ui.test.OsuGameplayUITests
import com.osudroid.ui.test.OsuSceneUITests
import com.osudroid.ui.test.OsuUITests
import com.osudroid.ui.test.TestGameContext
import com.reco1l.verktex.PlatformApplication
import com.reco1l.verktex.testing.VerktexUITests
import com.reco1l.verktex.web.WebGameHost
import com.reco1l.verktex.web.testing.WebUITestApplication
import okio.Path
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.osudroid.UpdateDispatcher

/**
 * The game in a browser, which starts the game ([OsuGame.start]), the counterpart of the desktop's
 * OsuDesktop.
 */
class OsuWeb : WebGameHost(), OsuGameHost {

    override val platformApplication = WEB_APPLICATION

    override fun onEngineInitialized() = OsuGame.start()

    override fun onEngineStarted() = OsuGame.onEngineStarted()

    // What's dropped on the page is opened as Android opens what the game was opened with: a replay
    // is watched, archives (beatmap sets, skins) are imported.
    override fun onFilesDropped(files: List<Path>) {
        val (replays, archives) = files.partition { Replay.isReplayFilename(it.name) }
        replays.firstOrNull()?.let { MainScene.watchReplay(it.toString()) }
        // Copies in the cache, which lives in memory.
        if (archives.isNotEmpty()) {
            LibraryImport.importFiles(archives, deleteAfter = true)
        }
    }
}

/**
 * The UI test browser of rimu! in a browser, every suite, Verktex's included, the counterpart of
 * the desktop's OsuUITestsDesktop. See WebUITestApplication for the page's parameters.
 */
class OsuUITestsWeb : WebUITestApplication(), OsuGameHost {

    override val platformApplication = WEB_APPLICATION

    override fun onEngineInitialized() {
        OsuSettings.load()
    }

    override fun onEngineStarted() {
        // The components under test reach the game through it, and the suites read the database it
        // seeds: they're created once it's installed, which a page can't wait for on its thread.
        OsuGame.scope.launch {
            TestGameContext.install()
            withContext(UpdateDispatcher) { super.onEngineStarted() }
        }
    }

    override fun createSuites() = listOf(VerktexUITests, OsuUITests, OsuSceneUITests, OsuGameplayUITests)
}

/**
 * The game on the web, a debug build for now.
 */
internal val WEB_APPLICATION = PlatformApplication(versionName = "web", buildType = "debug", isDebug = true)

/**
 * Starts the game, or the UI test browser when the page has the `uitests` parameter:
 *
 * ```
 * ./gradlew :webApp:wasmJsBrowserDevelopmentRun
 * ```
 *
 * then `http://localhost:8080/` for the game, `http://localhost:8080/?uitests&test=osu!/Hit circles`
 * for a UI test.
 */
fun main() {
    if (hasQueryParameter("uitests")) OsuUITestsWeb().run() else OsuWeb().run()
}

private fun hasQueryParameter(name: String): Boolean = js("new URLSearchParams(location.search).has(name)")
