package com.osudroid

import com.osudroid.online.auth.SessionKey
import com.reco1l.verktex.GameHost
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.ui.ITextInput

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
     * The device, as the online login reports it.
     */
    val deviceInfo: DeviceInfo
        get() = DeviceInfo(Platform.target.name, Platform.target.name, 0)


    /**
     * Whether [createAttestedSessionKey] may succeed.
     */
    val canAttestSessionKeys: Boolean
        get() = false


    /**
     * Makes a session key in the device's secure hardware, attested with the server's [challenge] (see
     * [SessionKey.attestationChainPem]). Hosts that can't throw, and the login falls back to a key in memory with the
     * exception's message as the reason.
     */
    suspend fun createAttestedSessionKey(challenge: ByteArray): SessionKey =
        throw UnsupportedOperationException("Key attestation isn't available on ${Platform.target.name}")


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
     * Whether [restart] can restart the game.
     */
    val canRestart: Boolean
        get() = false


    /**
     * Closes the game and starts it again, e.g. for a setting the engine only reads when it starts. Saves the settings
     * first. Hosts that can't do nothing, see [canRestart].
     */
    fun restart() = Unit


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

/**
 * A device's [manufacturer], [model] and Android version ([sdk], `0` elsewhere).
 */
class DeviceInfo(val manufacturer: String, val model: String, val sdk: Int)
