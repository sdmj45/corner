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
 * Implémentation AES-256-GCM adossée au Android Keystore.
 *
 * Propriétés de sécurité obtenues :
 * - la clé est générée *dans* le Keystore et n'est jamais exposée au processus
 *   applicatif : une copie du fichier de base de données ne permet rien ;
 * - StrongBox (élément sécurisé matériel) est utilisé quand l'appareil en dispose,
 *   avec repli automatique sur le TEE sinon ;
 * - GCM fournit l'authentification : une base modifiée est détectée.
 *
 * Choix assumé : la clé n'exige pas d'authentification utilisateur à chaque
 * opération. L'écriture doit en effet rester possible en arrière-plan (import OCR,
 * synchronisation, travaux planifiés). Le contrôle biométrique est appliqué à la
 * *lecture en clair* par la couche présentation ([BiometricGate]).
 * Ce compromis est documenté dans SECURITY.md.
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
            // StrongBoxUnavailableException hérite de ProviderException. On attrape
            // la classe mère : la sous-classe n'existe qu'à partir de l'API 28 et la
            // nommer ici ferait échouer la résolution de classe sur API 26-27.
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
        // Le message ne contient jamais la valeur en clair.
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
