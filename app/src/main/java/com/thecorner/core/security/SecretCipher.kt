package com.thecorner.core.security

/** Thrown when decryption fails: missing key, altered data, unknown format. */
class SecretCipherException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Symmetric encryption of confidential credentials.
 *
 * Contract:
 * - [encrypt] produces a self-contained envelope: version + nonce + ciphertext;
 * - every call uses a fresh random nonce, so encrypting the same value twice
 *   yields different envelopes;
 * - the algorithm is authenticated (AES-GCM): tampering with storage is
 *   detected at decryption instead of yielding arbitrary bytes;
 * - the key never leaves the key store and is not exportable.
 *
 * The interface is deliberately free of Android dependencies, so the data layer
 * stays testable on the JVM and so the key can later become a shared *family*
 * key (end-to-end encrypted sync) without changing any caller.
 */
interface SecretCipher {

    /** Encrypts a plaintext value. Returns the envelope to store. */
    fun encrypt(plaintext: String): String

    /** Decrypts an envelope produced by [encrypt]. */
    fun decrypt(envelope: String): String

    fun encryptOrNull(plaintext: String?): String? =
        plaintext?.takeIf { it.isNotEmpty() }?.let(::encrypt)

    fun decryptOrNull(envelope: String?): String? =
        envelope?.takeIf { it.isNotEmpty() }?.let(::decrypt)

    companion object {
        /** Version prefix: allows rotating the algorithm without losing data. */
        const val ENVELOPE_VERSION = "v1"
        const val ENVELOPE_SEPARATOR = "."
    }
}
