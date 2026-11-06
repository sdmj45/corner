package com.thecorner.domain.usecase

import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.CardSecrets
import com.thecorner.domain.repository.CardSecretsRepository
import javax.inject.Inject

/**
 * Déchiffre les identifiants d'une carte pour affichage immédiat.
 *
 * L'authentification de l'utilisateur est effectuée par la couche présentation
 * (BiometricPrompt) **avant** l'appel : ce cas d'usage suppose l'autorisation
 * déjà obtenue et se contente de l'accès chiffré.
 */
class RevealCardSecretsUseCase @Inject constructor(
    private val secretsRepository: CardSecretsRepository,
) {
    suspend operator fun invoke(giftCardId: String): DomainResult<CardSecrets> =
        secretsRepository.reveal(giftCardId)
}
