package com.osudroid.multiplayer.api

import com.osudroid.OsuGame
import com.osudroid.online.SessionState
import com.osudroid.settings.OsuSettings

/**
 * Who the player is to the multiplayer server: the online session's player, or a guest without one (mock
 * multiplayer, the UI tests), whose requests aren't signed.
 */
class MultiplayerIdentity private constructor(
    val userId: Long,
    val sessionId: String,
    val username: String,
    private val session: SessionState.LoggedIn?,
) {

    /**
     * The signature of [payload] with the session's key, null for a guest.
     */
    suspend fun sign(payload: String): String? = session?.sign(payload)

    companion object {

        private fun of(session: SessionState.LoggedIn?) =
            if (session != null) MultiplayerIdentity(session.userId, session.sessionId, session.profile.username, session)
            else MultiplayerIdentity(-1, "", OsuSettings.onlineUsername, null)

        /**
         * The player now, to tell its own player in a room.
         */
        val current: MultiplayerIdentity
            get() = of(OsuGame.online.session.current)

        /**
         * The player to sign a request as, with a key renewed if it expired.
         */
        suspend fun authorized(): MultiplayerIdentity = of(OsuGame.online.session.authorized())
    }
}
