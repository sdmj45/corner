package com.thecorner.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiModelChooserTest {

    @Test
    fun `prefers flash over pro`() {
        val picked = AiModelChooser.pickDefault(listOf("gemini-2.5-pro", "gemini-2.5-flash"))
        assertEquals("gemini-2.5-flash", picked)
    }

    @Test
    fun `prefers flash-lite over full flash`() {
        // Not a capability judgement. On the free tier the heavier model is
        // the one everyone queues for: it answers 503 while lite answers.
        // Translating a question into a structured query needs neither.
        val picked = AiModelChooser.pickDefault(listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"))
        assertEquals("gemini-2.5-flash-lite", picked)
    }

    @Test
    fun `prefers a lite model even when a newer heavy one exists`() {
        // The case that actually broke: the newest flash was selected, and it
        // was precisely the congested one.
        val picked = AiModelChooser.pickDefault(
            listOf("gemini-3.8-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro"),
        )
        assertEquals("gemini-2.5-flash-lite", picked)
    }

    @Test
    fun `prefers the highest version number, not alphabetical order`() {
        val picked = AiModelChooser.pickDefault(
            listOf("gemini-10-flash", "gemini-2.5-flash", "gemini-3-flash"),
        )
        assertEquals("gemini-10-flash", picked)
    }

    @Test
    fun `prefers a stable release over a preview of the same family`() {
        val picked = AiModelChooser.pickDefault(
            listOf("gemini-3-flash-preview-11-2026", "gemini-3-flash"),
        )
        assertEquals("gemini-3-flash", picked)
    }

    @Test
    fun `falls back to a preview when nothing stable is offered`() {
        val picked = AiModelChooser.pickDefault(listOf("gemini-4-flash-preview"))
        assertEquals("gemini-4-flash-preview", picked)
    }

    @Test
    fun `ignores models that cannot answer a text question`() {
        val picked = AiModelChooser.pickDefault(
            listOf("text-embedding-004", "imagen-4.0-generate", "gemini-2.5-flash-tts"),
        )
        assertNull(picked)
    }

    @Test
    fun `prefers the shortest identifier when everything else ties`() {
        val picked = AiModelChooser.pickDefault(
            listOf("gemini-3-flash-latest-002", "gemini-3-flash"),
        )
        assertEquals("gemini-3-flash", picked)
    }

    @Test
    fun `returns null for an empty catalogue`() {
        assertNull(AiModelChooser.pickDefault(emptyList()))
    }

    @Test
    fun `keeps a usable model even when the naming convention is unknown`() {
        val picked = AiModelChooser.pickDefault(listOf("some-future-model"))
        assertEquals("some-future-model", picked)
    }
}
