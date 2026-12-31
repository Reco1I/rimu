package com.osudroid

import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.settings.Settings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sends reports of the game's crashes to its developers, on the hosts that can
 * ([OsuGameHost.canReportCrashes]), unless the player turns it off ([OsuSettings.SendCrashReports], also
 * shown in the setup guide).
 *
 * The host catches and sends the crashes. This follows the setting and tells the host what the game was
 * doing, which goes with each report: the graphics and audio backends in use and the scene shown.
 *
 * It runs before the engine starts and after it's disposed, so it must not schedule anything on it.
 */
object CrashReports {

    // The scene is looked at this often, as native crashes can't ask for it once they happen.
    private const val SCENE_INTERVAL = 1000L

    private var sceneJob: Job? = null
    private var settingObserver: ((Boolean) -> Unit)? = null


    /**
     * Applies the setting, now and as it changes. Called as the game starts, with the settings loaded and before the
     * engine starts, again if the host is made again (Android's activity).
     *
     * @param host Gives the host in use, never kept: it may be an activity.
     */
    fun start(host: () -> OsuGameHost = { OsuGameHost.current }) {
        stop()

        if (!host().canReportCrashes) {
            return
        }

        apply(Settings[OsuSettings.SendCrashReports], host)
        settingObserver = Settings.observe(OsuSettings.SendCrashReports) { apply(it, host) }
    }

    /**
     * Stops following the setting and the scene. The host goes on reporting as it was.
     */
    internal fun stop() {
        settingObserver?.let { Settings.removeObserver(OsuSettings.SendCrashReports, it) }
        settingObserver = null

        sceneJob?.cancel()
        sceneJob = null
    }


    private fun apply(isEnabled: Boolean, host: () -> OsuGameHost) {
        host().setCrashReporting(isEnabled)

        sceneJob?.cancel()
        sceneJob = null

        if (!isEnabled) {
            return
        }

        if (Verktex.isInitialized) {
            host().setCrashContext("graphics_backend", Verktex.graphics.backend?.displayName ?: "Unknown")
            host().setCrashContext("audio_backend", Verktex.audio.backend.displayName)
        }

        sceneJob = OsuGame.scope.launch {
            var lastScene: String? = null

            while (true) {
                // Read under the tree lock, not on the update thread: scheduling throws while the engine isn't started.
                val scene = Verktex.withTreeLock { Verktex.scene::class.simpleName } ?: "Unknown"

                if (scene != lastScene) {
                    lastScene = scene
                    host().setCrashContext("scene", scene)
                }
                delay(SCENE_INTERVAL)
            }
        }
    }
}
