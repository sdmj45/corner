package com.thecorner.data.repository

import androidx.room.withTransaction
import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.Money
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.domainCatching
import com.thecorner.data.local.CornerDatabase
import com.thecorner.data.local.dao.GiftCardDao
import com.thecorner.data.local.dao.GiftCardTransactionDao
import com.thecorner.data.mapper.TransactionMapper
import com.thecorner.di.IoDispatcher
import com.thecorner.domain.model.SyncState
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.domain.repository.TransactionRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TransactionRepositoryImpl @Inject constructor(
    private val database: CornerDatabase,
    private val transactionDao: GiftCardTransactionDao,
    private val giftCardDao: GiftCardDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : TransactionRepository {

    override fun observeTransactions(giftCardId: String): Flow<List<GiftCardTransaction>> =
        transactionDao.observeForCard(giftCardId)
            .map { list -> list.map(TransactionMapper::toDomain) }
            .flowOn(ioDispatcher)

    override fun observeRecentTransactions(limit: Int): Flow<List<GiftCardTransaction>> =
        transactionDao.observeRecent(limit)
            .map { list -> list.map(TransactionMapper::toDomain) }
            .flowOn(ioDispatcher)

    override suspend fun getTransactions(giftCardId: String): List<GiftCardTransaction> =
        withContext(ioDispatcher) {
            transactionDao.getForCardChronological(giftCardId).map(TransactionMapper::toDomain)
        }

    /**
     * Écriture du mouvement et mise à jour du solde projeté dans une **même
     * transaction base de données** : il est impossible d'obtenir un journal et un
     * solde incohérents, même en cas d'arrêt brutal de l'application.
     *
     * L'opération est idempotente : réinsérer une transaction déjà connue (reprise
     * de synchronisation, nouvelle tentative) ne crée pas de doublon et ne modifie
     * pas le solde.
     */
    override suspend fun appendTransaction(
        transaction: GiftCardTransaction,
    ): DomainResult<GiftCardTransaction> = withContext(ioDispatcher) {
        domainCatching {
            database.withTransaction {
                val card = giftCardDao.getById(transaction.giftCardId)
                    ?: throw NoSuchElementException("Carte introuvable")

                val inserted = transactionDao.insertIgnoring(
                    TransactionMapper.toEntity(transaction)
                        .copy(syncState = SyncState.PENDING.name),
                )
                if (inserted == -1L) {
                    // Déjà présente : on renvoie la version enregistrée telle quelle.
                    return@withTransaction transactionDao.getById(transaction.id)
                        ?.let(TransactionMapper::toDomain)
                        ?: transaction
                }

                applyProjection(
                    giftCardId = transaction.giftCardId,
                    currency = CurrencyCode.fromIsoOrDefault(card.currency),
                    updatedAtMillis = transaction.recordedAt.toEpochMilli(),
                )
                transaction
            }
        }.let(::mapCardNotFound)
    }

    override suspend fun recomputeBalance(giftCardId: String): DomainResult<Unit> =
        withContext(ioDispatcher) {
            domainCatching {
                database.withTransaction {
                    val card = giftCardDao.getById(giftCardId)
                        ?: throw NoSuchElementException("Carte introuvable")
                    applyProjection(
                        giftCardId = giftCardId,
                        currency = CurrencyCode.fromIsoOrDefault(card.currency),
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                }
            }.let(::mapCardNotFound)
        }

    override suspend fun getTransaction(transactionId: String): GiftCardTransaction? =
        withContext(ioDispatcher) {
            transactionDao.getById(transactionId)?.let(TransactionMapper::toDomain)
        }

    override suspend fun removeUnpublishedTransaction(
        transactionId: String,
    ): DomainResult<Boolean> = withContext(ioDispatcher) {
        domainCatching {
            database.withTransaction {
                val row = transactionDao.getById(transactionId)
                    ?: throw NoSuchElementException("Transaction introuvable")
                val removed = transactionDao.deleteUnsyncedById(transactionId) > 0
                if (removed) {
                    val card = giftCardDao.getById(row.giftCardId)
                        ?: throw NoSuchElementException("Carte introuvable")
                    applyProjection(
                        giftCardId = row.giftCardId,
                        currency = CurrencyCode.fromIsoOrDefault(card.currency),
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                }
                removed
            }
        }.let(::mapCardNotFound)
    }

    override suspend fun balanceWithout(
        giftCardId: String,
        transactionId: String,
    ): DomainResult<Money> = withContext(ioDispatcher) {
        domainCatching {
            val card = giftCardDao.getById(giftCardId)
                ?: throw NoSuchElementException("Carte introuvable")
            val currency = CurrencyCode.fromIsoOrDefault(card.currency)
            val ledger = transactionDao.getForCardChronological(giftCardId)
                .filterNot { it.id == transactionId }
                .map(TransactionMapper::toDomain)
            BalanceProjection.compute(ledger, currency)
        }.let(::mapCardNotFound)
    }

    private suspend fun applyProjection(
        giftCardId: String,
        currency: CurrencyCode,
        updatedAtMillis: Long,
    ) {
        val ledger = transactionDao.getForCardChronological(giftCardId)
            .map(TransactionMapper::toDomain)

        // An empty ledger says nothing about the balance, so the balance is
        // left exactly as it is.
        //
        // Projecting an empty list yields zero, and writing that zero would
        // empty a card that simply has no recorded movements — a card synced
        // from another device before its ledger arrived, or one whose only
        // entry was just undone. A card wrongly shown as empty gets archived
        // and stops being used while it still holds money.
        if (ledger.isEmpty()) return

        val balance = BalanceProjection.compute(ledger, currency)
        giftCardDao.updateProjectedBalance(
            id = giftCardId,
            balanceMinor = balance.minorUnits,
            lastUsedAt = BalanceProjection.lastUsageMillis(ledger),
            updatedAt = updatedAtMillis,
        )
    }

    private fun <T> mapCardNotFound(result: DomainResult<T>): DomainResult<T> =
        if (result is DomainResult.Failure &&
            (result.error as? DomainError.Unexpected)?.cause is NoSuchElementException
        ) {
            DomainResult.Failure(DomainError.CardNotFound)
        } else {
            result
        }
}
