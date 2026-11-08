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
    /** Cards spent down to nothing, archived as EMPTY. */
    val emptiedArchived: List<String> = emptyList(),
    /** Cards wrongly filed as spent that were put back in circulation. */
    val restored: List<String> = emptyList(),
    val skippedIndeterminate: List<String> = emptyList(),
    val failures: List<String> = emptyList(),
) {
    val changedCount: Int get() = expiredArchived.size + emptiedArchived.size + restored.size
    val hasChanges: Boolean get() = changedCount > 0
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
        val emptied = mutableListOf<String>()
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

            // A card spent down to nothing also leaves the active list.
            //
            // The condition is narrower than "balance is zero". A card whose
            // face value was never recorded also reads as zero, and that is
            // not a spent card — it is an unknown one, the ordinary state
            // right after scanning something that does not print its amount.
            // Archiving those would hide cards that still hold money.
            if (card.remainingBalance.isZero &&
                card.originalAmount.isPositive &&
                card.status != CardStatus.EMPTY &&
                card.status != CardStatus.EXPIRED
            ) {
                val result = repository.setStatus(
                    id = card.id,
                    status = CardStatus.EMPTY,
                    archivedAt = now,
                    updatedAt = now,
                )
                when (result) {
                    is DomainResult.Success -> emptied += card.id
                    is DomainResult.Failure -> failures += card.id
                }
            }
        }

        // A card holding money is not spent, whatever its status says.
        //
        // This undoes a wrong archival rather than preventing one. A balance
        // briefly recomputed as zero — an empty ledger used to produce that —
        // filed the card as spent, and fixing the balance afterwards left the
        // status behind: the card held money and sat under "used up", visible
        // nowhere else.
        //
        // The rule earns its place beyond that repair: reloading a spent card
        // should bring it back by itself, with nobody having to notice.
        val restored = mutableListOf<String>()
        repository.getEmptiedCards().forEach { card ->
            if (!card.remainingBalance.isPositive) return@forEach
            if (card.expirationStatus(today).isExpired) return@forEach

            val result = repository.setStatus(
                id = card.id,
                status = CardStatus.ACTIVE,
                archivedAt = null,
                updatedAt = now,
            )
            when (result) {
                is DomainResult.Success -> restored += card.id
                is DomainResult.Failure -> failures += card.id
            }
        }

        return AutoArchiveReport(
            expiredArchived = expired,
            emptiedArchived = emptied,
            restored = restored,
            skippedIndeterminate = indeterminate,
            failures = failures,
        )
    }
}
