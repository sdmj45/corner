package com.thecorner.fake

import com.thecorner.domain.model.SyncState
import com.thecorner.core.utils.Money
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.data.repository.BalanceProjection
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.CardSecrets
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.CredentialAvailability
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.domain.repository.CardImageRepository
import com.thecorner.domain.repository.CardSecretsRepository
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.repository.TransactionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.time.Instant

/**
 * Dépôts en mémoire pour les tests.
 *
 * Ils reproduisent fidèlement les invariants de l'implémentation réelle — en
 * particulier le fait que le solde est **recalculé depuis le journal** à chaque
 * ajout de transaction — afin que les tests valident le vrai comportement métier
 * et pas une simplification.
 */
class FakeGiftCardRepository : GiftCardRepository {

    val cards = MutableStateFlow<Map<String, GiftCard>>(emptyMap())

    /** Si vrai, toute écriture échoue : sert à tester les chemins d'erreur. */
    var failWrites: Boolean = false

    override fun observeCards(query: GiftCardQuery): Flow<List<GiftCard>> =
        cards.map { map ->
            map.values.filter { card ->
                when (query.scope) {
                    CardScope.LIVE -> card.status.isLive
                    CardScope.ARCHIVED -> card.status.isArchivedLike
                    CardScope.ALL -> true
                }
            }.sortedBy { it.createdAt }
        }

    override fun observeCard(id: String): Flow<GiftCard?> = cards.map { it[id] }

    override suspend fun getCard(id: String): GiftCard? = cards.value[id]

    override suspend fun getCardsByIds(ids: Collection<String>): List<GiftCard> =
        ids.mapNotNull { cards.value[it] }

    override suspend fun getEmptiedCards(): List<GiftCard> =
        cards.value.values.filter { it.status == CardStatus.EMPTY }

    override suspend fun getLiveCards(): List<GiftCard> =
        cards.value.values.filter { it.status.isLive }

    override suspend fun createCard(card: GiftCard): DomainResult<GiftCard> {
        if (failWrites) return DomainResult.Failure(DomainError.Unexpected(IllegalStateException()))
        cards.value = cards.value + (card.id to card)
        return DomainResult.Success(card)
    }

    override suspend fun updateCardMetadata(card: GiftCard): DomainResult<GiftCard> {
        if (failWrites) return DomainResult.Failure(DomainError.Unexpected(IllegalStateException()))
        val existing = cards.value[card.id] ?: return DomainResult.Failure(DomainError.CardNotFound)
        val merged = card.copy(
            remainingBalance = existing.remainingBalance,
            credentials = card.credentials,
        )
        cards.value = cards.value + (card.id to merged)
        return DomainResult.Success(merged)
    }

    override suspend fun setStatus(
        id: String,
        status: CardStatus,
        archivedAt: Instant?,
        updatedAt: Instant,
    ): DomainResult<Unit> {
        if (failWrites) return DomainResult.Failure(DomainError.Unexpected(IllegalStateException()))
        val existing = cards.value[id] ?: return DomainResult.Failure(DomainError.CardNotFound)
        cards.value = cards.value + (
            id to existing.copy(
                status = status,
                archivedAt = archivedAt,
                updatedAt = updatedAt,
                version = existing.version + 1,
            )
            )
        return DomainResult.Success(Unit)
    }

    override suspend fun deleteCard(id: String): DomainResult<Unit> {
        if (!cards.value.containsKey(id)) return DomainResult.Failure(DomainError.CardNotFound)
        cards.value = cards.value - id
        return DomainResult.Success(Unit)
    }

    override fun observeDistinctOwnerIds(): Flow<List<String>> =
        cards.map { map -> map.values.mapNotNull { it.ownerMemberId }.distinct().sorted() }

    override fun observeDistinctMerchants(): Flow<List<String>> =
        cards.map { map -> map.values.map { it.merchantName }.distinct().sorted() }

    fun put(card: GiftCard) {
        cards.value = cards.value + (card.id to card)
    }
}

