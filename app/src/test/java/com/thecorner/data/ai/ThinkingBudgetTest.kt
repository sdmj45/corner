package com.thecorner.data.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which models may be told not to think.
 *
 * Gemini 2.5 models deliberate before answering unless told otherwise, which
 * routinely pushed a request past the read timeout on the free tier. Turning
 * that off is what makes the assistant usable — but only the Flash family
 * accepts a budget of zero, so getting this predicate wrong replaces a timeout
 * with a 400.
 */
class ThinkingBudgetTest {

    @Test
    fun `flash models may be told not to think`() {
        assertTrue(GeminiClient.supportsDisablingThinking("gemini-2.5-flash"))
        assertTrue(GeminiClient.supportsDisablingThinking("gemini-2.5-flash-lite"))
        assertTrue(GeminiClient.supportsDisablingThinking("gemini-3-flash"))
    }

    @Test
    fun `pro models are left alone, because they refuse a zero budget`() {
        assertFalse(GeminiClient.supportsDisablingThinking("gemini-2.5-pro"))
        assertFalse(GeminiClient.supportsDisablingThinking("gemini-3-pro"))
    }

    @Test
    fun `an unknown model is left alone rather than guessed at`() {
        assertFalse(GeminiClient.supportsDisablingThinking("antigravity-preview-05-2026"))
        assertFalse(GeminiClient.supportsDisablingThinking(""))
    }

    @Test
    fun `the check ignores letter case`() {
        assertTrue(GeminiClient.supportsDisablingThinking("Gemini-2.5-FLASH"))
    }
}
