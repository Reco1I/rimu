package com.osudroid.online

import com.osudroid.DeviceInfo
import com.osudroid.online.api.ApiResult
import com.osudroid.online.api.OnlineApi
import com.osudroid.online.api.OnlineError
import com.osudroid.online.api.model.AttestationChallenge
import com.osudroid.online.api.model.Banner
import com.osudroid.online.api.model.LeaderboardEntry
import com.osudroid.online.api.model.LeaderboardRequest
import com.osudroid.online.api.model.LoginRequest
import com.osudroid.online.api.model.LoginResponse
import com.osudroid.online.api.model.ScoreDetails
import com.osudroid.online.api.model.ScoreDetailsRequest
import com.osudroid.online.api.model.SubmitRequest
import com.osudroid.online.api.model.SubmitResponse
import com.osudroid.online.auth.SessionKey
import com.osudroid.online.auth.SoftwareSessionKey
import com.osudroid.online.format.LineResponseFormat
import com.osudroid.online.format.ServerResponse
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.encodeUtf8
import okio.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How the session logs in, over a made up server answering with the fixtures: the keys it sends and how it follows
 * the hints of a refused login.
 */
class OnlineSessionTest {

    private fun fixture(name: String) = javaClass.classLoader.getResource("online/$name")!!.readText()

    private fun answer(name: String): ApiResult<LoginResponse> =
        when (val response = LineResponseFormat.decode(LoginResponse.serializer(), fixture(name))) {
            is ServerResponse.Success -> ApiResult.Success(response.value)
            is ServerResponse.Failure -> ApiResult.Failure(OnlineError.Server(response.message, response.hint))
        }

    private class FakeApi(answers: List<ApiResult<LoginResponse>>) : OnlineApi {
        private val answers = ArrayDeque(answers)
        val logins = mutableListOf<LoginRequest>()
        var challenges = 0

