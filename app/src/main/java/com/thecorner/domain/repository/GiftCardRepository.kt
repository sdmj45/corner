package com.thecorner.domain.repository

import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.GiftCardQuery
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * Accès aux métadonnées publiques des cartes.
 *
 * Le repository ne manipule jamais d'identifiant confidentiel en clair : ceux-ci
 * passent exclusivement par [CardSecretsRepository].
 */
interface GiftCardRepository {

    fun observeCards(query: GiftCardQuery): Flow<List<GiftCard>>

    fun observeCard(id: String): Flow<GiftCard?>

    suspend fun getCard(id: String): GiftCard?

    suspend fun getCardsByIds(ids: Collection<String>): List<GiftCard>

    /** Toutes les cartes non archivées, pour les traitements planifiés. */
    suspend fun getLiveCards(): List<GiftCard>

    /**
     * Cards archived as spent, whatever their balance says.
     *
     * Needed to undo a wrong archival: a card classified as empty is out of
     * every ordinary list, so nothing would ever look at it again.
     */
    suspend fun getEmptiedCards(): List<GiftCard>

    /** Insère la carte et sa transaction INITIAL de manière atomique. */
    suspend fun createCard(card: GiftCard): DomainResult<GiftCard>

    /**
     * Met à jour les métadonnées. Ne touche jamais au solde : celui-ci ne change
     * que par l'ajout d'une transaction (voir [TransactionRepository]).
     */
    suspend fun updateCardMetadata(card: GiftCard): DomainResult<GiftCard>

    suspend fun setStatus(
        id: String,
        status: CardStatus,
        archivedAt: Instant?,
        updatedAt: Instant,
    ): DomainResult<Unit>

    /** Suppression définitive. Réservée à une action utilisateur explicite et confirmée. */
    suspend fun deleteCard(id: String): DomainResult<Unit>

    fun observeDistinctOwnerIds(): Flow<List<String>>

    fun observeDistinctMerchants(): Flow<List<String>>
}
