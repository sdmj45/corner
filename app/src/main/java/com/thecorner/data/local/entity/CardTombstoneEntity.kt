package com.thecorner.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Record that a card was permanently deleted.
 *
 * Without this, deletion does not survive sharing: the card disappears from
 * the device that removed it, and the next download brings it back from
 * another member who has not learnt about the deletion. From the user's seat
 * the card simply refuses to go away.
 *
 * A tombstone holds nothing of the card itself — no merchant, no amount, no
 * credential — only the fact that an identifier is gone. It is what has to be
 * propagated; the card's content specifically must not be.
 */
@Entity(tableName = "card_tombstones")
data class CardTombstoneEntity(
    @PrimaryKey val cardId: String,
    val familyId: String,
    val deletedAt: Long,
    val deletedBy: String?,
    val syncState: String,
)
