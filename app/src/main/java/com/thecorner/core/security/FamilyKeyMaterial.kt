package com.thecorner.core.security

import java.util.Base64

/**
 * Public parameters needed to reconstitute the family key.
 *
 * These fields are stored in the clear next to the encrypted data: **none of
 * them is secret**. The salt defeats precomputed tables, the iteration count is
 * kept so it can be raised without making already-written data unreadable, and
 * the verifier is what lets us say "wrong passphrase" instead of "corrupted
 * data".
 *
 * What is absent, and must stay absent: the passphrase, the derived key, or
 * anything that would allow either to be recovered.
 */
data class FamilyKeyMaterial(
    val saltBase64: String,
    val iterations: Int,
    /** Encrypted envelope of a known constant, produced by [FamilyKeyVerifier]. */
    val verifier: String,
) {
    val salt: ByteArray get() = Base64.getDecoder().decode(saltBase64)
}

/** Outcome of an attempt to unlock the family key. */
sealed interface FamilyKeyUnlock {
    /** @property key a 32-byte key. Wipe it as soon as it is no longer needed. */
    data class Success(val key: ByteArray) : FamilyKeyUnlock {
        // Written by hand: a ByteArray compares by reference by default, which
        // would make two identical keys compare as different.
        override fun equals(other: Any?): Boolean =
            this === other || (other is Success && key.contentEquals(other.key))

        override fun hashCode(): Int = key.contentHashCode()
    }

    /** The passphrase does not match the one that created the family. */
    data object WrongPassphrase : FamilyKeyUnlock

    /**
     * The parameters received fall below the acceptable minimum.
     *
     * Guards against one specific scenario: a family document edited to lower
     * `iterations` to 1, which would make the passphrase trivial to brute
     * force. We refuse rather than derive anyway.
     */
    data class WeakParameters(val reason: String) : FamilyKeyUnlock
}

/**
 * Tells a wrong passphrase apart from altered data.
 *
 * AES-GCM fails identically in both cases — a desirable property of
 * authenticated encryption, not a defect. Decrypting a known constant first
 * removes the ambiguity: if the constant comes back intact the key is right,
 * and any later failure points at genuinely corrupted data.
 */
object FamilyKeyVerifier {

    /** A constant with no secret value: only its exact restitution matters. */
    const val KNOWN_PLAINTEXT = "the-corner/family-key/v1"

    fun create(key: ByteArray): String = FamilyKeyCipher(key).encrypt(KNOWN_PLAINTEXT)

    fun matches(key: ByteArray, verifier: String): Boolean = runCatching {
        FamilyKeyCipher(key).decrypt(verifier) == KNOWN_PLAINTEXT
    }.getOrDefault(false)

    /**
     * Derives the family key and checks that it is the right one.
     *
     * @param passphrase raw user input; normalised here.
     */
    fun unlock(passphrase: String, material: FamilyKeyMaterial): FamilyKeyUnlock {
        if (material.iterations < FamilyKeyDerivation.MINIMUM_ITERATIONS) {
            return FamilyKeyUnlock.WeakParameters(
                "iterations=${material.iterations} below minimum " +
                    "${FamilyKeyDerivation.MINIMUM_ITERATIONS}",
            )
        }
        val salt = runCatching { material.salt }.getOrNull()
            ?: return FamilyKeyUnlock.WeakParameters("salt is not valid base64")
        if (salt.size < FamilyKeyDerivation.SALT_LENGTH_BYTES) {
            return FamilyKeyUnlock.WeakParameters("salt is ${salt.size} bytes, too short")
        }

        val normalized = FamilyKeyDerivation.normalize(passphrase)
        val key = try {
            FamilyKeyDerivation.deriveKey(normalized, salt, material.iterations)
        } catch (_: IllegalArgumentException) {
            return FamilyKeyUnlock.WrongPassphrase
        } finally {
            normalized.fill('\u0000')
        }

        return if (matches(key, material.verifier)) {
            FamilyKeyUnlock.Success(key)
        } else {
            key.fill(0)
            FamilyKeyUnlock.WrongPassphrase
        }
    }
}
