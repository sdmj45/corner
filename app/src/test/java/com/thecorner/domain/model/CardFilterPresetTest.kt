package com.thecorner.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CardFilterPresetTest {

    private val today = LocalDate.of(2026, 11, 7)

    @Test
    fun `expired looks beyond the live scope`() {
        // The trap: an expired card is archived-like, so a LIVE scope returns
        // nothing however the status filter is set.
        val query = CardFilterPreset.EXPIRED.toQuery(today)
        assertEquals(CardScope.ALL, query.scope)
        assertEquals(setOf(CardStatus.EXPIRED), query.statuses)
    }

    @Test
    fun `empty looks beyond the live scope too`() {
        val query = CardFilterPreset.EMPTY.toQuery(today)
        assertEquals(CardScope.ALL, query.scope)
        assertEquals(setOf(CardStatus.EMPTY), query.statuses)
    }

    @Test
    fun `expiring soon uses the same window as the counter`() {
        val query = CardFilterPreset.EXPIRING_SOON.toQuery(today, expiringWindowDays = 30L)
        assertEquals(today.plusDays(30), query.expiringBefore)
    }

    @Test
    fun `every preset but ALL actually filters something`() {
        // A tile that opens an unfiltered list is the bug this exists to fix.
        CardFilterPreset.entries.filter { it != CardFilterPreset.ALL }.forEach { preset ->
            val query = preset.toQuery(today)
            assertTrue(
                "$preset filters nothing",
                query.isFiltered || query.scope != CardScope.ALL,
            )
        }
    }

    @Test
    fun `an unknown route value falls back to showing everything`() {
        assertEquals(CardFilterPreset.ALL, CardFilterPreset.fromRoute("n'importe quoi"))
        assertEquals(CardFilterPreset.ALL, CardFilterPreset.fromRoute(null))
        assertEquals(CardFilterPreset.EXPIRED, CardFilterPreset.fromRoute("EXPIRED"))
    }
}
