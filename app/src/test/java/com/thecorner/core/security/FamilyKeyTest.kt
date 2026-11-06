package com.thecorner.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class FamilyKeyTest {

    /** Itérations volontairement basses : ces tests mesurent la logique, pas le coût. */
    private val testIterations = FamilyKeyDerivation.MINIMUM_ITERATIONS

    private val salt = ByteArray(16) { it.toByte() }

    private fun key(passphrase: String, s: ByteArray = salt) =
        FamilyKeyDerivation.deriveKey(
            FamilyKeyDerivation.normalize(passphrase), s, testIterations,
        )

    // --- Dérivation ---

    @Test
    fun `the same passphrase and salt always give the same key`() {
        assertTrue(key("notre famille 2026").contentEquals(key("notre famille 2026")))
    }

    @Test
    fun `a different passphrase gives a different key`() {
        assertFalse(key("notre famille 2026").contentEquals(key("notre famille 2027")))
    }

    @Test
    fun `the same passphrase with a different salt gives a different key`() {
        val other = ByteArray(16) { (it + 100).toByte() }
        assertFalse(key("notre famille 2026").contentEquals(key("notre famille 2026", other)))
    }

    @Test
    fun `the derived key is 256 bits`() {
        assertEquals(32, key("notre famille 2026").size)
    }

    @Test
    fun `accented characters typed on different keyboards give the same key`() {
        // "é" précomposé (U+00E9) contre "e" + accent combinant (U+0065 U+0301).
        val precomposed = "café de famille"
        val decomposed = "café de famille"
        assertNotEquals(precomposed, decomposed)
        assertTrue(
            "sans normalisation NFKC, un membre ne pourrait pas déchiffrer l'autre",
            key(precomposed).contentEquals(key(decomposed)),
        )
    }

    @Test
    fun `surrounding spaces are ignored`() {
        assertTrue(key("  notre famille  ").contentEquals(key("notre famille")))
    }

    // --- Refus de paramètres affaiblis ---

    @Test
    fun `a weakened iteration count is refused`() {
        assertThrows(IllegalArgumentException::class.java) {
            FamilyKeyDerivation.deriveKey(FamilyKeyDerivation.normalize("abcdefgh"), salt, 1)
        }
    }

    @Test
    fun `a short salt is refused`() {
        assertThrows(IllegalArgumentException::class.java) {
            FamilyKeyDerivation.deriveKey(
                FamilyKeyDerivation.normalize("abcdefgh"), ByteArray(4), testIterations,
            )
        }
    }

    @Test
    fun `the shipped default stays at or above the OWASP recommendation`() {
        assertTrue(FamilyKeyDerivation.DEFAULT_ITERATIONS >= 600_000)
    }

    // --- Chiffrement ---

    @Test
    fun `a value encrypted on one device is readable on another with the same passphrase`() {
        val phone1 = FamilyKeyCipher(key("notre famille 2026"))
        val phone2 = FamilyKeyCipher(key("notre famille 2026"))
        val envelope = phone1.encrypt("9876543210987654321")
        assertEquals("9876543210987654321", phone2.decrypt(envelope))
    }

    @Test
    fun `encrypting the same value twice gives different envelopes`() {
        val cipher = FamilyKeyCipher(key("notre famille 2026"))
        assertNotEquals(cipher.encrypt("1234"), cipher.encrypt("1234"))
    }

    @Test
    fun `the envelope never contains the plaintext`() {
        val cipher = FamilyKeyCipher(key("notre famille 2026"))
        val secret = "4972118800034567"
        assertFalse(cipher.encrypt(secret).contains(secret))
    }

    @Test
    fun `a wrong key cannot decrypt`() {
        val envelope = FamilyKeyCipher(key("bonne phrase")).encrypt("1234")
        assertThrows(SecretCipherException::class.java) {
            FamilyKeyCipher(key("mauvaise phrase")).decrypt(envelope)
        }
    }

    @Test
    fun `an altered ciphertext is detected instead of returning garbage`() {
        val cipher = FamilyKeyCipher(key("notre famille 2026"))
        val envelope = cipher.encrypt("1234")
        val parts = envelope.split(".")
        val bytes = Base64.getDecoder().decode(parts[2])
        bytes[0] = (bytes[0].toInt() xor 0xFF).toByte()
        val tampered = "${parts[0]}.${parts[1]}." +
            Base64.getEncoder().withoutPadding().encodeToString(bytes)
        assertThrows(SecretCipherException::class.java) { cipher.decrypt(tampered) }
    }

    @Test
    fun `a key of the wrong length is refused`() {
        assertThrows(IllegalArgumentException::class.java) { FamilyKeyCipher(ByteArray(16)) }
    }

    // --- Déverrouillage ---

    private fun material(passphrase: String, iterations: Int = testIterations) =
        FamilyKeyMaterial(
            saltBase64 = Base64.getEncoder().withoutPadding().encodeToString(salt),
            iterations = iterations,
            verifier = FamilyKeyVerifier.create(
                FamilyKeyDerivation.deriveKey(
                    FamilyKeyDerivation.normalize(passphrase), salt, iterations,
                ),
            ),
        )

    @Test
    fun `the right passphrase unlocks the family key`() {
        val result = FamilyKeyVerifier.unlock("notre famille 2026", material("notre famille 2026"))
        assertTrue(result is FamilyKeyUnlock.Success)
        assertEquals(32, (result as FamilyKeyUnlock.Success).key.size)
    }

    @Test
    fun `a wrong passphrase is reported as wrong, not as corrupted data`() {
        val result = FamilyKeyVerifier.unlock("mauvaise phrase", material("notre famille 2026"))
        assertEquals(FamilyKeyUnlock.WrongPassphrase, result)
    }

    @Test
    fun `tampered parameters are refused rather than silently applied`() {
        val tampered = material("notre famille 2026").copy(iterations = 1)
        assertTrue(FamilyKeyVerifier.unlock("notre famille 2026", tampered) is FamilyKeyUnlock.WeakParameters)
    }

    @Test
    fun `a corrupt salt is refused`() {
        val broken = material("notre famille 2026").copy(saltBase64 = "!!!not base64!!!")
        assertTrue(FamilyKeyVerifier.unlock("notre famille 2026", broken) is FamilyKeyUnlock.WeakParameters)
    }

    @Test
    fun `the verifier stores no readable trace of the passphrase`() {
        val m = material("notre famille 2026")
        assertFalse(m.verifier.contains("famille"))
        assertFalse(m.verifier.contains(FamilyKeyVerifier.KNOWN_PLAINTEXT))
    }

    // --- Validation de saisie ---

    @Test
    fun `an empty passphrase is rejected`() {
        assertEquals(PassphraseRejection.EMPTY, FamilyKeyDerivation.rejectionReason("   "))
    }

    @Test
    fun `a too short passphrase is rejected`() {
        assertEquals(PassphraseRejection.TOO_SHORT, FamilyKeyDerivation.rejectionReason("abc"))
    }

    @Test
    fun `an acceptable passphrase is accepted`() {
        assertEquals(null, FamilyKeyDerivation.rejectionReason("notre famille 2026"))
    }
}
