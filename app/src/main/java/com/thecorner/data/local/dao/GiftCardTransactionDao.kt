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
