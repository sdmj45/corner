package com.thecorner.domain.usecase

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.flatMap
import com.thecorner.data.local.dao.CardTombstoneDao
import com.thecorner.data.local.entity.CardTombstoneEntity
import com.thecorner.domain.model.SyncState
import com.thecorner.domain.repository.CardImageRepository
import com.thecorner.domain.repository.CardSecretsRepository
import com.thecorner.domain.repository.GiftCardRepository
import javax.inject.Inject

/**
 * Permanently deletes a card, its encrypted credentials and its history.
 *
 * Irreversible, and reserved for an explicit confirmation by the user.
 * Archiving ([ArchiveCardUseCase]) must always be offered first.
 *
 * A tombstone is recorded before anything is removed. Without it the deletion
 * would hold only on this device: the next download would bring the card back
 * from a member who had not learnt it was gone, and the card would appear to
 * refuse deletion.
 */
class DeleteGiftCardUseCase @Inject constructor(
    private val giftCardRepository: GiftCardRepository,
    private val secretsRepository: CardSecretsRepository,
    private val imageRepository: CardImageRepository,
    private val tombstoneDao: CardTombstoneDao,
    private val clock: AppClock,
) {
    suspend operator fun invoke(giftCardId: String): DomainResult<Unit> {
        val card = giftCardRepository.getCard(giftCardId)
            ?: return DomainResult.Failure(DomainError.CardNotFound)

        // L'image source part avec la fiche : la conserver reviendrait à laisser
        // une capture d'écran de carte cadeau orpheline sur l'appareil.
        card.imageReference?.let { imageRepository.delete(it) }

        // Written first, and deliberately so. A tombstone for a card that
        // somehow survives is harmless — it simply gets deleted on the next
        // round — whereas a card deleted without one comes back for everyone.
        tombstoneDao.insertIgnoring(
            CardTombstoneEntity(
                cardId = giftCardId,
                familyId = card.familyId,
                deletedAt = clock.now().toEpochMilli(),
                deletedBy = card.ownerMemberId,
                syncState = SyncState.PENDING.name,
            ),
        )

        return secretsRepository.delete(giftCardId)
            .flatMap { giftCardRepository.deleteCard(giftCardId) }
    }
}
