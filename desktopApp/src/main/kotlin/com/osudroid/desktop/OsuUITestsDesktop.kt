package com.osudroid.desktop

import com.osudroid.settings.OsuSettings
import com.osudroid.OsuGameHost
import com.osudroid.ui.test.OsuGameplayUITests
import com.osudroid.ui.test.OsuSceneUITests
import com.osudroid.ui.test.OsuUITests
import com.osudroid.ui.test.TestGameContext
import com.reco1l.verktex.desktop.testing.UITestApplication
import com.reco1l.verktex.testing.SimulatedSafeArea
import com.reco1l.verktex.testing.VerktexUITests
import java.io.File
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking

/**
 * The UI test browser of rimu! on desktop, the counterpart of Android's `OsuUITestActivity`:
 *
 * ```
 * ./gradlew :desktopApp:runUITests --args="--test 'osu!/Hit circles' --screenshot build/test.png --delay 3"
 * ```
 *
 * `--backend` opens it with a graphics backend, e.g. `Vulkan`, and `--safe-area` simulates a phone's
 * safe area (a `SimulatedSafeArea`, e.g. `CutoutLeft`), and `--run` runs the test's steps in sequence once
 * it's shown, printing their log.
 */
class OsuUITestsDesktop(
    initialTest: String?,
    screenshot: File?,
    screenshotDelay: Double,
    backend: String? = null,
    safeArea: SimulatedSafeArea? = null,
    runsSteps: Boolean = false,
) : UITestApplication(initialTest, screenshot, screenshotDelay = screenshotDelay, backend = backend, safeArea = safeArea, runsSteps = runsSteps), OsuGameHost {

    override val platformApplication = DESKTOP_APPLICATION

    override fun onEngineInitialized() {
        OsuSettings.load()

        // Before any suite is created, the components under test reach the game through it.
        // Before the suites are created, which read the database it seeds.
        runBlocking { TestGameContext.install() }
    }

    override fun createSuites() = listOf(VerktexUITests, OsuUITests, OsuSceneUITests, OsuGameplayUITests)
}

fun main(args: Array<String>) {
    var test: String? = null
    var screenshot: File? = null
    var delay = UITestApplication.SCREENSHOT_DELAY_SECONDS
    var backend: String? = null
    var safeArea: SimulatedSafeArea? = null
    var runsSteps = false

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--test" -> test = args.getOrNull(++i)
            "--screenshot" -> screenshot = args.getOrNull(++i)?.let(::File)
            "--delay" -> delay = args.getOrNull(++i)?.toDoubleOrNull() ?: delay
            "--backend" -> backend = args.getOrNull(++i)
            "--safe-area" -> safeArea = UITestApplication.parseSafeArea(args.getOrNull(++i))
            "--run" -> runsSteps = true
            else -> {
                System.err.println("Unknown argument: ${args[i]}. Usage: [--test <suite/test>] [--screenshot <file.png> [--delay <seconds>]] [--backend <name>] [--safe-area <name>] [--run]")
                exitProcess(2)
            }
        }
        i++
    }

    OsuUITestsDesktop(test, screenshot, delay, backend, safeArea, runsSteps).run()
}
