package com.thecorner.domain.model

import java.time.LocalDate

/** Raison pour laquelle une date d'expiration ne peut pas être calculée. */
enum class IndeterminateReason {
    /** La règle impose une date d'activation, mais celle-ci est inconnue. */
    MISSING_ACTIVATION_DATE,

    /** Aucune règle de validité exploitable n'est enregistrée. */
    UNKNOWN_RULE,
}

/**
 * Résultat du calcul d'expiration.
 *
 * [Indeterminate] est un état de première classe : l'application préfère afficher
 * « information manquante, complétez la fiche » plutôt que d'inventer une date.
 */
sealed interface ExpirationStatus {

    data object NeverExpires : ExpirationStatus

    data class ExpiresOn(val date: LocalDate, val daysRemaining: Long) : ExpirationStatus {
        fun isWithin(days: Long): Boolean = daysRemaining <= days
    }

    data class Expired(val date: LocalDate, val daysSinceExpiration: Long) : ExpirationStatus

    data class Indeterminate(val reason: IndeterminateReason) : ExpirationStatus

    /** Date effective si elle est connue, sinon null. */
    val resolvedDate: LocalDate?
        get() = when (this) {
            is ExpiresOn -> date
            is Expired -> date
            else -> null
        }

    val isExpired: Boolean get() = this is Expired
}
