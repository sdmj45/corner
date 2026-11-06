package com.thecorner.core.utils

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.security.LogRedactor
import com.thecorner.domain.model.CardSecrets
import org.junit.Test

class LogRedactorTest {

    private val cardNumber = "1234567890123456"
    private val pin = "4821"

    @Test
    fun `redact ne laisse jamais filtrer la valeur`() {
        val redacted = LogRedactor.redact(cardNumber)
        assertThat(redacted).doesNotContain(cardNumber)
        assertThat(redacted).doesNotContain("1234")
    }

    @Test
    fun `l'affichage partiel ne revele que les derniers caracteres`() {
        val masked = LogRedactor.maskKeepingSuffix(cardNumber)
        assertThat(masked).endsWith("3456")
        assertThat(masked).doesNotContain("123456789012")
    }

    @Test
    fun `une valeur trop courte n'est pas revelee du tout`() {
        assertThat(LogRedactor.maskKeepingSuffix("12345")).isEqualTo(LogRedactor.MASK)
    }

    @Test
    fun `un PIN n'est jamais revele meme partiellement`() {
        assertThat(LogRedactor.maskPin(pin)).isEqualTo(LogRedactor.MASK)
        assertThat(LogRedactor.maskPin(pin)).doesNotContain(pin)
    }

    @Test
    fun `le toString de CardSecrets ne contient aucune donnee sensible`() {
        val secrets = CardSecrets(
            giftCardId = "card-1",
            cardNumber = cardNumber,
            pin = pin,
            qrCodeContent = "QR-SECRET",
            barcodeContent = "BARCODE-SECRET",
        )
        val text = secrets.toString()
        assertThat(text).doesNotContain(cardNumber)
        assertThat(text).doesNotContain(pin)
        assertThat(text).doesNotContain("QR-SECRET")
        assertThat(text).doesNotContain("BARCODE-SECRET")
        assertThat(text).contains("redacted")
    }
}
