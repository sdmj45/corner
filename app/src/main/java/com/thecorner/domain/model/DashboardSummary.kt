package com.thecorner.domain.model

import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.Money

/**
 * Agrégats du tableau de bord.
 *
 * Toutes ces valeurs sont calculées par l'application à partir de la base de données
 * locale. Aucune d'elles ne provient d'une IA ou d'un service distant.
 */
data class DashboardSummary(
    val currency: CurrencyCode = CurrencyCode.DEFAULT,
    val totalOriginalValue: Money = Money.zero(),
    val totalRemainingBalance: Money = Money.zero(),
    val activeCardCount: Int = 0,
    val expiringSoonCount: Int = 0,
    val expiredCount: Int = 0,
    val emptyCount: Int = 0,
    val archivedCount: Int = 0,
    val indeterminateExpirationCount: Int = 0,
    /**
     * The usable cards, soonest to expire first.
     *
     * One list rather than "recently added" and "recently used", which
     * overlapped: the same card appeared twice, and neither ordering answered
     * the question the screen exists for — which card should I use before it
     * is too late.
     *
     * Archived, expired and emptied cards are absent. They were previously
     * included here while the card list hid them, so a card could sit on the
     * home screen after the user believed they had got rid of it.
     */
    val cardsByExpiration: List<GiftCard> = emptyList(),
) {
    val totalConsumed: Money
        get() = (totalOriginalValue - totalRemainingBalance).coerceAtLeastZero()

    val hasAnyCard: Boolean
        get() = activeCardCount + expiredCount + emptyCount + archivedCount > 0
}
