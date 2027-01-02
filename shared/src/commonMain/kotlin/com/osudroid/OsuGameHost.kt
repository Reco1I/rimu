package com.osudroid

import com.osudroid.settings.DataFolder
import com.reco1l.verktex.GameHost
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.ui.ITextInput
import okio.Path

/**
 * What the game needs from the host it runs in, beyond the engine's [com.reco1l.verktex.Platform].
 * Each feature defaults to what a host without it does: the game hides what opens it, or does
 * without it.
 *
 * The game's hosts implement it (Android's `AndroidOsuGameHost`, desktop's `OsuDesktop`, the UI test
 * browsers), and the game reaches it through [current].
 */
interface OsuGameHost : GameHost {

    /**
     * Called once the game has started and shows the main menu, for what the host does then, such as
     * playing a file the game was opened with.
     */
    fun onGameStarted() = Unit


    /**
     * Whether the file of the game wasn't modified. Hosts that can't tell return true.
     */
    fun verifyFileIntegrity(): Boolean = true


    /**
     * Whether the game can read and write the device's shared storage, where osu!droid's folder and the downloads
     * folder are. Hosts without such a permission return true.
     */
    val hasStorageAccess: Boolean
        get() = true

    /**
     * Whether the game can tell whether a folder of the shared storage exists without [hasStorageAccess], and so
     * whether osu!droid's folder is there before asking for access.
     */
    val canSeeSharedFolders: Boolean
        get() = true

    /**
     * Asks the player for access to the shared storage, unless the game has it, returning whether it has it then.
     * The game doesn't ask as it starts, only when something needs it (importing from osu!droid, exporting the
     * settings to the downloads folder).
     */
    suspend fun requestStorageAccess(): Boolean = hasStorageAccess


    /**
     * Where the game's data is kept, on hosts whose player can choose it, null on the others. Changing it takes
     * [restart].
     */
    val dataFolder: DataFolder?
        get() = null


    /**
     * Whether [restart] can restart the game.
     */
    val canRestart: Boolean
        get() = false


    /**
     * Closes the game and starts it again, e.g. for a setting the engine only reads when it starts. Saves the settings
     * first. Hosts that can't do nothing, see [canRestart].
     */
    fun restart() = Unit


    /**
     * Whether [installUpdate] can install a newer release of the game over this one.
     */
    val canInstallUpdates: Boolean
        get() = false

    /**
     * Opens the system's installer with the release of the game downloaded to [file]. Hosts that can't do nothing, see
     * [canInstallUpdates].
     */
    fun installUpdate(file: Path) = Unit


    /**
     * Whether the host can report the game's crashes to its developers, see [CrashReports].
     */
    val canReportCrashes: Boolean
        get() = false

    /**
     * Sends the reports of the game's crashes from now on, or stops sending them and deletes those that weren't
     * sent. Hosts that can't do nothing, see [canReportCrashes].
     */
    fun setCrashReporting(isEnabled: Boolean) = Unit

    /**
     * Sets [key] to [value] in the reports of the crashes from now on. Hosts that can't report them do nothing, see
     * [canReportCrashes].
     */
    fun setCrashContext(key: String, value: String) = Unit


    companion object {

        /**
         * The host of the game, or one without any feature when there's none, e.g. in unit tests.
         */
        val current: OsuGameHost
            get() = (if (Verktex.isInitialized) Verktex.host as? OsuGameHost else null) ?: None
    }

    // A host without any feature, for code running without one.
    private object None : OsuGameHost {
        override fun onEngineInitialized() = Unit
        override fun onEngineStarted() = Unit
        override fun attachTextInput(textInput: ITextInput) = Unit
        override fun detachTextInput() = Unit
    }
}
