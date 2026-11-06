package com.thecorner.data.repository

import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.domain.model.TransactionType

/**
 * Projection du solde à partir du journal des transactions.
 *
 * Deux sémantiques coexistent volontairement, car elles correspondent à deux
 * réalités différentes :
 *
 * - **Mouvements relatifs** (USAGE, RELOAD, DEPLETION) : on applique la variation.
 *   C'est ce qui permet de fusionner correctement deux saisies concurrentes.
 *   Exemple : solde 100 €, le membre A enregistre une dépense de 35 € et le membre B
 *   une dépense de 20 € pendant qu'ils sont hors ligne. Après synchronisation, le
 *   solde vaut 45 € — les deux dépenses ont bien eu lieu. Une simple règle
 *   « la dernière écriture gagne » aurait perdu l'une des deux.
 *
 * - **Relevés absolus** (INITIAL, MERCHANT_CONFIRMATION, CORRECTION) : on impose la
 *   valeur. Un solde confirmé par le site officiel du marchand, ou une correction
 *   explicite de l'utilisateur, fait autorité sur tout ce qui précède.
 *
 * Le solde projeté ne descend jamais sous zéro.
 */
object BalanceProjection {

    private val absoluteTypes = setOf(
        TransactionType.INITIAL,
        TransactionType.MERCHANT_CONFIRMATION,
        TransactionType.CORRECTION,
    )

    fun isAbsolute(type: TransactionType): Boolean = type in absoluteTypes

    /**
     * @param chronological transactions triées du plus ancien au plus récent.
     *
     * Le point de départ est le `previousBalance` de la première transaction, et
     * non zéro. Dans le fonctionnement nominal cela revient au même, puisque la
     * première transaction est une INITIAL partant de zéro. Mais si le journal est
     * incomplet — fiche importée, reprise partielle de synchronisation — le solde
     * reste cohérent au lieu de repartir de zéro et d'effacer la valeur réelle de
     * la carte.
     */
    fun compute(
        chronological: List<GiftCardTransaction>,
        currency: CurrencyCode,
    ): Money {
        var balance = chronological.firstOrNull()
            ?.previousBalance
            ?.takeIf { it.currency == currency }
            ?: Money.zero(currency)
        chronological.forEach { transaction ->
            balance = if (isAbsolute(transaction.type)) {
                transaction.newBalance
            } else {
                balance + transaction.delta
            }
        }
        return balance.coerceAtLeastZero()
    }

    /** Horodatage du dernier mouvement réel (hors solde initial). */
    fun lastUsageMillis(chronological: List<GiftCardTransaction>): Long? =
        chronological
            .filter { it.type != TransactionType.INITIAL }
            .maxOfOrNull { it.occurredAt.toEpochMilli() }
}
