package com.thecorner.domain.usecase

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.DashboardSummary
import com.thecorner.domain.model.ExpirationStatus
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.model.GiftCardSort
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.repository.TransactionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * Agrégats du tableau de bord, calculés **exclusivement** à partir de la base locale.
 *
 * Les totaux ne portent que sur la devise de référence : mélanger des devises dans
 * un même total serait faux. Les cartes dans une autre devise sont comptées mais
 * pas additionnées (le modèle reste prêt pour une conversion ultérieure).
 */
class GetDashboardSummaryUseCase @Inject constructor(
    private val giftCardRepository: GiftCardRepository,
    private val transactionRepository: TransactionRepository,
    private val clock: AppClock,
) {

    operator fun invoke(
        expiringWithinDays: Long = DEFAULT_EXPIRING_WINDOW_DAYS,
        referenceCurrency: CurrencyCode = CurrencyCode.DEFAULT,
        recentLimit: Int = DEFAULT_RECENT_LIMIT,
    ): Flow<DashboardSummary> {
        val allCards = giftCardRepository.observeCards(
            GiftCardQuery(scope = CardScope.ALL, sort = GiftCardSort.CREATED_DESC),
        )
        val recentTransactions = transactionRepository.observeRecentTransactions(
            limit = recentLimit * 4,
        )

        return combine(allCards, recentTransactions) { cards, transactions ->
            val today = clock.today()

            // Une seule définition de « expirée », partagée par les compteurs et
            // par les listes.
            //
            // Le champ `status` en base ne bascule qu'au passage quotidien du
            // travail d'entretien : s'y fier ici afficherait « 0 expirée » alors
            // que la liste, qui calcule l'expiration à la volée, en montre une.
            // Un compteur qui contredit ce qu'on a sous les yeux détruit la
            // confiance dans tous les autres chiffres de l'écran.
            val expirationByCard = cards.associate { it.id to it.expirationStatus(today) }

            fun isExpired(card: GiftCard): Boolean =
                card.status == CardStatus.EXPIRED ||
                    (card.status.isLive && expirationByCard[card.id]?.isExpired == true)

            // « Solde disponible » : le solde d'une carte expirée ne l'est plus.
            val spendable = cards.filter { it.status.isLive && !isExpired(it) }
            val sameCurrency = spendable.filter { it.currency == referenceCurrency }

            val totalOriginal = sameCurrency.fold(Money.zero(referenceCurrency)) { acc, card ->
                acc + card.originalAmount
            }
            val totalRemaining = sameCurrency.fold(Money.zero(referenceCurrency)) { acc, card ->
                acc + card.remainingBalance
            }

            var expiringSoon = 0
            var indeterminate = 0
            spendable.forEach { card ->
                when (val status = expirationByCard[card.id]) {
                    is ExpirationStatus.ExpiresOn ->
                        if (status.isWithin(expiringWithinDays)) expiringSoon++

                    is ExpirationStatus.Indeterminate -> indeterminate++
                    else -> Unit
                }
            }

            val usedCardIds = transactions
                .asSequence()
                .filter { it.type != com.thecorner.domain.model.TransactionType.INITIAL }
                .map { it.giftCardId }
                .distinct()
                .take(recentLimit)
                .toList()
            val byId: Map<String, GiftCard> = cards.associateBy { it.id }

            DashboardSummary(
                currency = referenceCurrency,
                totalOriginalValue = totalOriginal,
                totalRemainingBalance = totalRemaining,
                activeCardCount = cards.count { it.status == CardStatus.ACTIVE && !isExpired(it) },
                expiringSoonCount = expiringSoon,
                expiredCount = cards.count(::isExpired),
                emptyCount = cards.count { it.status == CardStatus.EMPTY },
                archivedCount = cards.count { it.status == CardStatus.ARCHIVED },
                indeterminateExpirationCount = indeterminate,
                // Only spendable cards, soonest expiry first. A card with
                // no determinable date goes last rather than being dropped:
                // it still holds money and still has to be visible.
                cardsByExpiration = spendable.sortedWith(
                    compareBy(nullsLast()) { card ->
                        (expirationByCard[card.id] as? ExpirationStatus.ExpiresOn)?.date
                    },
                ),
            )
        }
    }

    companion object {
        const val DEFAULT_EXPIRING_WINDOW_DAYS = 30L
        const val DEFAULT_RECENT_LIMIT = 5
    }
}
