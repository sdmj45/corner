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
    val recentlyAdded: List<GiftCard> = emptyList(),
    val recentlyUsed: List<GiftCard> = emptyList(),
) {
    val totalConsumed: Money
        get() = (totalOriginalValue - totalRemainingBalance).coerceAtLeastZero()

    val hasAnyCard: Boolean
        get() = activeCardCount + expiredCount + emptyCount + archivedCount > 0
}
