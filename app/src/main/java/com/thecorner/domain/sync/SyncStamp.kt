package com.thecorner.domain.sync

import java.time.Instant

/**
 * Version metadata for a synchronisable record.
 *
 * These three fields are enough to decide, with no server and no ambiguity,
 * which of two concurrent copies must win.
 *
 * @property version monotonic counter, incremented on every local edit.
 * @property updatedAt timestamp of the edit, used only when [version] ties —
 *   a device clock is not trustworthy, so it is never the primary criterion.
 * @property updatedBy identifier of the authoring member, used as a last
 *   resort to guarantee that **every** device names the same winner.
 */
data class SyncStamp(
    val version: Long,
    val updatedAt: Instant,
    val updatedBy: String,
)

/** Merge decision for one record. */
enum class MergeOutcome {
    /** The local copy wins; the remote copy is discarded. */
    KEEP_LOCAL,

    /** The remote copy wins; it replaces the local copy. */
    TAKE_REMOTE,

    /** Both copies carry the same stamp: nothing to do. */
    ALREADY_IDENTICAL,
}
