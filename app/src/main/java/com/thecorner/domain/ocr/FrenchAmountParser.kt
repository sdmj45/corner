package com.thecorner.domain.ocr

import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.Money
import java.math.BigDecimal

/** Un montant repéré dans le texte, avec le fragment qui l'a produit. */
data class AmountMatch(
    val money: Money,
    val sourceText: String,
    val startIndex: Int,
)

/**
 * Repérage des montants dans un texte français.
 *
 * Formes réellement rencontrées sur les cartes et tickets français :
 * `50€`, `50 €`, `50,00 €`, `€50`, `EUR 50`, `50 euros`, `1 234,56 €`,
 * et l'espace fine insécable que beaucoup de polices insèrent avant le symbole.
 *
 * Choix délibéré : un nombre **sans** symbole monétaire n'est jamais considéré
 * comme un montant. Une carte contient des dates, des numéros, des codes
 * postaux — en déduire un montant produirait surtout des erreurs.
 */
object FrenchAmountParser {

    // Séparateurs de milliers tels que produits par l'OCR : espace, espace
    // insécable, espace fine insécable, point.
    private const val THOUSANDS = "[ \\u00A0\\u202F.]"
    private const val NUMBER = "\\d{1,3}(?:$THOUSANDS\\d{3})+|\\d+"
    private const val CENTS = "(?:[.,]\\d{1,2})?"
    /**
     * Le symbole, ou le code ISO / le mot « euro » **non précédé d'une lettre**.
     *
     * Cette précaution n'est pas théorique : « Valeur » se termine par « eur ».
     * Sans elle, « Valeur 150 € » produit deux montants (un faux « eur 150 » et
     * le vrai), et « Valeur : 12 mois » invente un montant de 12 €. Le mot
     * figure sur quasiment toutes les cartes cadeaux françaises.
     *
     * La forme collée reste acceptée : dans « 50EUR », le « E » suit un chiffre
     * et non une lettre.
     */
    private const val CURRENCY = "(?:€|(?<!\\p{L})EUR\\b|(?<!\\p{L})euros?\\b)"

    /** « 50,00 € » — le symbole suit le nombre. */
    private val suffixed = Regex(
        "(?<![\\d.,])($NUMBER)($CENTS)\\s*$CURRENCY",
        RegexOption.IGNORE_CASE,
    )

    /** « € 50,00 » — le symbole précède le nombre. */
    private val prefixed = Regex(
        "$CURRENCY\\s*($NUMBER)($CENTS)(?![\\d])",
        RegexOption.IGNORE_CASE,
    )

    fun findAll(text: String, currency: CurrencyCode = CurrencyCode.EUR): List<AmountMatch> {
        val found = mutableListOf<AmountMatch>()
        val consumed = mutableSetOf<Int>()

        listOf(suffixed, prefixed).forEach { regex ->
            regex.findAll(text).forEach { match ->
                if (match.range.first in consumed) return@forEach
                toMoney(match.groupValues[1], match.groupValues[2], currency)?.let { money ->
                    found += AmountMatch(
                        money = money,
                        sourceText = match.value.trim(),
                        startIndex = match.range.first,
                    )
                    match.range.forEach(consumed::add)
                }
            }
        }
        return found.sortedBy { it.startIndex }
    }

    fun findFirst(text: String, currency: CurrencyCode = CurrencyCode.EUR): AmountMatch? =
        findAll(text, currency).firstOrNull()

    private fun toMoney(
        integerPart: String,
        decimalPart: String,
        currency: CurrencyCode,
    ): Money? {
        val integers = integerPart.filter { it.isDigit() }
        if (integers.isEmpty()) return null
        val decimals = decimalPart.trimStart('.', ',').let {
            when (it.length) {
                0 -> "00"
                1 -> it + "0"
                else -> it.take(2)
            }
        }
        return runCatching {
            Money.ofMajor(BigDecimal("$integers.$decimals"), currency)
        }.getOrNull()
    }
}
