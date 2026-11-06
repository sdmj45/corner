package com.thecorner.domain.model

import com.thecorner.core.utils.Money
import java.time.Instant

/** Nature d'un mouvement de solde. */
enum class TransactionType {
    /** Solde initial à la création de la fiche. */
    INITIAL,

    /** Dépense : le solde diminue. */
    USAGE,

    /** Rechargement : le solde augmente. */
    RELOAD,

    /** Correction d'une erreur de saisie antérieure. */
    CORRECTION,

    /** Alignement sur un solde confirmé par le site officiel du marchand. */
    MERCHANT_CONFIRMATION,

    /** Mise à zéro constatée (carte épuisée). */
    DEPLETION,
}

/** Qui ou quoi est à l'origine du mouvement. */
enum class TransactionSource {
    MANUAL,
    OCR,
    MERCHANT_CHECK,
    FAMILY_SYNC,
    IMPORT,
    SYSTEM,
}

/**
 * Mouvement de solde — **journal en ajout seul**.
 *
 * Décision d'architecture centrale : le solde affiché d'une carte est la projection
 * de ce journal, et non une valeur modifiée en place. Conséquences :
 *
 * 1. l'historique complet est conservé, y compris après archivage ;
 * 2. deux membres de la famille qui modifient le solde en même temps produisent
 *    deux transactions distinctes qui fusionnent, au lieu de s'écraser mutuellement ;
 * 3. toute incohérence de solde est auditable.
 *
 * Une transaction n'est jamais modifiée ni supprimée : on la corrige par une
 * nouvelle transaction de type [TransactionType.CORRECTION].
 */
data class GiftCardTransaction(
    val id: String,
    val giftCardId: String,
    val familyId: String,

    val previousBalance: Money,
    val newBalance: Money,

    val type: TransactionType,
    val source: TransactionSource,

    val occurredAt: Instant,
    val recordedAt: Instant,

    val description: String? = null,

    /**
     * Vrai si le mouvement repose sur un fait vérifié (saisie confirmée par
     * l'utilisateur, solde officiel du marchand). Un résultat non confirmé ne doit
     * jamais déclencher d'archivage automatique.
     */
    val confirmed: Boolean = true,
    val confirmationNote: String? = null,

    val syncState: SyncState = SyncState.LOCAL_ONLY,
) {
    /** Variation signée : négative pour une dépense, positive pour un rechargement. */
    val delta: Money get() = newBalance - previousBalance

    /** Montant utilisé (valeur absolue), nul si le mouvement est un crédit. */
    val amountUsed: Money
        get() = (previousBalance - newBalance).coerceAtLeastZero()

    init {
        require(previousBalance.currency == newBalance.currency) {
            "Les deux soldes d'une transaction doivent utiliser la même devise"
        }
    }
}
