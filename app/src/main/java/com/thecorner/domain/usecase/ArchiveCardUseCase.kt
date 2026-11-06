package com.thecorner.domain.usecase

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.repository.GiftCardRepository
import javax.inject.Inject

/**
 * Archivage manuel d'une carte.
 *
 * L'archivage ne supprime rien : la fiche et tout son historique de transactions
 * restent consultables, et la carte peut être restaurée.
 */
class ArchiveCardUseCase @Inject constructor(
    private val repository: GiftCardRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(giftCardId: String): DomainResult<Unit> {
        val card = repository.getCard(giftCardId)
            ?: return DomainResult.Failure(DomainError.CardNotFound)
        if (card.status == CardStatus.ARCHIVED) {
            return DomainResult.Failure(DomainError.CardAlreadyArchived)
        }
        val now = clock.now()
        return repository.setStatus(
            id = giftCardId,
            status = CardStatus.ARCHIVED,
            archivedAt = now,
            updatedAt = now,
        )
    }
}

/**
 * Restauration d'une carte archivée, expirée ou épuisée.
 *
 * Le statut rétabli dépend des faits : une carte dont la date d'expiration est
 * toujours dépassée ne peut pas redevenir ACTIVE ; l'utilisateur doit d'abord
 * corriger la date. L'application ne ment pas sur l'état réel d'une carte.
 */
class RestoreCardUseCase @Inject constructor(
    private val repository: GiftCardRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(giftCardId: String): DomainResult<CardStatus> {
        val card = repository.getCard(giftCardId)
            ?: return DomainResult.Failure(DomainError.CardNotFound)
        if (card.status == CardStatus.ACTIVE || card.status == CardStatus.INACTIVE) {
            return DomainResult.Failure(DomainError.CardNotArchived)
        }

        val today = clock.today()
        val restoredStatus = when {
            card.expirationStatus(today).isExpired -> CardStatus.EXPIRED
            card.remainingBalance.isZero -> CardStatus.EMPTY
            else -> CardStatus.ACTIVE
        }
        if (restoredStatus == card.status) {
            // Rien à restaurer : le fait qui a provoqué l'archivage est toujours vrai.
            return DomainResult.Failure(DomainError.CardNotArchived)
        }

        val now = clock.now()
        return when (
            val result = repository.setStatus(
                id = giftCardId,
                status = restoredStatus,
                archivedAt = if (restoredStatus == CardStatus.ACTIVE) null else card.archivedAt,
                updatedAt = now,
            )
        ) {
            is DomainResult.Failure -> result
            is DomainResult.Success -> DomainResult.Success(restoredStatus)
        }
    }
}
