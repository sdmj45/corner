package com.thecorner.domain.model

import java.time.LocalDate

/**
 * Règle de validité d'une carte, telle qu'imprimée sur le support.
 *
 * Exemples réels couverts :
 * - « Valable jusqu'au 31/12/2027 »      -> [FixedDate]
 * - « Valable 12 mois après activation » -> [MonthsAfterActivation]
 * - « Validité permanente »              -> [Permanent]
 * - mention absente ou illisible          -> [Unknown]
 */
sealed interface ValidityRule {

    /** Date d'expiration imprimée explicitement. */
    data class FixedDate(val date: LocalDate) : ValidityRule

    /** Durée relative à la date d'activation. */
    data class MonthsAfterActivation(val months: Int) : ValidityRule {
        init {
            require(months > 0) { "La durée de validité doit être strictement positive" }
        }
    }

    /** Pas de date d'expiration. */
    data object Permanent : ValidityRule

    /**
     * Règle inconnue. L'application ne devine jamais : elle demande à l'utilisateur.
     */
    data object Unknown : ValidityRule

    companion object {
        /** Sérialisation stable pour la base de données (indépendante des noms Kotlin). */
        fun encode(rule: ValidityRule): String = when (rule) {
            is FixedDate -> "FIXED_DATE:${rule.date}"
            is MonthsAfterActivation -> "MONTHS_AFTER_ACTIVATION:${rule.months}"
            Permanent -> "PERMANENT"
            Unknown -> "UNKNOWN"
        }

        fun decode(raw: String?): ValidityRule {
            if (raw.isNullOrBlank()) return Unknown
            val marker = raw.substringBefore(':')
            val payload = raw.substringAfter(':', missingDelimiterValue = "")
            return when (marker) {
                "FIXED_DATE" -> runCatching { FixedDate(LocalDate.parse(payload)) }
                    .getOrDefault(Unknown)

                "MONTHS_AFTER_ACTIVATION" -> payload.toIntOrNull()
                    ?.takeIf { it > 0 }
                    ?.let { MonthsAfterActivation(it) }
                    ?: Unknown

                "PERMANENT" -> Permanent
                else -> Unknown
            }
        }
    }
}
