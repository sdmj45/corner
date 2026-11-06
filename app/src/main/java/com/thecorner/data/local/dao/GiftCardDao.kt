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
