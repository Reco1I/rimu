package com.osudroid

import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.settings.Settings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sends reports of the game's crashes to its developers, on the hosts that can
 * ([OsuGameHost.canReportCrashes]) and only while the player accepts it ([OsuSettings.SendCrashReports],
 * asked in the setup guide and off until then).
 *
 * The host catches and sends the crashes. This follows the setting and tells the host what the game was
 * doing, which goes with each report: the graphics and audio backends in use and the scene shown.
 */
object CrashReports {

    // The scene is looked at this often, as native crashes can't ask for it once they happen.
    private const val SCENE_INTERVAL = 1000L

    private var sceneJob: Job? = null


    /**
     * Applies the setting, now and as it changes. Called once as the game starts, with the settings loaded.
     */
    fun start() {
        if (!OsuGameHost.current.canReportCrashes) {
            return
        }

        apply(Settings[OsuSettings.SendCrashReports])
        Settings.observe(OsuSettings.SendCrashReports) { apply(Settings[OsuSettings.SendCrashReports]) }
    }


    private fun apply(isEnabled: Boolean) {
        val host = OsuGameHost.current
        host.setCrashReporting(isEnabled)

        sceneJob?.cancel()
        sceneJob = null

        if (!isEnabled) {
            return
        }

        host.setCrashContext("graphics_backend", Verktex.graphics.backend?.displayName ?: "Unknown")
        host.setCrashContext("audio_backend", Verktex.audio.backend.displayName)

        sceneJob = OsuGame.scope.launch {
            var lastScene: String? = null

            while (true) {
                val scene = withContext(UpdateDispatcher) { Verktex.scene::class.simpleName } ?: "Unknown"

                if (scene != lastScene) {
                    lastScene = scene
                    host.setCrashContext("scene", scene)
                }
                delay(SCENE_INTERVAL)
            }
        }
    }
}
