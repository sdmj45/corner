package com.thecorner.fake

import com.thecorner.data.local.dao.CardTombstoneDao
import com.thecorner.data.local.entity.CardTombstoneEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory tombstone store.
 *
 * Lets a test assert the thing that actually matters about deletion: that the
 * removal was recorded for the rest of the family, and not only applied here.
 */
class FakeCardTombstoneDao : CardTombstoneDao {

    private val rows = MutableStateFlow<Map<String, CardTombstoneEntity>>(emptyMap())

    val buried: List<CardTombstoneEntity> get() = rows.value.values.toList()

    override suspend fun insertIgnoring(tombstone: CardTombstoneEntity): Long {
        if (rows.value.containsKey(tombstone.cardId)) return -1L
        rows.value = rows.value + (tombstone.cardId to tombstone)
        return 1L
    }

    override suspend fun getPending(): List<CardTombstoneEntity> =
        rows.value.values.filter { it.syncState != "SYNCED" }

    override fun observePendingCount(): Flow<Int> =
        rows.value.let { rows.map { all -> all.values.count { it.syncState != "SYNCED" } } }

    override suspend fun markSynced(cardId: String) {
        rows.value[cardId]?.let {
            rows.value = rows.value + (cardId to it.copy(syncState = "SYNCED"))
        }
    }

    override suspend fun allCardIds(): List<String> = rows.value.keys.toList()

    override suspend fun reassignFamily(newFamilyId: String): Int {
        val changed = rows.value.values.filter { it.familyId != newFamilyId }
        rows.value = rows.value + changed.associate { it.cardId to it.copy(familyId = newFamilyId) }
        return changed.size
    }
}
