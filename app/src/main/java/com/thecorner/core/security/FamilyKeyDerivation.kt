package com.thecorner.core.security

import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Derives the **family key** from a passphrase chosen by the family.
 *
 * ## Purpose
 *
 * Confidential credentials (card number, PIN) are encrypted with this key
 * **before** being sent to the cloud. The server only ever receives ciphertext,
 * and the key is never transmitted: neither Google nor anyone who obtained
 * access to the database can read those values.
 *
 * ## Why a passphrase rather than the device key
 *
 * The key used locally lives in the Android Keystore and is non-exportable by
 * design — which is precisely its virtue. It therefore cannot be used to share
 * between devices. A key derived from a secret known only to family members is
 * the only way to share without entrusting the secret to the server.
 *
 * ## Evolvable parameters
 *
 * The salt and iteration count are **stored alongside the ciphertext** (see
 * [FamilyKeyMaterial]) and never hard-coded in the app. Without that,
 * strengthening the parameters later would make every already-encrypted value
 * unreadable. The salt is not a secret: its job is to defeat precomputed
 * tables, not to hide anything.
 *
 * ## Accepted limitation
 *
 * PBKDF2 resists hardware attacks less well than Argon2id, but it ships with
 * the platform from API 26 and needs no native library. Given the threat model
 * adopted here — an adversary who obtained the encrypted database, not one
 * specifically targeting this family — a high iteration count gives sufficient
 * margin. The `iterations` field makes it possible to migrate to Argon2id later
 * without losing existing data.
 */
object FamilyKeyDerivation {

    /** OWASP recommendation for PBKDF2-HMAC-SHA256. Roughly 1 s on a recent phone. */
    const val DEFAULT_ITERATIONS = 600_000

    /** Hard floor: protects against a weakened parameter coming from the server. */
    const val MINIMUM_ITERATIONS = 100_000

    const val KEY_LENGTH_BITS = 256
    const val SALT_LENGTH_BYTES = 16

    /** Minimum length of a family passphrase. */
    const val MINIMUM_PASSPHRASE_LENGTH = 8

    private const val ALGORITHM = "PBKDF2WithHmacSHA256"

    /** Generates a random salt. Store it alongside the encrypted data. */
    fun newSalt(random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(SALT_LENGTH_BYTES).also(random::nextBytes)

    /**
     * Puts the passphrase into canonical form.
     *
     * Two devices whose keyboards emit different Unicode sequences for the same
     * accented character must end up with the same key: without normalisation,
     * "café" typed on one would not decrypt what "café" encrypted on the other.
     * Leading and trailing spaces are stripped because they are invisible and
     * impossible for the user to diagnose.
     */
    fun normalize(passphrase: String): CharArray =
        Normalizer.normalize(passphrase.trim(), Normalizer.Form.NFKC).toCharArray()

    /**
     * Derives a 256-bit key.
     *
     * @param passphrase already normalised by [normalize]. The caller is
     *   responsible for wiping it after use.
     * @throws IllegalArgumentException if a parameter falls outside acceptable
     *   bounds — a salt that is too short, or a weakened iteration count coming
     *   from the server, must never be applied silently.
     */
    fun deriveKey(
        passphrase: CharArray,
        salt: ByteArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): ByteArray {
        require(passphrase.isNotEmpty()) { "passphrase must not be empty" }
        require(salt.size >= SALT_LENGTH_BYTES) {
            "salt must be at least $SALT_LENGTH_BYTES bytes, got ${salt.size}"
        }
        require(iterations >= MINIMUM_ITERATIONS) {
            "iterations must be at least $MINIMUM_ITERATIONS, got $iterations"
        }
        return pbkdf2(passphrase, salt, iterations)
    }

    /** Floor-free variant, reserved for tests that do not measure strength. */
    internal fun pbkdf2(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** Why a passphrase is rejected, or null when it is acceptable. */
    fun rejectionReason(passphrase: String): PassphraseRejection? {
        val normalized = normalize(passphrase)
        return when {
            normalized.isEmpty() -> PassphraseRejection.EMPTY
            normalized.size < MINIMUM_PASSPHRASE_LENGTH -> PassphraseRejection.TOO_SHORT
            else -> null
        }
    }
}

/** Reason a passphrase was rejected, to be translated by the presentation layer. */
enum class PassphraseRejection {
    EMPTY,
    TOO_SHORT,
}