        override suspend fun attestationChallenge(): ApiResult<AttestationChallenge> {
            challenges++
            return ApiResult.Success(AttestationChallenge(Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)), "token$challenges"))
        }

        override suspend fun login(request: LoginRequest): ApiResult<LoginResponse> {
            logins += request
            return answers.removeFirst()
        }

        override suspend fun submitScore(request: SubmitRequest, sign: String, replay: Path): ApiResult<SubmitResponse> = TODO()
        override suspend fun leaderboard(request: LeaderboardRequest, sign: String): ApiResult<List<LeaderboardEntry>> = TODO()
        override suspend fun scoreDetails(request: ScoreDetailsRequest, sign: String): ApiResult<ScoreDetails> = TODO()
        override suspend fun banners(): ApiResult<List<Banner>> = TODO()
    }

    private class AttestedKey : SessionKey {
        override val publicKeyPem = "-----BEGIN PUBLIC KEY-----\nattested\n-----END PUBLIC KEY-----\n"
        override val attestationChainPem = "-----BEGIN CERTIFICATE-----\nchain\n-----END CERTIFICATE-----\n"
        override val generationMillis = 12L
        override suspend fun sign(payload: String) = "attested-signature"
    }

    private class FakeHost(override val canAttestKeys: Boolean, private val attestationFailure: String? = null) : OnlineSession.SessionHost {
        override val deviceInfo = DeviceInfo("Maker", "Model", 34)
        val challenges = mutableListOf<ByteArray>()

        override suspend fun createAttestedKey(challenge: ByteArray): SessionKey {
            challenges += challenge
            attestationFailure?.let { throw IllegalStateException(it) }
            return AttestedKey()
        }
    }

    /**
     * A session whose clock only moves by what it waits.
     */
    private fun session(api: OnlineApi, host: OnlineSession.SessionHost, waits: MutableList<Duration>): OnlineSession {
        var time = Duration.ZERO
        return OnlineSession(api = { api }, host = host, now = { time }, wait = { waits += it; time += it })
    }

    @Test
    fun `a device without attestation logs in with a key in memory`() = runBlocking {
        val api = FakeApi(listOf(answer("login_success.txt")))
        val waits = mutableListOf<Duration>()
        val state = session(api, FakeHost(canAttestKeys = false), waits).login(" Rhythm_Cat ", "secret ")

        val logged = state as SessionState.LoggedIn
        assertEquals(1042L, logged.userId)
        assertEquals("5f1c9a2e7b3d4c8e", logged.sessionId)
        assertEquals("Rhythm_Cat", logged.profile.username)
        assertEquals("https://osudroid.moe/user/avatar/1042.png", logged.profile.avatarUrl)

        // No challenge is asked when the device can't attest.
        assertEquals(0, api.challenges)

        val request = api.logins.single()
        assertEquals("Rhythm_Cat", request.username)
        assertEquals("secrettaikotaiko".encodeUtf8().md5().hex(), request.password)
        assertEquals(OnlineApi.GAME_VERSION, request.version)
        assertEquals("Maker", request.deviceManufacturer)
        assertEquals(34, request.androidSdk)
        assertEquals(1, request.attestationAttempt)
        assertNull(request.attestationChain)
        assertNull(request.attestationToken)
        assertNotNull(request.attestationError)
        assertTrue(request.sessionPublicKey!!.startsWith("-----BEGIN PUBLIC KEY-----"))
        assertTrue(waits.isEmpty())
    }

    @Test
    fun `an attested key is sent with its chain and the challenge's token`() = runBlocking {
        val api = FakeApi(listOf(answer("login_success.txt")))
        val host = FakeHost(canAttestKeys = true)
        session(api, host, mutableListOf()).login("a", "b")

        assertEquals(listOf<Byte>(1, 2, 3), host.challenges.single().toList())
        val request = api.logins.single()
        assertEquals(AttestedKey().attestationChainPem, request.attestationChain)
        assertEquals("token1", request.attestationToken)
        assertEquals(12L, request.keygenMs)
        assertNull(request.attestationError)
        assertNull(request.sessionPublicKey)
    }

    @Test
    fun `a failed attestation falls back to a key in memory with its reason`() = runBlocking {
        val api = FakeApi(listOf(answer("login_success.txt")))
        session(api, FakeHost(canAttestKeys = true, attestationFailure = "No secure hardware"), mutableListOf()).login("a", "b")

        val request = api.logins.single()
        assertNull(request.attestationChain)
        assertEquals("No secure hardware", request.attestationError)
        assertNotNull(request.sessionPublicKey)
    }

    @Test
    fun `RETRY waits as long as the hint says before logging in again`() = runBlocking {
        val api = FakeApi(listOf(answer("login_fail_retry.txt"), answer("login_success.txt")))
        val waits = mutableListOf<Duration>()
        val state = session(api, FakeHost(canAttestKeys = false), waits).login("a", "b")

        assertTrue(state is SessionState.LoggedIn)
        assertEquals(listOf(5.seconds), waits)
        assertEquals(listOf(1, 2), api.logins.map { it.attestationAttempt })
    }

    @Test
    fun `FALLBACK_ALLOWED logs in again with a key that isn't attested`() = runBlocking {
        val api = FakeApi(listOf(answer("login_fail_fallback.txt"), answer("login_success.txt")))
        val waits = mutableListOf<Duration>()
        val host = FakeHost(canAttestKeys = true)
        val state = session(api, host, waits).login("a", "b")

        assertTrue(state is SessionState.LoggedIn)
        assertEquals(listOf(2.seconds), waits)
        assertNotNull(api.logins[0].attestationChain)
        assertNull(api.logins[1].attestationChain)
        assertNotNull(api.logins[1].sessionPublicKey)
        // The fallback doesn't ask the device again.
        assertEquals(1, host.challenges.size)
    }

    @Test
    fun `CHALLENGE_EXPIRED without a hint is retried once`() = runBlocking {
        val api = FakeApi(List(3) { answer("login_fail_challenge_expired.txt") })
        val state = session(api, FakeHost(canAttestKeys = true), mutableListOf()).login("a", "b")

        assertEquals("CHALLENGE_EXPIRED", ((state as SessionState.Failed).error as OnlineError.Server).message)
        assertEquals(2, api.logins.size)
        // Each attempt is attested with a new challenge.
        assertEquals(listOf("token1", "token2"), api.logins.map { it.attestationToken })
    }

    @Test
    fun `a refusal without a hint and a network failure aren't retried`() = runBlocking {
        val refused = FakeApi(listOf(answer("fail.txt")))
        assertTrue(session(refused, FakeHost(false), mutableListOf()).login("a", "b") is SessionState.Failed)
        assertEquals(1, refused.logins.size)

        val unreachable = FakeApi(listOf(ApiResult.Failure(OnlineError.Network("Cannot connect to server"))))
        val state = session(unreachable, FakeHost(false), mutableListOf()).login("a", "b")
        assertTrue((state as SessionState.Failed).error is OnlineError.Network)
        assertEquals(1, unreachable.logins.size)
    }

    @Test
    fun `empty credentials aren't sent`() = runBlocking {
        val api = FakeApi(emptyList())
        assertTrue(session(api, FakeHost(false), mutableListOf()).login("  ", "b") is SessionState.Failed)
        assertTrue(api.logins.isEmpty())
    }

    @Test
    fun `a key in memory signs as SHA256withECDSA in DER`() = runBlocking {
        val key = SoftwareSessionKey.generate()
        val payload = "1042|5f1c9a2e7b3d4c8e|d41d8cd98f00b204e9800998ecf8427e"

        val der = Base64.getMimeDecoder().decode(key.publicKeyPem.lines().filterNot { it.startsWith("-----") }.joinToString(""))
        val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der))

        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(publicKey)
        verifier.update(payload.toByteArray())
        assertTrue(verifier.verify(Base64.getDecoder().decode(key.sign(payload))))
    }

    @Test
    fun `retry hints are read`() {
        val hint = LoginRetryHint.parse("FALLBACK_ALLOWED after=2 deadline=20")!!
        assertEquals(LoginRetryAction.Fallback, hint.action)
        assertEquals(2.seconds, hint.after)
        assertEquals(20.seconds, hint.deadline)

        assertEquals(Duration.ZERO, LoginRetryHint.parse("RETRY")!!.after)
        assertNull(LoginRetryHint.parse("CHALLENGE_EXPIRED"))
        assertNull(LoginRetryHint.parse(null))

        // A wait past the deadline gives up.
        var time = Duration.ZERO
        val budget = LoginRetryBudget(now = { time })
        budget.startAttempt()
        time = 10.seconds
        assertNull(budget.decideNext("RETRY after=30", "busy"))
        assertEquals(LoginRetryAction.Retry to 5.seconds, budget.decideNext("RETRY after=5", "busy"))
    }
}
