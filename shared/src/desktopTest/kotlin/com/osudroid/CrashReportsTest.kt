package com.osudroid

import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.Platform
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.ITextInput
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The engine never starts here, as while the game does: crash reports are the first thing it sets up.
 */
class CrashReportsTest {

    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private val onUncaughtException = Platform.onUncaughtException

    @Before
    fun setUp() {
        Platform.onUncaughtException = { uncaught += it }
    }

    @After
    fun tearDown() {
        CrashReports.stop()
        Platform.onUncaughtException = onUncaughtException
        Settings.remove(OsuSettings.SendCrashReports)
    }


    @Test
    fun `the scene is reported before the engine starts`() {
        val host = FakeHost()
        CrashReports.start { host }

        val isReported = host.sceneReported.await(5, TimeUnit.SECONDS)

        assertEquals(emptyList<Throwable>(), uncaught)
        assertTrue(isReported)
        assertEquals(listOf(true), host.reporting)
    }

    @Test
    fun `reports follow the setting, once however many times the game starts`() {
        val host = FakeHost()
        CrashReports.start { host }
        CrashReports.start { host }
        host.reporting.clear()

        Settings[OsuSettings.SendCrashReports] = false
        assertEquals(listOf(false), host.reporting)

        Settings[OsuSettings.SendCrashReports] = true
        assertEquals(listOf(false, true), host.reporting)
    }

    @Test
    fun `a host that can't report is left alone`() {
        val host = FakeHost(canReportCrashes = false)
        CrashReports.start { host }
        Settings[OsuSettings.SendCrashReports] = false

        assertEquals(emptyList<Boolean>(), host.reporting)
    }


    private class FakeHost(override val canReportCrashes: Boolean = true) : OsuGameHost {

        val reporting = CopyOnWriteArrayList<Boolean>()
        val sceneReported = CountDownLatch(1)

        override fun setCrashReporting(isEnabled: Boolean) {
            reporting += isEnabled
        }

        override fun setCrashContext(key: String, value: String) {
            if (key == "scene") {
                sceneReported.countDown()
            }
        }

        override fun onEngineInitialized() = Unit
        override fun onEngineStarted() = Unit
        override fun attachTextInput(textInput: ITextInput) = Unit
        override fun detachTextInput() = Unit
    }
}
