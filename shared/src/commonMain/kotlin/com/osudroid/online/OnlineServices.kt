package com.osudroid.online

import com.osudroid.DeviceInfo
import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.notifications.Notifications
import com.osudroid.online.api.ApiResult
import com.osudroid.online.api.HttpOnlineApi
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.OnlineError
import com.osudroid.online.api.SignPayloads
import com.osudroid.online.api.model.LeaderboardEntry
import com.osudroid.online.api.model.LeaderboardRequest
import com.osudroid.online.api.model.LeaderboardType
import com.osudroid.online.api.model.ScoreDetails
import com.osudroid.online.api.model.ScoreDetailsRequest
import com.osudroid.online.auth.SessionKey
import com.osudroid.scoring.BeatmapLeaderboardScoringMode
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.Platform
import com.reco1l.verktex.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The game's online features, reached through [OsuGame.online]: the [session], the submission of scores, the
 * leaderboards and the profile's images, on the server the game was built for ([OnlineServer.current]).
 */
class OnlineServices(
    private val serverProvider: () -> OnlineServer = { OnlineServer.current },
    private val apiFactory: (OnlineServer) -> OnlineApi = ::HttpOnlineApi,
) {

    val server: OnlineServer get() = serverProvider()

    private val api: OnlineApi get() = apiFactory(server)

    val session = OnlineSession(api = { api }, host = HostSessionKeys)

    val submitter = ScoreSubmitter(session) { api }

    private val _isAvatarLoaded = MutableStateFlow(false)

    /**
     * Whether the logged in player's avatar was downloaded, which [com.osudroid.skinning.CachedTextures] then has.
     */
    val isAvatarLoaded: StateFlow<Boolean> = _isAvatarLoaded.asStateFlow()

    private var loginJob: Job? = null

    /**
     * Whether the player is logged in.
     */
    val isLoggedIn get() = session.current != null

    /**
     * How leaderboards are ranked, as the setting says.
     */
    val leaderboardType: LeaderboardType
        get() = if (OsuSettings.beatmapLeaderboardScoringMode == BeatmapLeaderboardScoringMode.PP) LeaderboardType.Pp else LeaderboardType.Score

    /**
     * Logs in with the account of the settings, or logs out without one or in offline mode. Runs in the background,
     * replacing a login running; a failure to reach the server is posted as a notification.
     */
    fun loginFromSettings() {
        loginJob?.cancel(CancellationException("Login replaced"))

        if (!OsuSettings.isOnline) {
            session.logout()
            _isAvatarLoaded.value = false
            return
        }

        loginJob = OsuGame.scope.launch {
            _isAvatarLoaded.value = false

            when (val state = session.login(Settings[OsuSettings.OnlineUsername], Settings[OsuSettings.OnlinePassword])) {
                is SessionState.LoggedIn -> {
                    _isAvatarLoaded.value = ProfileAssets.load(state.profile.avatarUrl, refresh = true)
                }

                is SessionState.Failed -> if (state.error is OnlineError.Network || state.error is OnlineError.Timeout) {
                    showConnectionFailure()
                }

                else -> Unit
            }
        }
    }

    /**
     * Logs in as [username], remembering the account and leaving offline mode, see [loginFromSettings].
     */
    fun login(username: String, password: String) {
        Settings[OsuSettings.OnlineUsername] = username
        Settings[OsuSettings.OnlinePassword] = password
        Settings[OsuSettings.OfflineMode] = false
        loginFromSettings()
    }

    /**
     * Turns offline mode on, disconnecting but keeping the account, or off, logging in again with it.
     */
    fun setOfflineMode(isEnabled: Boolean) {
        Settings[OsuSettings.OfflineMode] = isEnabled
        loginFromSettings()
    }

    /**
     * Signs out, forgetting the password but not the username, which the login form then shows: without the account
     * the game stays offline from now on.
     */
    fun logout() {
        loginJob?.cancel(CancellationException("Logged out"))
        Settings[OsuSettings.OnlinePassword] = ""
        session.logout()
        _isAvatarLoaded.value = false
    }

    /**
     * The leaderboard of the beatmap of [md5], ranked as the setting says.
     */
    suspend fun leaderboard(md5: String): ApiResult<List<LeaderboardEntry>> {
        val logged = session.authorized() ?: return notLoggedIn()
        val request = LeaderboardRequest(md5, logged.userId, logged.sessionId, leaderboardType)
        return api.leaderboard(request, logged.sign(SignPayloads.leaderboard(request)))
    }

    /**
     * The details of the leaderboard's score [scoreId], ranked as [type].
     */
    suspend fun scoreDetails(scoreId: Long, type: LeaderboardType = leaderboardType): ApiResult<ScoreDetails> {
        val logged = session.authorized() ?: return notLoggedIn()
        val request = ScoreDetailsRequest(scoreId, logged.userId, logged.sessionId, type)
        return api.scoreDetails(request, logged.sign(SignPayloads.scoreDetails(request)))
    }

    /**
     * The banners the main menu shows.
     */
    suspend fun banners() = api.banners()

    private fun notLoggedIn() = ApiResult.Failure(OnlineError.Server("You must be online to view the global leaderboard.", null))

    private fun showConnectionFailure() {
        Notifications.post(
            title = "Online",
            text = "Cannot connect to server. Please check the troubleshooting article in the notifications.",
            isError = true,
            action = "Check",
            onAction = { Platform.openUrl(LOGIN_FAIL_HELP_URL) }
        )
    }

    /**
     * The session's keys, from the game's host.
     */
    private object HostSessionKeys : OnlineSession.SessionHost {
        override val deviceInfo: DeviceInfo get() = OsuGameHost.current.deviceInfo
        override val canAttestKeys: Boolean get() = OsuGameHost.current.canAttestSessionKeys
        override suspend fun createAttestedKey(challenge: ByteArray): SessionKey = OsuGameHost.current.createAttestedSessionKey(challenge)
    }

    private companion object {
        const val LOGIN_FAIL_HELP_URL = "https://neroyuki.github.io/osudroid-guide/help/login_fail"
    }
}
