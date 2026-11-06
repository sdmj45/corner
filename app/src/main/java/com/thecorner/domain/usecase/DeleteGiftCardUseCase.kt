package com.thecorner.domain.usecase

import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.flatMap
import com.thecorner.domain.repository.CardImageRepository
import com.thecorner.domain.repository.CardSecretsRepository
import com.thecorner.domain.repository.GiftCardRepository
import javax.inject.Inject

/**
 * Suppression définitive d'une carte, de ses identifiants chiffrés et de son
 * historique.
 *
 * Opération irréversible, réservée à une confirmation explicite de l'utilisateur.
 * L'archivage ([ArchiveCardUseCase]) doit toujours être proposé en premier.
 */
class DeleteGiftCardUseCase @Inject constructor(
    private val giftCardRepository: GiftCardRepository,
    private val secretsRepository: CardSecretsRepository,
    private val imageRepository: CardImageRepository,
) {
    suspend operator fun invoke(giftCardId: String): DomainResult<Unit> {
        val card = giftCardRepository.getCard(giftCardId)
            ?: return DomainResult.Failure(DomainError.CardNotFound)

        // L'image source part avec la fiche : la conserver reviendrait à laisser
        // une capture d'écran de carte cadeau orpheline sur l'appareil.
        card.imageReference?.let { imageRepository.delete(it) }

        return secretsRepository.delete(giftCardId)
            .flatMap { giftCardRepository.deleteCard(giftCardId) }
    }
}
