package com.thecorner.domain.sync

/**
 * Arbitrates between two concurrent copies of the same record.
 *
 * ## Main guarantee
 *
 * An older copy can never overwrite a newer one: [SyncStamp.version] is a
 * monotonic counter and the highest rank always wins. This is the single most
 * important requirement of family synchronisation.
 *
 * ## Convergence
 *
 * The decision is **deterministic and symmetric**: two devices comparing the
 * same pair of stamps necessarily name the same winner, so the family
 * converges on one state with no server arbitration. That is why
 * [SyncStamp.updatedBy] serves as the final tie-breaker — without it, two
 * strictly simultaneous edits could make devices diverge indefinitely.
 *
 * ## What this arbiter does NOT decide
 *
 * **The balance.** The balance is never copied over from a winning stamp: it
 * is a projection of the transaction ledger, which is append-only and merges
 * by plain union. Two members spending at the same time each append a row, and
 * both rows are kept. Recomputing the balance after a merge is therefore
 * mandatory; accepting the balance from a remote document would lose money on
 * the very first concurrent spend.
 *
 * ## Accepted limitation
 *
 * At the level of a metadata document the merge is "last writer wins" as a
 * whole, not field by field: if two members rename the same card offline, only
 * one name survives. No financial data is involved, because the ledger itself
 * never loses a row.
 */
object RecordMerger {

    /**
     * @param local stamp of the local copy, or null if the record does not
     *   exist yet on this device.
     * @param remote stamp of the remote copy, or null if the server does not
     *   know this record yet.
     */
    fun merge(local: SyncStamp?, remote: SyncStamp?): MergeOutcome = when {
        local == null && remote == null -> MergeOutcome.ALREADY_IDENTICAL
        local == null -> MergeOutcome.TAKE_REMOTE
        remote == null -> MergeOutcome.KEEP_LOCAL
        else -> compareStamps(local, remote)
    }

    private fun compareStamps(local: SyncStamp, remote: SyncStamp): MergeOutcome {
        if (local == remote) return MergeOutcome.ALREADY_IDENTICAL

        // 1. The monotonic counter wins: it depends on no clock.
        if (local.version != remote.version) {
            return if (local.version > remote.version) {
                MergeOutcome.KEEP_LOCAL
            } else {
                MergeOutcome.TAKE_REMOTE
            }
        }

        // 2. At equal version both copies descend from the same ancestor:
        //    the timestamp breaks the tie, imprecision accepted.
        if (local.updatedAt != remote.updatedAt) {
            return if (local.updatedAt.isAfter(remote.updatedAt)) {
                MergeOutcome.KEEP_LOCAL
            } else {
                MergeOutcome.TAKE_REMOTE
            }
        }

        // 3. Final tie-break: arbitrary, but identical on every device.
        return if (local.updatedBy > remote.updatedBy) {
            MergeOutcome.KEEP_LOCAL
        } else {
            MergeOutcome.TAKE_REMOTE
        }
    }
}