class FakeTransactionRepository(
    private val giftCardRepository: FakeGiftCardRepository,
) : TransactionRepository {

    val ledger = MutableStateFlow<List<GiftCardTransaction>>(emptyList())

    override fun observeTransactions(giftCardId: String): Flow<List<GiftCardTransaction>> =
        ledger.map { list ->
            list.filter { it.giftCardId == giftCardId }.sortedByDescending { it.occurredAt }
        }

    override fun observeRecentTransactions(limit: Int): Flow<List<GiftCardTransaction>> =
        ledger.map { list -> list.sortedByDescending { it.occurredAt }.take(limit) }

    override suspend fun getTransactions(giftCardId: String): List<GiftCardTransaction> =
        ledger.value.filter { it.giftCardId == giftCardId }.sortedBy { it.occurredAt }

    override suspend fun getTransaction(transactionId: String): GiftCardTransaction? =
        ledger.value.firstOrNull { it.id == transactionId }

    /** Mirrors the real rule: only an unpublished row can actually go. */
    override suspend fun removeUnpublishedTransaction(
        transactionId: String,
    ): DomainResult<Boolean> {
        val row = ledger.value.firstOrNull { it.id == transactionId }
            ?: return DomainResult.Failure(DomainError.TransactionNotFound)
        if (row.syncState == SyncState.SYNCED) return DomainResult.Success(false)
        ledger.value = ledger.value - row
        recomputeBalance(row.giftCardId)
        return DomainResult.Success(true)
    }

    override suspend fun balanceWithout(
        giftCardId: String,
        transactionId: String,
    ): DomainResult<Money> {
        val card = giftCardRepository.getCard(giftCardId)
            ?: return DomainResult.Failure(DomainError.CardNotFound)
        val remaining = getTransactions(giftCardId).filterNot { it.id == transactionId }
        return DomainResult.Success(
            BalanceProjection.compute(remaining, card.originalAmount.currency),
        )
    }

    override suspend fun appendTransaction(
        transaction: GiftCardTransaction,
    ): DomainResult<GiftCardTransaction> {
        val card = giftCardRepository.getCard(transaction.giftCardId)
            ?: return DomainResult.Failure(DomainError.CardNotFound)

        // Idempotence : un identifiant déjà présent n'est pas réinséré.
        if (ledger.value.any { it.id == transaction.id }) {
            return DomainResult.Success(ledger.value.first { it.id == transaction.id })
        }
        ledger.value = ledger.value + transaction

        val chronological = getTransactions(transaction.giftCardId)
        val balance = BalanceProjection.compute(chronological, card.originalAmount.currency)
        giftCardRepository.put(
            card.copy(
                remainingBalance = balance,
                updatedAt = transaction.recordedAt,
                version = card.version + 1,
            ),
        )
        return DomainResult.Success(transaction)
    }

    override suspend fun recomputeBalance(giftCardId: String): DomainResult<Unit> {
        val card = giftCardRepository.getCard(giftCardId)
            ?: return DomainResult.Failure(DomainError.CardNotFound)
        val ledger = getTransactions(giftCardId)
        // Mirrors the real rule: an empty ledger leaves the balance alone.
        if (ledger.isEmpty()) return DomainResult.Success(Unit)
        val balance = BalanceProjection.compute(
            ledger,
            card.originalAmount.currency,
        )
        giftCardRepository.put(card.copy(remainingBalance = balance))
        return DomainResult.Success(Unit)
    }
}

/**
 * Dépôt d'identifiants en mémoire, avec un « chiffrement » simulé.
 *
 * Le but n'est pas de tester la cryptographie (impossible hors d'un appareil muni
 * d'un Keystore) mais de vérifier que les valeurs en clair ne transitent que par
 * ce dépôt et que la disponibilité est correctement dérivée.
 */
class FakeCardSecretsRepository : CardSecretsRepository {

    private val storage = mutableMapOf<String, CardSecrets>()
    var failReveal: Boolean = false

    override suspend fun availability(giftCardId: String): CredentialAvailability =
        storage[giftCardId]?.availability ?: CredentialAvailability.NONE

    override suspend fun reveal(giftCardId: String): DomainResult<CardSecrets> {
        if (failReveal) return DomainResult.Failure(DomainError.Unexpected(IllegalStateException()))
        return DomainResult.Success(storage[giftCardId] ?: CardSecrets(giftCardId))
    }

    override suspend fun store(secrets: CardSecrets): DomainResult<CredentialAvailability> {
        storage[secrets.giftCardId] = secrets
        return DomainResult.Success(secrets.availability)
    }

    override suspend fun delete(giftCardId: String): DomainResult<Unit> {
        storage.remove(giftCardId)
        return DomainResult.Success(Unit)
    }
}

/**
 * Stockage d'images en mémoire.
 *
 * Permet de vérifier qu'une suppression de carte emporte bien son image source,
 * sans toucher au système de fichiers.
 */
class FakeCardImageRepository : CardImageRepository {

    private val stored = mutableMapOf<String, String>()
    var failStore: Boolean = false

    override suspend fun store(sourceUri: String): DomainResult<String> {
        if (failStore) return DomainResult.Failure(DomainError.ImageUnreadable)
        val reference = "image-${stored.size + 1}.jpg"
        stored[reference] = sourceUri
        return DomainResult.Success(reference)
    }

    override suspend fun resolve(reference: String): String? = stored[reference]

    override suspend fun delete(reference: String): DomainResult<Unit> {
        stored.remove(reference)
        return DomainResult.Success(Unit)
    }

    fun contains(reference: String): Boolean = stored.containsKey(reference)

    fun count(): Int = stored.size
}
