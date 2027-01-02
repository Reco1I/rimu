package com.osudroid

import com.osudroid.mods.implementations.ModNightCore
import com.osudroid.mods.ModHashMap
import com.osudroid.mods.calculateRate
import com.osudroid.online.OnlineServices
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import com.osudroid.library.LibraryImport
import com.osudroid.audio.MusicService
import com.osudroid.multiplayer.MultiplayerClient
import kotlin.concurrent.Volatile
import com.osudroid.data.DatabaseManager
import com.osudroid.resources.Res
import com.osudroid.settings.GameFolders
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.Skins
import com.osudroid.library.store.LibraryFiles
import com.osudroid.skinning.Skin
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.scenes.SplashScene
import com.osudroid.ui.scenes.mainmenu.MainScene
import com.osudroid.ui.scenes.settings.SharedStorage
import com.osudroid.ui.scenes.setup.SetupGuide
import com.osudroid.update.GameUpdater
import com.reco1l.verktex.Logger
import com.reco1l.verktex.PerformanceStats
import com.osudroid.editor.EditorRecovery
import com.osudroid.ui.scenes.editor.EditorScene
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.audio.Sounds
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.settings.VerktexSettings
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.jvm.JvmStatic
import okio.IOException
import okio.Path.Companion.toPath
import com.osudroid.game.play.Player
import com.osudroid.game.play.PlayerLoader
import com.osudroid.library.LibraryManager

/**
 * The game: its startup and the services every scene shares.
 */
object OsuGame {

    private val PREVIOUS_LOADING_TIMEOUT = 5.seconds


    /**
     * The music of the game. Replaced by the UI test browser with one that plays nothing.
     */
    @JvmStatic
    var music = MusicService().apply { playlist = LibraryManager }
        set(value) {
            value.playlist = LibraryManager
            field = value
        }

    /**
     * Whether the game runs without its host, e.g. scenes shown in the UI test browser. Anything that
     * needs the host itself (opening other activities, finishing it, fragments) must be skipped then.
     * The host clears it once it's up.
     */
    @JvmStatic
    var isHeadless = true

    /**
     * The multiplayer client while the game is in multiplayer, from the lobby on, null otherwise.
     */
    @Volatile
    var multiplayer: MultiplayerClient? = null

    /**
     * The game's online features: the session on the server, score submission and leaderboards.
     */
    val online = OnlineServices()

