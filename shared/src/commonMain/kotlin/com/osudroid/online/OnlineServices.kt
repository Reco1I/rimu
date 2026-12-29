package com.osudroid.online

import com.osudroid.OsuGame
import com.osudroid.data.BeatmapInfo
import com.osudroid.notifications.Notifications
import com.osudroid.online.api.HttpOnlineApi
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.exceptions.OnlineException
import com.osudroid.online.api.exceptions.ServerTimeoutException
import com.osudroid.online.api.exceptions.ServerUnreachableException
import com.osudroid.online.api.exceptions.UnauthorizedException
import com.osudroid.online.api.model.Banner
import com.osudroid.online.api.model.Leaderboard
import com.osudroid.online.api.model.LeaderboardSort
import com.osudroid.online.api.model.OnlineScore
import com.osudroid.online.api.model.SubmittedScore
import com.osudroid.scoring.BeatmapLeaderboardScoringMode
import com.osudroid.scoring.ScoreInfo
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.Logger
import com.reco1l.verktex.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The game's online features, reached through [OsuGame.online]: the [session], the submission of scores, the
 * leaderboards and the profile's images, on the server the game was built for ([OnlineServer.current]). Its requests
 * throw an [OnlineException] when they fail, as [OnlineApi]'s.
 */
class OnlineServices(
    private val serverProvider: () -> OnlineServer = { OnlineServer.current },
    private val apiFactory: (OnlineServer) -> OnlineApi = ::HttpOnlineApi,
) {

    private val api: OnlineApi get() = apiFactory(server)

    private var loginJob: Job? = null


    val server: OnlineServer get() = serverProvider()

    val session = OnlineSession { api }

    private val submitter = ScoreSubmitter(session) { api }

    /**
     * Whether the logged in player's avatar was downloaded, which [com.osudroid.skinning.CachedTextures] then has.
     */
    val isAvatarLoaded: StateFlow<Boolean>
        field = MutableStateFlow(false)

    /**
     * Whether the player is logged in.
     */
    val isLoggedIn
        get() = session.current != null

    /**
     * How leaderboards are ranked, as the setting says.
     */
    private val leaderboardSort: LeaderboardSort
        get() = if (OsuSettings.beatmapLeaderboardScoringMode == BeatmapLeaderboardScoringMode.PP) LeaderboardSort.Pp else LeaderboardSort.Score

    /**
     * Continues the session the settings remember, or disconnects without one or in offline mode. Runs in the
     * background, replacing a login running; a failure to reach the server is posted as a notification.
     */
    fun loginFromSettings() {
        loginJob?.cancel(CancellationException("Login replaced"))

        if (!OsuSettings.isOnline) {
            disconnect()
            return
        }

        startLogin { session.resume(Settings[OsuSettings.OnlineToken]) }
    }

    /**
     * Logs in as [username], remembering the session and leaving offline mode. The password isn't kept.
     * Does nothing in a game built without a server.
     */
    fun login(username: String, password: String) {
        if (!server.isAvailable) {
            return
        }

        loginJob?.cancel(CancellationException("Login replaced"))
        forgetSession()
        Settings[OsuSettings.OnlineUsername] = username
        Settings[OsuSettings.OfflineMode] = false

        startLogin { session.login(username, password) }
    }

    private fun startLogin(login: suspend () -> SessionState) {
        loginJob = OsuGame.scope.launch {
            isAvatarLoaded.value = false

            when (val state = login()) {
                is SessionState.LoggedIn -> {
                    Settings[OsuSettings.OnlineUsername] = state.profile.username
                    Settings[OsuSettings.OnlineToken] = state.token
                    isAvatarLoaded.value = ProfileAssets.load(state.profile.avatarUrl, refresh = true)
                }

                is SessionState.Failed -> when (state.error) {
                    is UnauthorizedException -> Settings[OsuSettings.OnlineToken] = ""
                    is ServerUnreachableException, is ServerTimeoutException -> showConnectionFailure()
                    else -> Unit
                }

                else -> Unit
            }
        }
    }

    /**
     * Turns offline mode on, disconnecting but keeping the account, or off, connecting again with it.
     */
    fun setOfflineMode(isEnabled: Boolean) {
        Settings[OsuSettings.OfflineMode] = isEnabled
        loginFromSettings()
    }

    /**
     * Signs out, here and on the server, keeping the username, which the login form then shows.
     */
    fun logout() {
        loginJob?.cancel(CancellationException("Logged out"))
        forgetSession()
        disconnect()
    }

    // Ends the session remembered on the server too. It doesn't matter if it can't be reached: the session ends there
    // by itself once it isn't used for long.
    private fun forgetSession() {
        val token = Settings[OsuSettings.OnlineToken]
        if (token.isNotEmpty()) {
            Settings[OsuSettings.OnlineToken] = ""
            OsuGame.scope.launch {
                try {
                    api.logout(token)
                } catch (e: OnlineException) {
                    Logger.w("OnlineServices", "The session wasn't ended on the server: ${e.message}")
                }
            }
        }
    }

    private fun disconnect() {
        session.logout()
        isAvatarLoaded.value = false
    }

    /**
     * The leaderboard of the beatmap of [md5], ranked as the setting says.
     */
    suspend fun leaderboard(md5: String): Leaderboard =
        forgettingEndedSession { session.request { api.leaderboard(it, md5, leaderboardSort) } }

    /**
     * Submits [score] on [beatmap] with its replay, see [ScoreSubmitter].
     */
    suspend fun submit(beatmap: BeatmapInfo, score: ScoreInfo, replayPath: String): SubmittedScore =
        forgettingEndedSession { submitter.submit(beatmap, score, replayPath) }

    /**
     * The score [id].
     */
    suspend fun score(id: Long): OnlineScore = api.score(id)

    /**
     * The banners the main menu shows.
     */
    suspend fun banners(): List<Banner> = api.banners()

    // Once the session ended, it isn't resumed the next time.
    private suspend fun <T> forgettingEndedSession(request: suspend () -> T): T = try {
        request()
    } catch (e: UnauthorizedException) {
        if (session.current == null) {
            Settings[OsuSettings.OnlineToken] = ""
        }
        throw e
    }

    private fun showConnectionFailure() {
        Notifications.post(title = "Online", text = "Cannot connect to the server.", isError = true)
    }
}
