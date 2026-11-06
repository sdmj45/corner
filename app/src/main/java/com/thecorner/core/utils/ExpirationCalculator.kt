package com.thecorner.core.utils

import com.thecorner.domain.model.ExpirationStatus
import com.thecorner.domain.model.IndeterminateReason
import com.thecorner.domain.model.ValidityRule
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Computes expiration dates from validity rules.
 *
 * Fully deterministic and free of Android dependencies: today's date is always
 * injected, which keeps the behaviour testable and reproducible.
 *
 * Principle: a card expires the day AFTER its expiration date. A card "valid
 * until 31/12/2027" is therefore still usable on 31/12/2027.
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
                // plusMonths handles month ends correctly:
                // 31/01 + 1 month = 28/02, or 29/02 in a leap year.
                classify(activationDate.plusMonths(rule.months.toLong()), today)
            }
        }
    }

    /**
     * Absolute expiration date, independent of the current day.
     *
     * Returns null when the card does not expire, or when the date cannot be
     * determined. Feeds the derived column used for SQL sorting.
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
