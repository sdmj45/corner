package com.thecorner.data.repository

import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.domainCatching
import com.thecorner.data.local.dao.GiftCardDao
import com.thecorner.data.local.dao.GiftCardQueryBuilder
import com.thecorner.data.mapper.GiftCardMapper
import com.thecorner.di.IoDispatcher
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.SyncState
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.repository.GiftCardRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GiftCardRepositoryImpl @Inject constructor(
    private val dao: GiftCardDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : GiftCardRepository {

    override fun observeCards(query: GiftCardQuery): Flow<List<GiftCard>> =
        dao.observeByRawQuery(GiftCardQueryBuilder.build(query))
            .map { entities -> entities.map(GiftCardMapper::toDomain) }
            .flowOn(ioDispatcher)

    override fun observeCard(id: String): Flow<GiftCard?> =
        dao.observeById(id)
            .map { entity -> entity?.let(GiftCardMapper::toDomain) }
            .flowOn(ioDispatcher)

    override suspend fun getCard(id: String): GiftCard? = withContext(ioDispatcher) {
        dao.getById(id)?.let(GiftCardMapper::toDomain)
    }

    override suspend fun getCardsByIds(ids: Collection<String>): List<GiftCard> =
        withContext(ioDispatcher) {
            if (ids.isEmpty()) emptyList() else dao.getByIds(ids).map(GiftCardMapper::toDomain)
        }

    override suspend fun getLiveCards(): List<GiftCard> = withContext(ioDispatcher) {
        dao.getLiveCards().map(GiftCardMapper::toDomain)
    }

    override suspend fun getEmptiedCards(): List<GiftCard> = withContext(ioDispatcher) {
        dao.getByStatus(CardStatus.EMPTY.name).map(GiftCardMapper::toDomain)
    }

    override suspend fun createCard(card: GiftCard): DomainResult<GiftCard> =
        withContext(ioDispatcher) {
            domainCatching {
                // Marked for publication at the point of writing. Anything
                // the user changes locally has to reach the rest of the
                // family, and a row left as SYNCED would simply never be
                // uploaded — invisibly, with nothing to notice.
                dao.insert(GiftCardMapper.toEntity(card).copy(syncState = PENDING))
                card
            }
        }

    override suspend fun updateCardMetadata(card: GiftCard): DomainResult<GiftCard> =
        withContext(ioDispatcher) {
            val existing = dao.getById(card.id)
                ?: return@withContext DomainResult.Failure(DomainError.CardNotFound)
            domainCatching {
                dao.update(
                    GiftCardMapper.toEntity(card, existing = existing)
                        .copy(syncState = PENDING),
                )
                card
            }
        }

    override suspend fun setStatus(
        id: String,
        status: CardStatus,
        archivedAt: Instant?,
        updatedAt: Instant,
    ): DomainResult<Unit> = withContext(ioDispatcher) {
        domainCatching {
            val rows = dao.updateStatus(
                id = id,
                status = status.name,
                archivedAt = archivedAt?.toEpochMilli(),
                updatedAt = updatedAt.toEpochMilli(),
            )
            if (rows == 0) throw NoSuchElementException("Carte introuvable")
        }.let { result ->
            when (result) {
                is DomainResult.Success -> result
                is DomainResult.Failure ->
                    if ((result.error as? DomainError.Unexpected)?.cause
                        is NoSuchElementException
                    ) {
                        DomainResult.Failure(DomainError.CardNotFound)
                    } else {
                        result
                    }
            }
        }
    }

    override suspend fun deleteCard(id: String): DomainResult<Unit> = withContext(ioDispatcher) {
        domainCatching {
            val rows = dao.deleteById(id)
            if (rows == 0) throw NoSuchElementException("Carte introuvable")
        }
    }

    override fun observeDistinctOwnerIds(): Flow<List<String>> =
        dao.observeDistinctOwnerIds().flowOn(ioDispatcher)

    override fun observeDistinctMerchants(): Flow<List<String>> =
        dao.observeDistinctMerchants().flowOn(ioDispatcher)
}

/** Every local write must be published; naming it once avoids forgetting it. */
private val PENDING = SyncState.PENDING.name
