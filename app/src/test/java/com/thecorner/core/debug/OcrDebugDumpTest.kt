package com.thecorner.core.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * This text is meant to be pasted into a message, so what it must not contain
 * matters more than what it does.
 */
class OcrDebugDumpTest {

    @Test
    fun `a card number never survives`() {
        val out = OcrDebugDump.redact("Votre code : 5002816018973013620600")
        assertFalse(out.contains("5002816018973013620600"))
        assertTrue(out.contains("chiffres"))
    }

    @Test
    fun `a spaced card number never survives either`() {
        val out = OcrDebugDump.redact("N° de carte: 7000 0525 0951 2923")
        assertFalse(out.contains("7000"))
    }

    @Test
    fun `a PIN never survives`() {
        assertFalse(OcrDebugDump.redact("Code PIN : 0055").contains("0055"))
        assertFalse(OcrDebugDump.redact("PIN: 7537").contains("7537"))
    }

    @Test
    fun `amounts stay readable, because they are what is being diagnosed`() {
        assertEquals("51,00 €", OcrDebugDump.redact("51,00 €"))
        assertEquals("de 10€ à 150€", OcrDebugDump.redact("de 10€ à 150€"))
    }

    @Test
    fun `dates stay readable`() {
        assertEquals(
            "Valable jusqu'au 24/10/2027 inclus",
            OcrDebugDump.redact("Valable jusqu'au 24/10/2027 inclus"),
        )
    }

    @Test
    fun `line numbering shows where the text wraps`() {
        // The wrapping is the whole point: a keyword and the amount it
        // qualifies often end up on different lines.
        val out = OcrDebugDump.render(listOf("premiere", "seconde"))
        assertTrue(out.contains(" 0 | premiere"))
        assertTrue(out.contains(" 1 | seconde"))
    }
}
