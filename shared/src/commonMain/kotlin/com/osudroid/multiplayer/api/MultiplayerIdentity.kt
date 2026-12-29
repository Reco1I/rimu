package com.osudroid.multiplayer.api

import com.osudroid.OsuGame
import com.osudroid.settings.OsuSettings

/**
 * Who the player is to the multiplayer server: the online session's player, or a guest without one (made up
 * multiplayer, the UI tests).
 *
 * @param token The session's token, null for a guest.
 */
class MultiplayerIdentity private constructor(val userId: Long, val username: String, val token: String?) {

    companion object {

        /**
         * The player now.
         */
        val current: MultiplayerIdentity
            get() {
                val session = OsuGame.online.session.current ?: return MultiplayerIdentity(-1, OsuSettings.onlineUsername, null)
                return MultiplayerIdentity(session.profile.id, session.profile.username, session.token)
            }
    }
}
