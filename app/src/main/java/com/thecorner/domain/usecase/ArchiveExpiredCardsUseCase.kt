package com.thecorner.domain.usecase

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.ExpirationStatus
import com.thecorner.domain.repository.GiftCardRepository
import javax.inject.Inject

/** Compte rendu d'une passe d'archivage automatique. */
data class AutoArchiveReport(
    val expiredArchived: List<String> = emptyList(),
    val skippedIndeterminate: List<String> = emptyList(),
    val failures: List<String> = emptyList(),
) {
    val changedCount: Int get() = expiredArchived.size
    val hasChanges: Boolean get() = expiredArchived.isNotEmpty()
}

/**
 * Archivage automatique des cartes dont la date d'expiration est dépassée.
 *
 * Règles strictes :
 * - seule une **date d'expiration connue et dépassée** déclenche l'archivage ;
 * - une carte dont l'expiration est indéterminée (date d'activation manquante,
 *   règle illisible) n'est jamais archivée : elle est signalée à l'utilisateur ;
 * - un échec de vérification de solde en ligne ne passe jamais par ce code et ne
 *   peut donc provoquer aucun archivage ;
 * - rien n'est supprimé : la fiche et son historique restent intacts.
 *
 * La mise à zéro automatique du solde n'est pas effectuée : une carte expirée
 * conserve son dernier solde connu, car c'est une information historique réelle.
 */
class ArchiveExpiredCardsUseCase @Inject constructor(
    private val repository: GiftCardRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(): AutoArchiveReport {
        val today = clock.today()
        val now = clock.now()

        val expired = mutableListOf<String>()
        val indeterminate = mutableListOf<String>()
        val failures = mutableListOf<String>()

        repository.getLiveCards().forEach { card ->
            when (card.expirationStatus(today)) {
                is ExpirationStatus.Expired -> {
                    if (card.status != CardStatus.EXPIRED) {
                        val result = repository.setStatus(
                            id = card.id,
                            status = CardStatus.EXPIRED,
                            archivedAt = now,
                            updatedAt = now,
                        )
                        when (result) {
                            is DomainResult.Success -> expired += card.id
                            is DomainResult.Failure -> failures += card.id
                        }
                    }
                }

                is ExpirationStatus.Indeterminate -> indeterminate += card.id

                is ExpirationStatus.ExpiresOn,
                ExpirationStatus.NeverExpires,
                -> Unit
            }
        }

        return AutoArchiveReport(
            expiredArchived = expired,
            skippedIndeterminate = indeterminate,
            failures = failures,
        )
    }
}
