package com.osudroid.online

import com.osudroid.online.api.ApiResult
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.OnlineError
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

    class Failed(val error: OnlineError) : SessionState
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
        when (val result = api().login(username.trim(), password)) {
            is ApiResult.Success -> SessionState.LoggedIn(result.value.user, result.value.token)
            is ApiResult.Failure -> SessionState.Failed(result.error)
        }
    }

    /**
     * Continues the session of [token].
     */
    suspend fun resume(token: String) = start {
        when (val result = api().profile(token)) {
            is ApiResult.Success -> SessionState.LoggedIn(result.value, token)
            is ApiResult.Failure -> SessionState.Failed(result.error)
        }
    }

    private suspend fun start(login: suspend () -> SessionState): SessionState {
        _state.value = SessionState.LoggingIn
        val state = login()
        if (state is SessionState.Failed) {
            Logger.w("OnlineSession", "Login failed: ${state.error.message}")
        }
        _state.value = state
        return state
    }

    /**
     * Makes a request with the session's token, failing without one. The session is over once the server says so.
     */
    suspend fun <T> request(block: suspend (token: String) -> ApiResult<T>): ApiResult<T> {
        val session = current ?: return ApiResult.Failure(OnlineError.Refused("You must be logged in"))
        val result = block(session.token)
        val error = result.errorOrNull()

        // Another session may have started meanwhile.
        if (error != null && error.isUnauthorized && current?.token == session.token) {
            _state.value = SessionState.Failed(error)
        }
        return result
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
