package com.osudroid.online

import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.exceptions.OnlineException
import com.osudroid.online.api.exceptions.RequestRefusedException
import com.osudroid.online.api.exceptions.UnauthorizedException
import com.osudroid.online.api.model.OnlineProfile
import com.reco1l.verktex.Logger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the online session is.
 */
sealed interface SessionState {

    data object LoggedOut : SessionState

    data object LoggingIn : SessionState

    /**
     * Logged in as [profile], its requests made with [token].
     */
    class LoggedIn(val profile: OnlineProfile, val token: String) : SessionState

    class Failed(val error: OnlineException) : SessionState
}

/**
 * The player's session on the server: a login with their password gives a token, which is what the game keeps to
 * [resume] the session later. The server ends it when it isn't used for long, and [request] logs the player out then.
 */
class OnlineSession(private val api: () -> OnlineApi) {

    private val _state = MutableStateFlow<SessionState>(SessionState.LoggedOut)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /**
     * The session, when logged in.
     */
    val current: SessionState.LoggedIn? get() = _state.value as? SessionState.LoggedIn

    /**
     * The profile, when logged in.
     */
    val profile: OnlineProfile? get() = current?.profile

    /**
     * Logs in as [username], replacing the session.
     */
    suspend fun login(username: String, password: String) = start {
        val response = api().login(username.trim(), password)
        SessionState.LoggedIn(response.user, response.token)
    }

    /**
     * Continues the session of [token].
     */
    suspend fun resume(token: String) = start { SessionState.LoggedIn(api().profile(token), token) }

    private suspend fun start(login: suspend () -> SessionState.LoggedIn): SessionState {
        _state.value = SessionState.LoggingIn
        val state = try {
            login()
        } catch (e: OnlineException) {
            Logger.w("OnlineSession", "Login failed: ${e.message}")
            SessionState.Failed(e)
        }
        _state.value = state
        return state
    }

    /**
     * Makes a request with the session's token, refused without one. The session is over once the server says so.
     *
     * @throws OnlineException If the request fails.
     */
    suspend fun <T> request(block: suspend (token: String) -> T): T {
        val session = current ?: throw RequestRefusedException("You must be logged in")

        try {
            return block(session.token)
        } catch (e: UnauthorizedException) {
            // Another session may have started meanwhile.
            if (current?.token == session.token) {
                _state.value = SessionState.Failed(e)
            }
            throw e
        }
    }

    /**
     * Updates the profile, after a score's submission.
     */
    fun updateProfile(profile: OnlineProfile) {
        val session = current ?: return
        if (session.profile.id == profile.id) {
            _state.value = SessionState.LoggedIn(profile, session.token)
        }
    }

    fun logout() {
        _state.value = SessionState.LoggedOut
    }
}
