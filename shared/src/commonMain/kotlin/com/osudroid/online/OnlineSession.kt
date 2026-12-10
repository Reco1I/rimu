package com.osudroid.online

import com.osudroid.DeviceInfo
import com.osudroid.online.api.ApiResult
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.OnlineError
import com.osudroid.online.api.model.LoginRequest
import com.osudroid.online.api.model.LoginResponse
import com.osudroid.online.api.model.SubmitResponse
import com.osudroid.online.auth.SessionKey
import com.osudroid.online.auth.SoftwareSessionKey
import com.osudroid.utils.MD5Calculator
import com.reco1l.verktex.Logger
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "OnlineSession"

/**
 * The player's statistics on the server, as the login answers them and each submission updates them.
 *
 * @param accuracy From 0 to 1.
 */
data class OnlineProfile(
    val userId: Long,
    val username: String,
    val rank: Long,
    val score: Long,
    val pp: Float,
    val accuracy: Float,
    val avatarUrl: String?,
) {
    /**
     * The profile after a score's submission answered the player's new statistics.
     */
    fun updatedWith(response: SubmitResponse) =
        copy(rank = response.rank, score = response.score, accuracy = response.accuracy, pp = response.pp)

    companion object {
        fun of(response: LoginResponse) = OnlineProfile(
            userId = response.userId,
            username = response.username,
            rank = response.rank,
            score = response.score,
            pp = response.pp,
            accuracy = response.accuracy,
            avatarUrl = response.avatarUrl?.takeIf { it.isNotBlank() },
        )
    }
}

/**
 * Where the online session is.
 */
sealed interface SessionState {

    data object LoggedOut : SessionState

    data object LoggingIn : SessionState

    /**
     * Logged in as [profile], with the session's [sessionId] and the [key] its requests are signed with.
     */
    class LoggedIn(val profile: OnlineProfile, val sessionId: String, internal val key: SessionKey, internal val keyCreated: TimeSource.Monotonic.ValueTimeMark) : SessionState {
        val userId get() = profile.userId

        suspend fun sign(payload: String) = key.sign(payload)
    }

    class Failed(val error: OnlineError) : SessionState
}

/**
 * The player's session on the game's server: its login, as upstream's, and the key its requests are signed with.
 * See "Login" in docs/online-api.md.
 *
 * The login makes a session key: attested by the device's hardware when the host can ([com.osudroid.OsuGameHost]),
 * otherwise in memory, sent with why it isn't attested. A refused login is tried again as long as the server's hint
 * says so ([LoginRetryBudget]), and with a key in memory when the server allows it (`FALLBACK_ALLOWED`).
 *
 * @param api The server's API, asked for each login since the server is a setting.
 * @param host What the device provides: its description and attested keys.
 */
class OnlineSession(
    private val api: () -> OnlineApi,
    private val host: SessionHost,
    private val now: () -> Duration = TimeSource.Monotonic.markNow().let { origin -> { origin.elapsedNow() } },
    private val wait: suspend (Duration) -> Unit = { delay(it) },
) {

    /**
     * What the session needs from the device.
     */
    interface SessionHost {
        val deviceInfo: DeviceInfo

        /** Whether [createAttestedKey] may succeed, otherwise the login doesn't ask for a challenge. */
        val canAttestKeys: Boolean

        suspend fun createAttestedKey(challenge: ByteArray): SessionKey

        suspend fun createSoftwareKey(): SessionKey = SoftwareSessionKey.generate()
    }

    private val mutex = Mutex()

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

    private var credentials: Pair<String, String>? = null

    /**
     * Logs in as [username], replacing the session. The [password] is sent hashed, as the server stores it.
     */
    suspend fun login(username: String, password: String): SessionState = mutex.withLock {
        val name = username.trim()
        if (name.isEmpty() || password.isBlank()) {
            return@withLock fail(OnlineError.Server("Username or password is empty", null))
        }
        credentials = name to MD5Calculator.getStringMD5(password.trim() + "taikotaiko")
        loginLocked()
    }

    /**
     * The session to sign a request with, logging in again first when its key is older than [SessionKey.LIFETIME].
     */
    suspend fun authorized(): SessionState.LoggedIn? = mutex.withLock {
        val session = current ?: return@withLock null
        if (session.keyCreated.elapsedNow() < SessionKey.LIFETIME) {
            return@withLock session
        }
        Logger.i(TAG, "The session key expired, logging in again")
        loginLocked() as? SessionState.LoggedIn
    }

    /**
     * Updates the profile with what a score's submission answered.
     */
    fun updateProfile(response: SubmitResponse) {
        val session = current ?: return
        _state.value = SessionState.LoggedIn(session.profile.updatedWith(response), session.sessionId, session.key, session.keyCreated)
    }

    fun logout() {
        credentials = null
        _state.value = SessionState.LoggedOut
    }

    private suspend fun loginLocked(): SessionState {
        val (username, passwordHash) = credentials ?: return SessionState.LoggedOut.also { _state.value = it }
        val api = api()
        val budget = LoginRetryBudget(now)

        _state.value = SessionState.LoggingIn

        // Why the key isn't attested, or null while it's tried.
        var fallbackReason: String? = if (host.canAttestKeys) null else "Key attestation isn't available on this device"

        while (true) {
            val attempt = budget.startAttempt()
            val keyCreated = TimeSource.Monotonic.markNow()

            var key: SessionKey? = null
            var token: String? = null

            if (fallbackReason == null) {
                when (val challenge = api.attestationChallenge()) {
                    is ApiResult.Failure -> return fail(challenge.error)
                    is ApiResult.Success -> try {
                        key = host.createAttestedKey(Base64.decode(challenge.value.challenge))
                        token = challenge.value.token
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logger.w(TAG, "Key attestation failed: ${e.message}")
                        fallbackReason = (e.message ?: e::class.simpleName ?: "Key attestation failed").take(255)
                    }
                }
            }

            if (key == null) {
                key = host.createSoftwareKey()
            }

            val device = host.deviceInfo
            val chain = if (token != null) key.attestationChainPem else null
            val request = LoginRequest(
                username = username,
                password = passwordHash,
                version = OnlineApi.GAME_VERSION,
                deviceManufacturer = device.manufacturer,
                deviceModel = device.model,
                androidSdk = device.sdk,
                keygenMs = key.generationMillis,
                attestationAttempt = attempt,
                attestationChain = chain,
                attestationToken = token.takeIf { chain != null },
                attestationError = if (chain == null) fallbackReason ?: "No attestation chain" else null,
                sessionPublicKey = if (chain == null) key.publicKeyPem else null,
            )

            when (val result = api.login(request)) {
                is ApiResult.Success -> {
                    val session = SessionState.LoggedIn(OnlineProfile.of(result.value), result.value.sessionId, key, keyCreated)
                    _state.value = session
                    return session
                }

                is ApiResult.Failure -> {
                    val error = result.error as? OnlineError.Server ?: return fail(result.error)
                    val (action, delay) = budget.decideNext(error.hint, error.message) ?: return fail(error)

                    if (action == LoginRetryAction.Fallback && fallbackReason == null) {
                        fallbackReason = "The server allowed a key that isn't attested"
                    }
                    Logger.i(TAG, "Login refused (${error.message}), trying again in $delay")
                    wait(delay)
                }
            }
        }
    }

    private fun fail(error: OnlineError): SessionState {
        Logger.w(TAG, "Login failed: ${error.message}")
        return SessionState.Failed(error).also { _state.value = it }
    }
}
