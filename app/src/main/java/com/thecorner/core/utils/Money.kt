package com.thecorner.core.utils

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/**
 * Devises supportées.
 *
 * Le modèle est conçu pour accepter d'autres devises plus tard : seule l'énumération
 * doit être étendue, aucune logique métier ne suppose l'euro.
 */
enum class CurrencyCode(val isoCode: String, val fractionDigits: Int) {
    EUR("EUR", 2),
    USD("USD", 2),
    GBP("GBP", 2),
    CHF("CHF", 2),
    CNY("CNY", 2),
    ;

    companion object {
        val DEFAULT: CurrencyCode = EUR

        fun fromIsoOrNull(iso: String?): CurrencyCode? =
            entries.firstOrNull { it.isoCode.equals(iso?.trim(), ignoreCase = true) }

        fun fromIsoOrDefault(iso: String?): CurrencyCode = fromIsoOrNull(iso) ?: DEFAULT
    }
}

/**
 * Montant monétaire exact.
 *
 * Règle non négociable du projet : **aucun montant n'est jamais représenté par un Double**.
 * Les flottants binaires ne peuvent pas représenter 0,10 € exactement ; une suite
 * d'opérations produirait des soldes faux (p. ex. 100,00 - 35,00 = 64,99999999999999).
 * Tout est stocké en unités mineures (centimes) dans un [Long].
 */
data class Money(
    val minorUnits: Long,
    val currency: CurrencyCode = CurrencyCode.DEFAULT,
) : Comparable<Money> {

    val isZero: Boolean get() = minorUnits == 0L
    val isPositive: Boolean get() = minorUnits > 0L
    val isNegative: Boolean get() = minorUnits < 0L

    operator fun plus(other: Money): Money {
        requireSameCurrency(other)
        return copy(minorUnits = Math.addExact(minorUnits, other.minorUnits))
    }

    operator fun minus(other: Money): Money {
        requireSameCurrency(other)
        return copy(minorUnits = Math.subtractExact(minorUnits, other.minorUnits))
    }

    fun abs(): Money = if (minorUnits < 0) copy(minorUnits = -minorUnits) else this

    fun coerceAtLeastZero(): Money = if (minorUnits < 0) copy(minorUnits = 0L) else this

    override fun compareTo(other: Money): Int {
        requireSameCurrency(other)
        return minorUnits.compareTo(other.minorUnits)
    }

    fun toBigDecimal(): BigDecimal =
        BigDecimal.valueOf(minorUnits).movePointLeft(currency.fractionDigits)

    /** Formatage localisé (par défaut : français). */
    fun format(locale: Locale = Locale.FRANCE): String {
        val format = NumberFormat.getCurrencyInstance(locale).apply {
            this.currency = java.util.Currency.getInstance(this@Money.currency.isoCode)
            minimumFractionDigits = this@Money.currency.fractionDigits
            maximumFractionDigits = this@Money.currency.fractionDigits
        }
        return format.format(toBigDecimal())
    }

    private fun requireSameCurrency(other: Money) {
        require(currency == other.currency) {
            "Opération impossible entre devises différentes : $currency / ${other.currency}"
        }
    }

    companion object {
        fun zero(currency: CurrencyCode = CurrencyCode.DEFAULT) = Money(0L, currency)

        fun ofMinor(minorUnits: Long, currency: CurrencyCode = CurrencyCode.DEFAULT) =
            Money(minorUnits, currency)

        /** Conversion exacte depuis une valeur décimale (jamais depuis un Double). */
        fun ofMajor(major: BigDecimal, currency: CurrencyCode = CurrencyCode.DEFAULT): Money =
            Money(
                minorUnits = major.setScale(currency.fractionDigits, RoundingMode.HALF_UP)
                    .movePointRight(currency.fractionDigits)
                    .longValueExact(),
                currency = currency,
            )

        fun ofMajor(major: String, currency: CurrencyCode = CurrencyCode.DEFAULT): Money =
            ofMajor(BigDecimal(major), currency)

        /**
         * Analyse une saisie utilisateur française ou anglaise : "12,50", "12.50",
         * "1 234,56", "1.234,56", "12,50 €", "€12.50".
         * Retourne null si la saisie n'est pas interprétable sans ambiguïté.
         */
        fun parseUserInput(raw: String, currency: CurrencyCode = CurrencyCode.DEFAULT): Money? {
            val cleaned = raw.trim()
                .replace(" ", "")
                .replace(" ", "")
                .replace(" ", "")
                .replace("€", "")
                .replace("$", "")
                .replace("£", "")
                .replace("EUR", "", ignoreCase = true)
                .trim()
            if (cleaned.isEmpty()) return null

            val lastComma = cleaned.lastIndexOf(',')
            val lastDot = cleaned.lastIndexOf('.')
            val normalized = when {
                lastComma >= 0 && lastDot >= 0 ->
                    if (lastComma > lastDot) {
                        cleaned.replace(".", "").replace(',', '.')
                    } else {
                        cleaned.replace(",", "")
                    }
                lastComma >= 0 -> {
                    val decimals = cleaned.length - lastComma - 1
                    // "1,234" est ambigu : traité comme séparateur de milliers uniquement
                    // si exactement 3 chiffres suivent ET qu'il n'y a pas d'autre virgule.
                    if (decimals == 3 && cleaned.count { it == ',' } == 1 && lastComma > 0) {
                        cleaned.replace(",", "")
                    } else {
                        cleaned.replace(',', '.')
                    }
                }
                else -> cleaned
            }

            if (!normalized.matches(Regex("^-?\\d+(\\.\\d+)?$"))) return null
            return runCatching { ofMajor(BigDecimal(normalized), currency) }.getOrNull()
        }
    }
}
