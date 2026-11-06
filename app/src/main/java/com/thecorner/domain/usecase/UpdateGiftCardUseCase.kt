package com.thecorner.domain.usecase

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.CardSecrets
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.repository.CardSecretsRepository
import com.thecorner.domain.repository.GiftCardRepository
import javax.inject.Inject

/**
 * Met à jour les métadonnées d'une carte, et éventuellement ses identifiants
 * confidentiels.
 *
 * Le solde n'est volontairement pas modifiable ici : toute évolution du solde passe
 * par [UpdateBalanceUseCase] afin de garantir qu'une transaction est systématiquement
 * journalisée. Modifier la valeur faciale est en revanche autorisé (correction d'une
 * erreur de saisie ou d'OCR).
 */
class UpdateGiftCardUseCase @Inject constructor(
    private val giftCardRepository: GiftCardRepository,
    private val secretsRepository: CardSecretsRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(
        card: GiftCard,
        /** Null = ne pas toucher aux identifiants confidentiels existants. */
        secrets: CardSecrets? = null,
    ): DomainResult<GiftCard> {
        val existing = giftCardRepository.getCard(card.id)
            ?: return DomainResult.Failure(DomainError.CardNotFound)

        if (card.merchantName.isBlank()) {
            return DomainResult.Failure(DomainError.MerchantNameRequired)
        }
        if (card.originalAmount.isNegative) {
            return DomainResult.Failure(DomainError.InvalidAmount)
        }
        if (card.originalAmount.currency != existing.remainingBalance.currency) {
            return DomainResult.Failure(DomainError.CurrencyMismatch)
        }

        val availability = if (secrets != null) {
            when (val stored = secretsRepository.store(secrets.copy(giftCardId = card.id))) {
                is DomainResult.Failure -> return stored
                is DomainResult.Success -> stored.value
            }
        } else {
            existing.credentials
        }

        val merged = card.copy(
            // Champs non modifiables par cet appel : solde, statut, horodatage de création.
            remainingBalance = existing.remainingBalance,
            status = existing.status,
            createdAt = existing.createdAt,
            archivedAt = existing.archivedAt,
            credentials = availability,
            version = existing.version + 1,
            updatedAt = clock.now(),
        )
        return giftCardRepository.updateCardMetadata(merged)
    }
}
