package com.thecorner.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import com.thecorner.data.local.entity.GiftCardEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GiftCardDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(card: GiftCardEntity)

    /**
     * Reassigns every card to a new family.
     *
     * Run once, when this device creates or joins a family: until then the
     * cards carry a locally generated family identifier. Without this they
     * would stay invisible to the rest of the family, and the security rules
     * would reject them because their familyId would not match the path.
     *
     * Also marks them as pending, so the next sync uploads them.
     */
    @Query(
        """
        UPDATE gift_cards
        SET familyId = :newFamilyId, syncState = 'PENDING'
        WHERE familyId != :newFamilyId
        """,
    )
    suspend fun reassignFamily(newFamilyId: String): Int

    /** Cards this device has changed and not yet published. */
    @Query("SELECT * FROM gift_cards WHERE syncState != 'SYNCED'")
    suspend fun getPendingCards(): List<GiftCardEntity>

    /** Identifiers present locally, to check a foreign key before inserting. */
    @Query("SELECT id FROM gift_cards")
    suspend fun allIds(): List<String>

    /** How much is waiting to be published. Drives the sync trigger. */
    @Query("SELECT COUNT(*) FROM gift_cards WHERE syncState != 'SYNCED'")
    fun observePendingCount(): Flow<Int>

    /**
     * Marks a card as published at [version].
     *
     * Guarded by the version: if the row changed again while the upload was
     * in flight, the write is left pending rather than being declared sent.
     * Losing an edit here would be invisible — it would simply never reach
     * the rest of the family.
     */
    @Query(
        """
        UPDATE gift_cards SET syncState = 'SYNCED'
        WHERE id = :id AND version = :version AND syncState != 'SYNCED'
        """,
    )
    suspend fun markSynced(id: String, version: Long): Int

    @Query("UPDATE gift_cards SET remainingBalanceMinor = :balanceMinor WHERE id = :id")
    suspend fun setProjectedBalance(id: String, balanceMinor: Long)

    @Update
    suspend fun update(card: GiftCardEntity): Int

    @Query("SELECT * FROM gift_cards WHERE id = :id")
    suspend fun getById(id: String): GiftCardEntity?

    @Query("SELECT * FROM gift_cards WHERE id = :id")
    fun observeById(id: String): Flow<GiftCardEntity?>

    @Query("SELECT * FROM gift_cards WHERE id IN (:ids)")
    suspend fun getByIds(ids: Collection<String>): List<GiftCardEntity>

    @Query("SELECT * FROM gift_cards WHERE status IN ('ACTIVE', 'INACTIVE')")
    suspend fun getLiveCards(): List<GiftCardEntity>

    @Query("SELECT * FROM gift_cards WHERE status = :status")
    suspend fun getByStatus(status: String): List<GiftCardEntity>

    @Query("DELETE FROM gift_cards WHERE id = :id")
    suspend fun deleteById(id: String): Int

    /**
     * Requête dynamique construite par
     * [com.thecorner.data.local.dao.GiftCardQueryBuilder].
     *
     * `observedEntities` garantit que le Flow est ré-émis à chaque modification de
     * la table, y compris pour les requêtes construites dynamiquement.
     */
    @RawQuery(observedEntities = [GiftCardEntity::class])
    fun observeByRawQuery(query: SupportSQLiteQuery): Flow<List<GiftCardEntity>>

    @Query(
        """
        SELECT DISTINCT ownerMemberId FROM gift_cards
        WHERE ownerMemberId IS NOT NULL AND ownerMemberId != ''
        ORDER BY ownerMemberId ASC
        """,
    )
    fun observeDistinctOwnerIds(): Flow<List<String>>

    @Query(
        """
        SELECT DISTINCT merchantName FROM gift_cards
        ORDER BY merchantNameNormalized ASC
        """,
    )
    fun observeDistinctMerchants(): Flow<List<String>>

    // --- Mise à jour du statut, sans toucher aux autres colonnes ---

    @Query(
        """
        UPDATE gift_cards
        SET status = :status,
            archivedAt = :archivedAt,
            updatedAt = :updatedAt,
            version = version + 1,
            syncState = CASE WHEN syncState = 'SYNCED' THEN 'PENDING' ELSE syncState END
        WHERE id = :id
        """,
    )
    suspend fun updateStatus(
        id: String,
        status: String,
        archivedAt: Long?,
        updatedAt: Long,
    ): Int

    // --- Projection du solde, appelée uniquement depuis le dépôt de transactions ---

    @Query(
        """
        UPDATE gift_cards
        SET remainingBalanceMinor = :balanceMinor,
            lastUsedAt = :lastUsedAt,
            updatedAt = :updatedAt,
            version = version + 1,
            syncState = CASE WHEN syncState = 'SYNCED' THEN 'PENDING' ELSE syncState END
        WHERE id = :id
        """,
    )
    suspend fun updateProjectedBalance(
        id: String,
        balanceMinor: Long,
        lastUsedAt: Long?,
        updatedAt: Long,
    ): Int

    // --- Identifiants confidentiels (enveloppes chiffrées uniquement) ---

    @Query(
        """
        UPDATE gift_cards
        SET cardNumberCipher = :cardNumberCipher,
            pinCipher = :pinCipher,
            qrCodeCipher = :qrCodeCipher,
            barcodeCipher = :barcodeCipher,
            updatedAt = :updatedAt,
            version = version + 1,
            syncState = CASE WHEN syncState = 'SYNCED' THEN 'PENDING' ELSE syncState END
        WHERE id = :id
        """,
    )
    suspend fun updateSecretCiphers(
        id: String,
        cardNumberCipher: String?,
        pinCipher: String?,
        qrCodeCipher: String?,
        barcodeCipher: String?,
        updatedAt: Long,
    ): Int
}
