package com.thecorner.core.security

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM encryption backed by a **family key** supplied in the clear.
 *
 * Counterpart to [AndroidKeystoreSecretCipher], which protects the data of a
 * single device: here the key comes from [FamilyKeyDerivation] and can
 * therefore be reconstituted on every phone in the family, which is what makes
 * sharing possible without ever handing a secret to the server.
 *
 * The envelope format is identical to that of local encryption
 * (`v1.<iv base64>.<ciphertext base64>`), so both implementations stay
 * interchangeable behind [SecretCipher].
 *
 * Depends on no Android API: fully testable on the JVM.
 *
 * @param key a 32-byte key. The copy kept here is defensive; the caller remains
 *   free to wipe its own.
 */
class FamilyKeyCipher(key: ByteArray) : SecretCipher {

    init {
        require(key.size == KEY_LENGTH_BYTES) {
            "family key must be $KEY_LENGTH_BYTES bytes, got ${key.size}"
        }
    }

    private val secretKey = SecretKeySpec(key.copyOf(), "AES")
    private val random = SecureRandom()

    override fun encrypt(plaintext: String): String = try {
        // A distinct nonce per encryption: reusing a nonce under GCM reveals the
        // plaintext, and it is the one fatal mistake of this mode.
        val iv = ByteArray(IV_LENGTH_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        buildString {
            append(SecretCipher.ENVELOPE_VERSION)
            append(SecretCipher.ENVELOPE_SEPARATOR)
            append(ENCODER.encodeToString(iv))
            append(SecretCipher.ENVELOPE_SEPARATOR)
            append(ENCODER.encodeToString(ciphertext))
        }
    } catch (e: Exception) {
        // The message never contains the plaintext: it may end up in a log.
        throw SecretCipherException("family cipher: encryption failed", e)
    }

    override fun decrypt(envelope: String): String {
        val parts = envelope.split(SecretCipher.ENVELOPE_SEPARATOR)
        if (parts.size != 3 || parts[0] != SecretCipher.ENVELOPE_VERSION) {
            throw SecretCipherException("family cipher: unsupported envelope format")
        }
        return try {
            val iv = DECODER.decode(parts[1])
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            String(cipher.doFinal(DECODER.decode(parts[2])), Charsets.UTF_8)
        } catch (e: AEADBadTagException) {
            // Wrong key or altered data: GCM does not let us tell them apart, and
            // that is intended. The caller disambiguates via the verifier.
            throw SecretCipherException("family cipher: wrong key or altered data", e)
        } catch (e: Exception) {
            throw SecretCipherException("family cipher: decryption failed", e)
        }
    }

    companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val IV_LENGTH_BYTES = 12
        const val KEY_LENGTH_BYTES = 32

        private val ENCODER: Base64.Encoder = Base64.getEncoder().withoutPadding()
        private val DECODER: Base64.Decoder = Base64.getDecoder()
    }
}
