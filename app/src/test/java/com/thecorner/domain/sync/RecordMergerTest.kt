package com.thecorner.domain.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.Instant

class RecordMergerTest {

    private val t0 = Instant.parse("2026-11-06T10:00:00Z")

    private fun stamp(version: Long, at: Instant = t0, by: String = "alice") =
        SyncStamp(version = version, updatedAt = at, updatedBy = by)

    // --- Garantie principale : jamais d'écrasement par une version antérieure ---

    @Test
    fun `an older remote version never overwrites a newer local one`() {
        val outcome = RecordMerger.merge(local = stamp(8), remote = stamp(4))
        assertEquals(MergeOutcome.KEEP_LOCAL, outcome)
    }

    @Test
    fun `a newer remote version replaces an older local one`() {
        val outcome = RecordMerger.merge(local = stamp(4), remote = stamp(8))
        assertEquals(MergeOutcome.TAKE_REMOTE, outcome)
    }

    @Test
    fun `the version counter outranks the clock`() {
        // Appareil distant en avance de version, mais horloge en retard d'un jour.
        val local = stamp(version = 2, at = t0.plusSeconds(86_400))
        val remote = stamp(version = 3, at = t0)
        assertEquals(MergeOutcome.TAKE_REMOTE, RecordMerger.merge(local, remote))
    }

    // --- Départage à version égale ---

    @Test
    fun `at equal version the later timestamp wins`() {
        val local = stamp(version = 5, at = t0)
        val remote = stamp(version = 5, at = t0.plusSeconds(60))
        assertEquals(MergeOutcome.TAKE_REMOTE, RecordMerger.merge(local, remote))
    }

    @Test
    fun `a perfectly simultaneous edit is still resolved, never left undecided`() {
        val local = stamp(version = 5, at = t0, by = "alice")
        val remote = stamp(version = 5, at = t0, by = "bob")
        val outcome = RecordMerger.merge(local, remote)
        assertNotEquals(MergeOutcome.ALREADY_IDENTICAL, outcome)
        assertEquals(MergeOutcome.TAKE_REMOTE, outcome)
    }

    // --- Convergence : tous les appareils désignent le même gagnant ---

    @Test
    fun `the decision is symmetric, so devices cannot diverge`() {
        val stamps = listOf(
            stamp(version = 1, at = t0, by = "alice"),
            stamp(version = 1, at = t0, by = "bob"),
            stamp(version = 1, at = t0.plusSeconds(30), by = "alice"),
            stamp(version = 2, at = t0, by = "alice"),
            stamp(version = 2, at = t0.minusSeconds(999), by = "carol"),
            stamp(version = 7, at = t0.plusSeconds(5), by = "bob"),
        )
        for (a in stamps) {
            for (b in stamps) {
                val forward = RecordMerger.merge(local = a, remote = b)
                val backward = RecordMerger.merge(local = b, remote = a)
                val winnerForward = if (forward == MergeOutcome.KEEP_LOCAL) a else b
                val winnerBackward = if (backward == MergeOutcome.KEEP_LOCAL) b else a
                assertEquals(
                    "les deux appareils doivent retenir la même copie pour $a vs $b",
                    winnerForward,
                    winnerBackward,
                )
            }
        }
    }

    @Test
    fun `an identical stamp requires no write`() {
        val same = stamp(version = 3, at = t0, by = "alice")
        assertEquals(MergeOutcome.ALREADY_IDENTICAL, RecordMerger.merge(same, same.copy()))
    }

    // --- Enregistrements absents d'un côté ---

    @Test
    fun `a record unknown locally is downloaded`() {
        assertEquals(MergeOutcome.TAKE_REMOTE, RecordMerger.merge(local = null, remote = stamp(1)))
    }

    @Test
    fun `a record unknown remotely is kept and will be uploaded`() {
        assertEquals(MergeOutcome.KEEP_LOCAL, RecordMerger.merge(local = stamp(1), remote = null))
    }

    @Test
    fun `two absences are not a conflict`() {
        assertEquals(MergeOutcome.ALREADY_IDENTICAL, RecordMerger.merge(null, null))
    }

    // --- Scénario familial réel ---

    @Test
    fun `an offline member who edited five times wins over a single online edit`() {
        // Alice hors ligne : 3 -> 8. Bob en ligne : 3 -> 4.
        val alice = stamp(version = 8, at = t0.plusSeconds(600), by = "alice")
        val bob = stamp(version = 4, at = t0.plusSeconds(1_200), by = "bob")
        // Bob a écrit plus tard, mais Alice a plus de modifications accumulées.
        assertEquals(MergeOutcome.KEEP_LOCAL, RecordMerger.merge(local = alice, remote = bob))
        assertEquals(MergeOutcome.TAKE_REMOTE, RecordMerger.merge(local = bob, remote = alice))
    }
}
