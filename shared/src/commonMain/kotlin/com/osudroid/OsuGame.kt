package com.osudroid

import kotlinx.coroutines.CompletableDeferred
import com.osudroid.game.FrameRateMonitor
import com.osudroid.library.LibraryImport
import com.osudroid.audio.MusicService
import com.osudroid.multiplayer.MultiplayerClient
import kotlin.concurrent.Volatile
import com.osudroid.data.DatabaseManager
import com.osudroid.mods.ModNightCore
import com.osudroid.resources.Res
import com.osudroid.settings.GameFolders
import com.osudroid.settings.OsuSettings
import com.osudroid.utils.ModHashMap
import com.osudroid.utils.async
import com.osudroid.utils.calculateRate
import com.osudroid.utils.delayed
import com.osudroid.skinning.SkinFolders
import com.osudroid.skinning.Skin
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.scenes.SplashScene
import com.osudroid.ui.scenes.mainmenu.MainScene
import com.reco1l.verktex.Logger
import com.reco1l.verktex.PerformanceStats
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.audio.Sounds
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.settings.VerktexSettings
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.jvm.JvmStatic
import okio.IOException
import okio.Path.Companion.toPath
import com.osudroid.library.LibraryManager
import com.osudroid.online.OnlineManager

/**
 * The game: its startup and the services every scene shares.
 */
object OsuGame {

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

    /**
     * Called by each host once the engine started, after [start]: the game loads from then on, as its loading
     * schedules work on the engine's threads.
     */
    @JvmStatic
    fun onEngineStarted() {
        engineStarted.complete(Unit)
    }

    @JvmStatic
    fun start() {
        val host = OsuGameHost.current

        OsuSettings.load()
        createGameFolders()

        // Sound effects follow the sound volume setting.
        Sounds.sampleVolume = OsuSettings.soundVolume
        Settings.observe(OsuSettings.SoundVolume) { Sounds.sampleVolume = OsuSettings.soundVolume }

        // Debug builds log the frames that stall, with what they spent their time on. Setting
        // PerformanceStats.slowComponentThreshold too logs the component that took long, at a cost on every frame.
        if (Platform.application.isDebug) {
            PerformanceStats.slowFrameThreshold = 50f
        }
        OnlineManager.getInstance().init()
        isHeadless = false

        val splashScene = SplashScene()
        Verktex.pushScene(splashScene)

        // The hosts start the game before the engine, which can't schedule anything until it started.
        val engineStarted = CompletableDeferred<Unit>()
        this.engineStarted = engineStarted

        async {
            engineStarted.await()
            DatabaseManager.open()
            init()

            // The "Show FPS" setting shows the engine's performance overlay.
            Settings[VerktexSettings.ShowPerformanceOverlay] = Settings[OsuSettings.ShowFps]

            // The resolution scale setting is stored as a percentage.
            Settings[VerktexSettings.ResolutionScale] = Settings[OsuSettings.ResolutionScale] / 100f

            SkinFolders.load()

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
            }

            delayed(2500) {
                // The splash can't be gone back to.
                Verktex.resetScenes(menu)

                Platform.forceMaxRefreshRate = Settings[OsuSettings.ForceMaxRefreshRate]

                FrameRateMonitor.start()
            }
        }
    }

    // The beatmaps folder, the default one when the one chosen can't be created, and the skins one.
    private fun createGameFolders() {
        val fileSystem = Platform.fileSystem

        fun create(path: String) = try {
            fileSystem.createDirectories(path.toPath())
            true
        } catch (e: IOException) {
            Logger.e("OsuGame", "Failed to create $path", e)
            false
        }

        val beatmapsExisted = fileSystem.exists(GameFolders.beatmapPath.toPath())

        if (!create(GameFolders.beatmapPath)) {
            GameFolders.beatmapPath = GameFolders.corePath + "Songs/"

            if (!create(GameFolders.beatmapPath)) {
                Toasts.showLong(Res.string.message_error_createdir.format(GameFolders.beatmapPath))
            }
        }

        // Keeps the game's files out of the gallery and the music players on Android.
        if (!beatmapsExisted) {
            try {
                fileSystem.write(GameFolders.corePath.toPath() / ".nomedia") {}
            } catch (e: IOException) {
                Logger.e("OsuGame", "Failed to create the .nomedia file", e)
            }
        }

        create(SkinFolders.topPath)
    }

    /**
     * Loads the skin. The host opens the database before.
     */
    @JvmStatic
    fun init() {
        Verktex.audio.enumerateDevices()
        Skin.load(SkinFolders.path)
        music.stop()
    }
}
