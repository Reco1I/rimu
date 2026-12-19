package com.osudroid.desktop

import com.osudroid.library.LibraryImport
import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.debug.QuickPlay
import com.reco1l.verktex.PlatformApplication
import com.reco1l.verktex.desktop.DesktopGameHost
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Properties
import kotlinx.coroutines.launch

/**
 * The game's window on desktop, which starts the game ([OsuGame.start]).
 *
 * @param screenshot When set, the frame shown [screenshotDelaySeconds] after starting is saved to this
 * PNG and the window closes, e.g. for smoke checks.
 * @param quickPlay When set, the beatmap it matches is played once the game has started, see
 * [QuickPlay], with autoplay unless [quickPlayAutoplay] is false, the replay seeked to each of [quickPlaySeeks] in
 * turn.
 */
class OsuDesktop(
    private val screenshot: File? = null,
    private val screenshotDelaySeconds: Double = 10.0,
    private val quickPlay: String? = null,
    private val quickPlayAutoplay: Boolean = true,
    private val quickPlaySeeks: List<Float> = emptyList(),
    private val quickPlaySeekInterval: Long = 0,
    private val quickPlayJump: Float = Float.NaN,
) : DesktopGameHost(title = "rimu!", applicationName = "rimu"), OsuGameHost {

    override val platformApplication = DESKTOP_APPLICATION

    override fun onEngineInitialized() = OsuGame.start()

    override fun onEngineStarted() {
        OsuGame.onEngineStarted()

        if (screenshot != null) {
            captureScreenshot(screenshot, screenshotDelaySeconds)
        }
    }

    /**
     * Whether the game asked to be started again once the window closed, see [restart].
     */
    var isRestartRequested = false
        private set

    override val canRestart: Boolean
        get() = true

    // The window closes and main() starts the game again once the engine stopped, so both don't run at once.
    override fun restart() {
        isRestartRequested = true
        close()
    }

    override fun onGameStarted() {
        // TEMPORARY: debug shortcut straight into gameplay.
        val query = quickPlay ?: return

        // The beatmap may be one the library refresh started with the game imports.
        OsuGame.scope.launch {
            LibraryImport.awaitIdle()
            QuickPlay.start(query, quickPlayAutoplay, quickPlaySeeks, quickPlaySeekInterval, quickPlayJump)
        }
    }
}

/**
 * Starts the game on desktop:
 *
 * ```
 * ./gradlew :desktopApp:run --args="--screenshot build/game.png --delay 10"
 * ./gradlew :desktopApp:run --args="--quickplay 'abracadabra normal' --no-autoplay"
 * ```
 *
 * `--screenshot` saves the frame shown `--delay` seconds (10 by default) after starting and exits.
 * `--quickplay` plays the beatmap that matches its words once the game has started, with autoplay
 * unless `--no-autoplay` is given, see [QuickPlay].
 */
/**
 * The game on desktop: its version and build type are the ones the build wrote in
 * `rimu-desktop.properties` (`-PdesktopVersion`, `-PdesktopBuildType`), a debug build without a
 * version of its own by default.
 */
internal val DESKTOP_APPLICATION: PlatformApplication = run {
    val properties = Properties()
    OsuDesktop::class.java.getResourceAsStream("/rimu-desktop.properties")?.use(properties::load)

    val buildType = properties.getProperty("buildType", "debug")
    PlatformApplication(
        versionName = properties.getProperty("versionName", "desktop"),
        buildType = buildType,
        isDebug = buildType == "debug",
    )
}

/**
 * Where a distribution (`./gradlew :desktopApp:distZip`) or a package (`:desktopApp:packageDesktop`)
 * has FFmpeg's libraries: `ffmpeg/` next to the folder of its jars, which Verktex is told through `verktex.ffmpeg.path` unless it was given already, as
 * `./gradlew :desktopApp:run` does.
 */
private fun locateBundledFFmpeg() {
    if (System.getProperty("verktex.ffmpeg.path") != null) {
        return
    }

    val jar = OsuDesktop::class.java.protectionDomain?.codeSource?.location ?: return
    val directory = File(jar.toURI()).parentFile?.parentFile?.resolve("ffmpeg") ?: return

    if (directory.isDirectory) {
        System.setProperty("verktex.ffmpeg.path", directory.absolutePath)
    }
}

/**
 * Starts the game again in a new process, with the same Java runtime, options and class path, and without this one's
 * arguments (a screenshot or a quick play are for one run).
 */
private fun relaunch() {
    val java = File(System.getProperty("java.home"), "bin/java").absolutePath
    val command = buildList {
        add(java)
        addAll(ManagementFactory.getRuntimeMXBean().inputArguments)
        add("-cp")
        add(System.getProperty("java.class.path"))
        add("com.osudroid.desktop.OsuDesktopKt")
    }

    try {
        ProcessBuilder(command).inheritIO().start()
    } catch (e: Exception) {
        System.err.println("Couldn't restart the game: ${e.message}")
    }
}

fun main(args: Array<String>) {
    locateBundledFFmpeg()

    var screenshot: File? = null
    var delay = 10.0
    var quickPlay: String? = null
    var quickPlayAutoplay = true
    var quickPlaySeeks = emptyList<Float>()
    var quickPlaySeekInterval = 0L
    var quickPlayJump = Float.NaN

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--screenshot" -> screenshot = args.getOrNull(++i)?.let(::File)
            "--delay" -> delay = args.getOrNull(++i)?.toDoubleOrNull() ?: delay
            "--quickplay" -> quickPlay = args.getOrNull(++i).orEmpty()
            "--no-autoplay" -> quickPlayAutoplay = false
            "--jump" -> quickPlayJump = args.getOrNull(++i)?.toFloatOrNull() ?: Float.NaN
            "--seek-interval" -> quickPlaySeekInterval = args.getOrNull(++i)?.toLongOrNull() ?: 0
            "--seek" -> quickPlaySeeks = args.getOrNull(++i).orEmpty().split(',').mapNotNull { it.trim().toFloatOrNull() }
            else -> {
                System.err.println(
                    "Unknown argument: ${args[i]}. Usage: [--screenshot <file.png>] [--delay <seconds>] " +
                        "[--quickplay <beatmap words>] [--no-autoplay] [--seek <seconds,…>] [--seek-interval <ms>] [--jump <seconds>]"
                )
                kotlin.system.exitProcess(2)
            }
        }
        i++
    }

    val game = OsuDesktop(screenshot, delay, quickPlay, quickPlayAutoplay, quickPlaySeeks, quickPlaySeekInterval, quickPlayJump)
    game.run()

    if (game.isRestartRequested) {
        relaunch()
    }

    // Idle connection pools would keep the process alive for a while.
    kotlin.system.exitProcess(0)
}
