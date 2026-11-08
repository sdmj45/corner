package com.thecorner.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.thecorner.data.local.entity.GiftCardTransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GiftCardTransactionDao {

    /**
     * IGNORE et non REPLACE : rejouer une transaction déjà connue (reprise de
     * synchronisation, nouvelle tentative réseau) ne doit jamais la dupliquer ni
     * écraser la version enregistrée. L'écriture est ainsi idempotente.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoring(transaction: GiftCardTransactionEntity): Long

    /**
     * Removes one row.
     *
     * The only deletion the ledger allows, and it is restricted to rows this
     * device has not yet published: once a row has reached the family, the
     * server refuses to delete it and another member may already hold it.
     * Correcting those means adding a reversal, not rewriting history.
     */
    @Query("DELETE FROM gift_card_transactions WHERE id = :id AND syncState != 'SYNCED'")
    suspend fun deleteUnsyncedById(id: String): Int

    /** Counterpart of `GiftCardDao.reassignFamily` for the ledger. */
    @Query(
        """
        UPDATE gift_card_transactions
        SET familyId = :newFamilyId, syncState = 'PENDING'
        WHERE familyId != :newFamilyId
        """,
    )
    suspend fun reassignFamily(newFamilyId: String): Int

    /** Ledger rows this device has recorded and not yet published. */
    @Query("SELECT * FROM gift_card_transactions WHERE syncState != 'SYNCED'")
    suspend fun getPendingTransactions(): List<GiftCardTransactionEntity>

    @Query("SELECT COUNT(*) FROM gift_card_transactions WHERE syncState != 'SYNCED'")
    fun observePendingCount(): Flow<Int>

    /**
     * A ledger row is immutable, so being published is all that can change
     * about it — no version guard is needed here.
     */
    @Query("UPDATE gift_card_transactions SET syncState = 'SYNCED' WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("SELECT * FROM gift_card_transactions WHERE id = :id")
    suspend fun getById(id: String): GiftCardTransactionEntity?

    @Query(
        """
        SELECT * FROM gift_card_transactions
        WHERE giftCardId = :giftCardId
        ORDER BY occurredAt DESC, recordedAt DESC
        """,
    )
    fun observeForCard(giftCardId: String): Flow<List<GiftCardTransactionEntity>>

    @Query(
        """
        SELECT * FROM gift_card_transactions
        WHERE giftCardId = :giftCardId
        ORDER BY occurredAt ASC, recordedAt ASC
        """,
    )
    suspend fun getForCardChronological(giftCardId: String): List<GiftCardTransactionEntity>

    @Query(
        """
        SELECT * FROM gift_card_transactions
        ORDER BY occurredAt DESC, recordedAt DESC
        LIMIT :limit
        """,
    )
    fun observeRecent(limit: Int): Flow<List<GiftCardTransactionEntity>>

    @Query(
        """
        SELECT MAX(occurredAt) FROM gift_card_transactions
        WHERE giftCardId = :giftCardId AND type != 'INITIAL'
        """,
    )
    suspend fun lastUsageAt(giftCardId: String): Long?
}
