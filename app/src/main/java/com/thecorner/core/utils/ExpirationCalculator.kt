package com.thecorner.core.utils

import com.thecorner.domain.model.ExpirationStatus
import com.thecorner.domain.model.IndeterminateReason
import com.thecorner.domain.model.ValidityRule
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Calcul des dates d'expiration à partir des règles de validité.
 *
 * Entièrement déterministe et sans dépendance Android : la date du jour est toujours
 * injectée, ce qui rend le comportement testable et reproductible.
 *
 * Principe : une carte est expirée le lendemain de sa date d'expiration.
 * Une carte « valable jusqu'au 31/12/2027 » est donc encore utilisable le 31/12/2027.
 */
object ExpirationCalculator {

    fun resolve(
        rule: ValidityRule,
        activationDate: LocalDate?,
        today: LocalDate,
    ): ExpirationStatus = when (rule) {
        is ValidityRule.Permanent -> ExpirationStatus.NeverExpires

        is ValidityRule.Unknown ->
            ExpirationStatus.Indeterminate(IndeterminateReason.UNKNOWN_RULE)

        is ValidityRule.FixedDate -> classify(rule.date, today)

        is ValidityRule.MonthsAfterActivation -> {
            if (activationDate == null) {
                ExpirationStatus.Indeterminate(IndeterminateReason.MISSING_ACTIVATION_DATE)
            } else {
                // plusMonths gère correctement les fins de mois :
                // 31/01 + 1 mois = 28/02 (ou 29/02 en année bissextile).
                classify(activationDate.plusMonths(rule.months.toLong()), today)
            }
        }
    }

    /**
     * Date d'expiration absolue, indépendante du jour courant.
     *
     * Retourne null lorsque la carte n'expire pas ou que la date ne peut pas être
     * déterminée. Sert à alimenter la colonne dérivée utilisée pour le tri SQL.
     */
    fun resolveDate(rule: ValidityRule, activationDate: LocalDate?): LocalDate? = when (rule) {
        is ValidityRule.FixedDate -> rule.date
        is ValidityRule.MonthsAfterActivation ->
            activationDate?.plusMonths(rule.months.toLong())
        ValidityRule.Permanent, ValidityRule.Unknown -> null
    }

    private fun classify(expirationDate: LocalDate, today: LocalDate): ExpirationStatus =
        if (expirationDate.isBefore(today)) {
            ExpirationStatus.Expired(
                date = expirationDate,
                daysSinceExpiration = ChronoUnit.DAYS.between(expirationDate, today),
            )
        } else {
            ExpirationStatus.ExpiresOn(
                date = expirationDate,
                daysRemaining = ChronoUnit.DAYS.between(today, expirationDate),
            )
        }
}
