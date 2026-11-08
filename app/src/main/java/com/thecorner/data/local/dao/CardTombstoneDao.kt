package com.thecorner.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.thecorner.data.local.entity.CardTombstoneEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CardTombstoneDao {

    /**
     * Ignores an identifier already buried. Deleting the same card twice, on
     * two devices, is normal and must not be an error.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoring(tombstone: CardTombstoneEntity): Long

    @Query("SELECT * FROM card_tombstones WHERE syncState != 'SYNCED'")
    suspend fun getPending(): List<CardTombstoneEntity>

    @Query("SELECT COUNT(*) FROM card_tombstones WHERE syncState != 'SYNCED'")
    fun observePendingCount(): Flow<Int>

    @Query("UPDATE card_tombstones SET syncState = 'SYNCED' WHERE cardId = :cardId")
    suspend fun markSynced(cardId: String)

    @Query("SELECT cardId FROM card_tombstones")
    suspend fun allCardIds(): List<String>

    @Query("UPDATE card_tombstones SET familyId = :newFamilyId WHERE familyId != :newFamilyId")
    suspend fun reassignFamily(newFamilyId: String): Int
}
