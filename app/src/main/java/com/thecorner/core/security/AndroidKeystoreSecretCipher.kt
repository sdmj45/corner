package com.thecorner.core.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.ProviderException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AES-256-GCM implementation backed by the Android Keystore.
 *
 * Security properties obtained:
 * - the key is generated *inside* the Keystore and is never exposed to the app
 *   process: a copy of the database file is worth nothing on its own;
 * - StrongBox (hardware secure element) is used when the device has one, with
 *   automatic fallback to the TEE otherwise;
 * - GCM provides authentication, so a modified database is detected.
 *
 * Deliberate trade-off: the key does not require user authentication on every
 * operation, because writing must remain possible in the background (OCR
 * import, sync, scheduled work). The biometric check is applied to *plaintext
 * reads* by the presentation layer ([BiometricGate]).
 * This trade-off is documented in SECURITY.md.
 */
@Singleton
class AndroidKeystoreSecretCipher @Inject constructor() : SecretCipher {

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    private fun secretKey(): SecretKey {
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        return generateKey()
    }

    private fun generateKey(): SecretKey {
        fun spec(useStrongBox: Boolean) = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .setRandomizedEncryptionRequired(true)
            .apply {
                if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    setIsStrongBoxBacked(true)
                }
            }
            .build()

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )

        fun generate(useStrongBox: Boolean): SecretKey {
            generator.init(spec(useStrongBox))
            return generator.generateKey()
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return generate(useStrongBox = false)
        }
        return try {
            generate(useStrongBox = true)
        } catch (_: ProviderException) {
            // StrongBoxUnavailableException extends ProviderException. We catch the
            // parent class: the subclass only exists from API 28, and naming it here
            // would break class resolution on API 26-27.
            generate(useStrongBox = false)
        }
    }

    override fun encrypt(plaintext: String): String = try {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey())
        }
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        buildString {
            append(SecretCipher.ENVELOPE_VERSION)
            append(SecretCipher.ENVELOPE_SEPARATOR)
            append(encoder.encodeToString(cipher.iv))
            append(SecretCipher.ENVELOPE_SEPARATOR)
            append(encoder.encodeToString(ciphertext))
        }
    } catch (e: Exception) {
        // The message never contains the plaintext value.
        throw SecretCipherException("Échec du chiffrement d'un identifiant", e)
    }

    override fun decrypt(envelope: String): String {
        val parts = envelope.split(SecretCipher.ENVELOPE_SEPARATOR)
        if (parts.size != 3 || parts[0] != SecretCipher.ENVELOPE_VERSION) {
            throw SecretCipherException("Format d'enveloppe chiffrée non reconnu")
        }
        return try {
            val iv = decoder.decode(parts[1])
            val ciphertext = decoder.decode(parts[2])
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            throw SecretCipherException("Échec du déchiffrement d'un identifiant", e)
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "corner_card_secret_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_BITS = 128

        val encoder: Base64.Encoder = Base64.getEncoder().withoutPadding()
        val decoder: Base64.Decoder = Base64.getDecoder()
    }
}
