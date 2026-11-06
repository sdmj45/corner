package com.thecorner.core.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Vérifie le chiffrement réel adossé au Android Keystore.
 *
 * Nécessite un appareil ou un émulateur : le Keystore n'existe pas sur une JVM.
 */
@RunWith(AndroidJUnit4::class)
class AndroidKeystoreSecretCipherTest {

    private val cipher = AndroidKeystoreSecretCipher()

    @Test
    fun allerRetour() {
        val plaintext = "1234 5678 9012 3456"
        val envelope = cipher.encrypt(plaintext)
        assertThat(envelope).doesNotContain(plaintext)
        assertThat(cipher.decrypt(envelope)).isEqualTo(plaintext)
    }

    @Test
    fun deuxChiffrementsDuMemeTexteDifferent() {
        // Nonce aléatoire : deux enveloppes identiques trahiraient la valeur.
        val a = cipher.encrypt("4821")
        val b = cipher.encrypt("4821")
        assertThat(a).isNotEqualTo(b)
        assertThat(cipher.decrypt(a)).isEqualTo(cipher.decrypt(b))
    }

    @Test
    fun uneEnveloppeAltereeEstRejetee() {
        val envelope = cipher.encrypt("secret")
        val tampered = envelope.dropLast(4) + "AAAA"
        val result = runCatching { cipher.decrypt(tampered) }
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecretCipherException::class.java)
    }

    @Test
    fun formatInconnuRejete() {
        val result = runCatching { cipher.decrypt("pas-une-enveloppe") }
        assertThat(result.isFailure).isTrue()
    }
}
