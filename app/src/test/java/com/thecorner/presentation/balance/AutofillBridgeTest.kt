package com.thecorner.presentation.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillBridgeTest {

    @Test
    fun `reads back what the page reported`() {
        // evaluateJavascript returns a JSON-encoded value, so the array
        // arrives as a quoted, escaped string.
        val raw = "\"[{\\\"index\\\":0,\\\"type\\\":\\\"text\\\",\\\"name\\\":\\\"numeroCarte\\\"," +
            "\\\"id\\\":\\\"\\\",\\\"placeholder\\\":\\\"\\\",\\\"label\\\":\\\"Numero\\\"," +
            "\\\"maxLength\\\":19}]\""
        val fields = AutofillBridge.parseFields(raw)

        assertEquals(1, fields.size)
        assertEquals("numeroCarte", fields[0].name)
        assertEquals(19, fields[0].maxLength)
    }

    @Test
    fun `an unreadable answer fills nothing rather than guessing`() {
        assertTrue(AutofillBridge.parseFields(null).isEmpty())
        assertTrue(AutofillBridge.parseFields("").isEmpty())
        assertTrue(AutofillBridge.parseFields("null").isEmpty())
        assertTrue(AutofillBridge.parseFields("pas du json").isEmpty())
    }

    @Test
    fun `a quote in the value cannot break out of the script`() {
        // The value comes from an encrypted credential, but it is still
        // user data going into generated code.
        val js = AutofillBridge.fillJs(0, "12'34\\56")
        assertTrue(js.contains("\\'"))
        assertTrue(js.contains("\\\\"))
    }

    @Test
    fun `filling targets the index the reading reported`() {
        assertTrue(AutofillBridge.fillJs(3, "1234").contains("querySelectorAll('input')[3]"))
    }
}
