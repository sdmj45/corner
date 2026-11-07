package com.thecorner.domain.ocr

import com.thecorner.domain.model.ocr.ExtractionConfidence
import com.thecorner.domain.model.ocr.ScannedCode
import com.thecorner.domain.model.ocr.ScannedCodeFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A scanned code used as the card number.
 *
 * This path existed for linear barcodes but not for QR codes, so a voucher
 * carrying only a QR code produced no number at all. From the user's seat that
 * looked like a complete failure to recognise the card, even though the code
 * had been captured and stored.
 */
class ScannedCodeAsCardNumberTest {

    private fun qr(value: String) = ScannedCode(ScannedCodeFormat.QR_CODE, value)
    private fun ean(value: String) = ScannedCode(ScannedCodeFormat.EAN_13, value)

    @Test
    fun `a QR code holding only digits is offered as the card number`() {
        val match = CardNumberDetector.fromScannedCode(qr("12345678901234567890123"))
        assertNotNull(match)
        assertEquals("12345678901234567890123", match!!.value)
    }

    @Test
    fun `a linear barcode holding only digits is offered as the card number`() {
        assertEquals("4972118800034", CardNumberDetector.fromScannedCode(ean("4972118800034"))?.value)
    }

    @Test
    fun `the source says which kind of code it came from`() {
        assertEquals("qr-code", CardNumberDetector.fromScannedCode(qr("123456789012"))?.sourceText)
        assertEquals("barcode", CardNumberDetector.fromScannedCode(ean("123456789012"))?.sourceText)
    }

    @Test
    fun `it is never offered at high confidence`() {
        // Usually right, not always: the UI must invite the user to check.
        assertEquals(
            ExtractionConfidence.MEDIUM,
            CardNumberDetector.fromScannedCode(qr("123456789012"))?.confidence,
        )
    }

    // --- Refusals: a wrong number is worse than an empty field ---

    @Test
    fun `a QR code holding a URL is refused`() {
        assertNull(CardNumberDetector.fromScannedCode(qr("https://carte.example.fr/c/1234567890123")))
    }

    @Test
    fun `a QR code holding a signed token is refused`() {
        assertNull(CardNumberDetector.fromScannedCode(qr("eyJhbGciOiJIUzI1NiJ9.e30.abc")))
    }

    @Test
    fun `a payload with separators is refused`() {
        // Trusting this would store a number the till cannot read back.
        assertNull(CardNumberDetector.fromScannedCode(qr("1234-5678-9012-3456")))
    }

    @Test
    fun `a payload that is too short is refused`() {
        assertNull(CardNumberDetector.fromScannedCode(qr("12345678901")))
    }

    @Test
    fun `a payload that is too long is refused`() {
        assertNull(CardNumberDetector.fromScannedCode(qr("1".repeat(25))))
    }

    @Test
    fun `an empty payload is refused`() {
        assertNull(CardNumberDetector.fromScannedCode(qr("")))
        assertNull(CardNumberDetector.fromScannedCode(qr("   ")))
    }

    @Test
    fun `no code at all is refused`() {
        assertNull(CardNumberDetector.fromScannedCode(null))
    }

    @Test
    fun `surrounding whitespace does not prevent recognition`() {
        assertEquals("123456789012", CardNumberDetector.fromScannedCode(qr("  123456789012  "))?.value)
    }
}
