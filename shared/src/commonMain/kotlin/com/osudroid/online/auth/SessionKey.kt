package com.osudroid.online.auth

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDSA
import dev.whyoleg.cryptography.algorithms.SHA256
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/**
 * The key an online session signs its requests with: an ECDSA key on the P-256 curve, see "Signatures" in
 * docs/online-api.md.
 */
interface SessionKey {

    /**
     * The public key, as a PEM `PUBLIC KEY`.
     */
    val publicKeyPem: String

    /**
     * The certificate chain attesting the key (PEM certificates, the leaf first), or null for a key that isn't attested.
     */
    val attestationChainPem: String?

    /**
     * How long making the key took, in milliseconds, which the login reports when known.
     */
    val generationMillis: Long?

    /**
     * Signs [payload] (as UTF-8): the base64 of its DER-encoded SHA256withECDSA signature.
     */
    suspend fun sign(payload: String): String

    companion object {

        /**
         * How long a key is used before the next login makes another.
         */
        val LIFETIME = 15.minutes
    }
}

/**
 * A key made in memory, not attested: desktop's and the web's, and Android's when attestation fails.
 */
class SoftwareSessionKey private constructor(
    private val keys: ECDSA.KeyPair,
    override val publicKeyPem: String,
    override val generationMillis: Long,
) : SessionKey {

    override val attestationChainPem: String? get() = null

    override suspend fun sign(payload: String): String {
        val signature = keys.privateKey.signatureGenerator(SHA256, ECDSA.SignatureFormat.DER).generateSignature(payload.encodeToByteArray())
        return Base64.encode(signature)
    }

    companion object {

        suspend fun generate(): SoftwareSessionKey {
            val mark = TimeSource.Monotonic.markNow()
            val keys = CryptographyProvider.Default.get(ECDSA).keyPairGenerator(EC.Curve.P256).generateKey()
            val pem = keys.publicKey.encodeToByteArray(EC.PublicKey.Format.PEM).decodeToString()
            return SoftwareSessionKey(keys, pem, mark.elapsedNow().inWholeMilliseconds)
        }
    }
}