    /**
     * The scope of the game's background work that belongs to no scene, which lives as long as the game:
     * imports, downloads, the difficulty calculation, score submissions. A failure in it is an uncaught
     * exception of the platform, and doesn't cancel the rest. Work a scene starts goes in a scope of the
     * scene, cancelled when it's left.
     */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e ->
        Platform.onUncaughtException(e)
    })

    /**
     * A scope for the work an owner (a scene, a play) starts and cancels when it ends: a child of [scope], with
     * its dispatcher and handling of failures, that can be cancelled on its own.
     */
    fun createScope() = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))


    /**
     * Whether the game is being played, or a play loads: what runs in the background waits for it to end.
     */
    val isPlaying: Boolean
        get() = Verktex.isInitialized && Verktex.scene.let { it is Player || it is PlayerLoader }

    /**
     * Plays [music] at the speed and pitch of [mods].
     */
    @JvmStatic
    fun applyModsToMusic(mods: ModHashMap) {
        music.speed = mods.values.calculateRate(Double.POSITIVE_INFINITY)
        music.setAdjustPitch(ModNightCore::class in mods)
    }

    /**
     * Starts the game, as each host does once the engine is initialized: loads the settings, shows the
     * splash while the database, the skin and the library (as the database has it) load in the
     * background, and then the main menu, telling the host with [OsuGameHost.onGameStarted].
     *
     * Archives aren't imported nor the beatmaps folder scanned before the menu: the library is
     * refreshed in the background once the menu's intro ended ([MainScene.onIntroFinished],
     * [LibraryImport.refresh]), its progress in the notifications.
     */
    // Completed once the engine started, see onEngineStarted.
    private var engineStarted = CompletableDeferred<Unit>()

    // The loading start launches, until the menu shows.
    private var loading: Job? = null

    /**
     * Called by each host once the engine started, after [start]: the game loads from then on, as its loading
     * schedules work on the engine's threads.
     */
    @JvmStatic
    fun onEngineStarted() {
        engineStarted.complete(Unit)
    }

    /**
     * Called by a host before it disposes of the engine, when the game may be started again in the same process
     * (Android's activity, recreated): what was still loading stops, as it would go on without the engine.
     */
    @JvmStatic
    fun onEngineStopping() {
        loading?.cancel()
    }

    @JvmStatic
    fun start() {
        val host = OsuGameHost.current

        OsuSettings.load()
        // First, so that what fails from here on is reported.
        CrashReports.start()
        createGameFolders()

        // Sound effects follow the sound volume setting.
        Sounds.sampleVolume = OsuSettings.soundVolume
        Settings.observe(OsuSettings.SoundVolume) { Sounds.sampleVolume = OsuSettings.soundVolume }

        // The menus are sized by the UI scale setting, from the splash on.
        Verktex.uiScale = OsuSettings.uiScale

        // Toasts and notifications tell, on touch platforms, that they can be swiped away.
        Toasts.swipeHint = Res.string.notifications_swipe_to_dismiss

        // Debug builds log the frames that stall, with what they spent their time on. Setting
        // PerformanceStats.slowComponentThreshold too logs the component that took long, at a cost on every frame.
        if (Platform.application.isDebug) {
            PerformanceStats.slowFrameThreshold = 50f
        }
        isHeadless = false

        val splashScene = SplashScene()
        Verktex.pushScene(splashScene)

        // The hosts start the game before the engine, which can't schedule anything until it started.
        val engineStarted = CompletableDeferred<Unit>()
        this.engineStarted = engineStarted

        val previousLoading = loading

        loading = scope.launch {
            engineStarted.await()

            // One cancelled as the engine was disposed only stops at its next suspension, which never comes if it
            // waits for a task the engine dropped.
            previousLoading?.let { withTimeoutOrNull(PREVIOUS_LOADING_TIMEOUT) { it.join() } }

            try {
                load(splashScene, host)
            } catch (e: Exception) {
                // Between two suspensions, a cancelled loading goes on without the engine, where anything can fail.
                if (isActive) {
                    throw e
                }
                Logger.w("OsuGame", "The loading stopped with the engine: $e")
            }
        }
    }

    // Loads the game while the splash shows, then shows the menu.
    private suspend fun load(splashScene: SplashScene, host: OsuGameHost) {
        DatabaseManager.open()
        // The skins and the files of the beatmap sets, which the skin and the library find
        // theirs in.
        Skins.load()
        LibraryFiles.load()
        init()

        // The "Show FPS" setting shows the engine's performance overlay.
        Settings[VerktexSettings.ShowPerformanceOverlay] = Settings[OsuSettings.ShowFps]

        // The resolution scale setting is stored as a percentage.
        Settings[VerktexSettings.ResolutionScale] = Settings[OsuSettings.ResolutionScale] / 100f

        // The difficulties are calculated after the refresh, which resets the outdated ones first.
        LibraryManager.loadFromDatabase()

        splashScene.playWelcomeAnimation()

        // The menu is prepared while the splash shows, so that its intro doesn't wait for it.
        // Every scene from the menu on is drawn over the selected beatmap's background, the
        // splash over black: installed dark, it loads its texture meanwhile.
        Verktex.withTreeLock {
            BeatmapBackground.install()
            BeatmapBackground.setBrightness(0f)
        }

        val menu = MainScene(playIntro = true)
        menu.prepareIntro()

        // What runs in the background waits for the intro, which it would make stutter.
        menu.onIntroFinished = {
            // Before the host's, so that a file the game was opened with is imported after it.
            LibraryImport.refresh()

            host.onGameStarted()

            GameUpdater.checkOnStart()

            // What the editor had as the game was closed, if anything.
            EditorRecovery.folder = Platform.storage.dataDirectory / "editor-recovery"
            EditorScene.offerRecovery()

            // On the first run, the setup guide shows over the menu, unless the data of an installation before
            // this one is used.
            SharedStorage.checkOnStart { SetupGuide.showIfFirstRun() }
        }

        delay(2500.milliseconds)

        // The splash can't be gone back to.
        Verktex.resetScenes(menu)

        FrameRateMonitor.start()
    }

    // The folder of the replays, in the data directory as the file store is.
    private fun createGameFolders() {
        try {
            Platform.fileSystem.createDirectories(GameFolders.scorePath.toPath())
        } catch (e: IOException) {
            Logger.e("OsuGame", "Failed to create ${GameFolders.scorePath}", e)
            Toasts.showLong(Res.string.message_error_createdir.format(GameFolders.scorePath))
        }
    }

    /**
     * Loads the skin. The host opens the database and finds the skins before.
     */
    suspend fun init() {
        Verktex.audio.enumerateDevices()
        Skin.load()
        music.stop()
    }
}
