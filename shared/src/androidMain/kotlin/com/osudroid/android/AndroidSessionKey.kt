package com.osudroid.android

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.osudroid.online.auth.SessionKey
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.io.encoding.Base64
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A session key made in the Android Keystore and attested with the server's challenge, as upstream's
 * `HardwareAttestationManager` makes it: its certificate chain proves it lives in the device's secure hardware.
 */
class AndroidSessionKey private constructor(
    private val privateKey: PrivateKey,
    override val publicKeyPem: String,
    override val attestationChainPem: String,
    override val generationMillis: Long,
) : SessionKey {

    override suspend fun sign(payload: String): String = withContext(Dispatchers.Default) {
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(privateKey)
            update(payload.encodeToByteArray())
            sign()
        }
        Base64.encode(signature)
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "rimu_online_session"

        /**
         * Makes the key, replacing the last one. Throws when the device can't attest it.
         */
        suspend fun generate(challenge: ByteArray): AndroidSessionKey = withContext(Dispatchers.IO) {
            val mark = TimeSource.Monotonic.markNow()

            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setAttestationChallenge(challenge)
                .build()

            val pair = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).run {
                initialize(spec)
                generateKeyPair()
            }
            val millis = mark.elapsedNow().inWholeMilliseconds

            val chain = KeyStore.getInstance(KEYSTORE).apply { load(null) }.getCertificateChain(ALIAS)
            if (chain.isNullOrEmpty()) {
                throw IllegalStateException("The keystore gave no attestation chain")
            }

            AndroidSessionKey(
                privateKey = pair.private,
                publicKeyPem = pem("PUBLIC KEY", pair.public.encoded),
                attestationChainPem = chain.joinToString("") { pem("CERTIFICATE", it.encoded) },
                generationMillis = millis,
            )
        }

        private fun pem(type: String, der: ByteArray) =
            "-----BEGIN $type-----\n" + Base64.Mime.encode(der).replace("\r\n", "\n") + "\n-----END $type-----\n"
    }
}
