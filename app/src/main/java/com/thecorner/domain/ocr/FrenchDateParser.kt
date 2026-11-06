package com.thecorner.domain.ocr

import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth

/** Une date repérée dans le texte. */
data class DateMatch(
    val date: LocalDate,
    val sourceText: String,
    val startIndex: Int,
    /** Vrai si seuls le mois et l'année étaient écrits (fin de mois retenue). */
    val wasMonthOnly: Boolean = false,
)

/**
 * Repérage des dates dans un texte français.
 *
 * Formes couvertes : `31/12/2027`, `31-12-2027`, `31.12.2027`, `31/12/27`,
 * `31 décembre 2027`, `1er janvier 2028`, et `12/2027` (mois seul).
 *
 * Deux règles importantes :
 *
 * - l'ordre est **toujours** jour/mois/année. En France `03/04/2027` est le
 *   3 avril, jamais le 4 mars. Interpréter à l'américaine donnerait une date
 *   fausse de plusieurs mois sur une carte cadeau ;
 * - `12/2027` (mois seul) est résolu au **dernier jour du mois**, car une carte
 *   portant « 12/2027 » reste utilisable jusqu'au 31 décembre.
 */
object FrenchDateParser {

    private val monthNames = mapOf(
        "janvier" to 1, "janv" to 1, "jan" to 1,
        "fevrier" to 2, "fev" to 2, "fevr" to 2,
        "mars" to 3, "mar" to 3,
        "avril" to 4, "avr" to 4,
        "mai" to 5,
        "juin" to 6,
        "juillet" to 7, "juil" to 7, "jul" to 7,
        "aout" to 8, "aou" to 8,
        "septembre" to 9, "sept" to 9, "sep" to 9,
        "octobre" to 10, "oct" to 10,
        "novembre" to 11, "nov" to 11,
        "decembre" to 12, "dec" to 12,
    )

    private val numericDate = Regex("\\b(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4}|\\d{2})\\b")

    private val textualDate = Regex(
        "\\b(\\d{1,2})\\s*(?:er)?\\s+(${monthNames.keys.joinToString("|")})\\.?\\s+(\\d{4})\\b",
    )

    private val monthYear = Regex("(?<![\\d/\\-.])(0?[1-9]|1[0-2])[/\\-](\\d{4})(?![\\d/\\-.])")

    /**
     * @param normalizedText texte déjà passé par
     *   [com.thecorner.core.utils.TextNormalizer] (minuscules, sans accents).
     */
    fun findAll(normalizedText: String): List<DateMatch> {
        val results = mutableListOf<DateMatch>()
        val consumed = mutableSetOf<Int>()

        fun claim(range: IntRange): Boolean {
            if (range.any { it in consumed }) return false
            range.forEach(consumed::add)
            return true
        }

        textualDate.findAll(normalizedText).forEach { m ->
            val month = monthNames[m.groupValues[2]] ?: return@forEach
            buildDate(m.groupValues[1].toInt(), month, m.groupValues[3].toInt())?.let { date ->
                if (claim(m.range)) {
                    results += DateMatch(date, m.value.trim(), m.range.first)
                }
            }
        }

        numericDate.findAll(normalizedText).forEach { m ->
            val year = normalizeYear(m.groupValues[3])
            buildDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), year)?.let { date ->
                if (claim(m.range)) {
                    results += DateMatch(date, m.value.trim(), m.range.first)
                }
            }
        }

        monthYear.findAll(normalizedText).forEach { m ->
            val month = m.groupValues[1].toInt()
            val year = m.groupValues[2].toInt()
            runCatching { YearMonth.of(year, month).atEndOfMonth() }.getOrNull()?.let { date ->
                if (claim(m.range)) {
                    results += DateMatch(date, m.value.trim(), m.range.first, wasMonthOnly = true)
                }
            }
        }

        return results.sortedBy { it.startIndex }
    }

    fun findFirst(normalizedText: String): DateMatch? = findAll(normalizedText).firstOrNull()

    private fun normalizeYear(raw: String): Int {
        val value = raw.toInt()
        // Une carte cadeau n'a jamais une date d'expiration au siècle dernier :
        // un millésime sur deux chiffres est systématiquement 20xx.
        return if (raw.length == 2) 2000 + value else value
    }

    private fun buildDate(day: Int, month: Int, year: Int): LocalDate? = try {
        LocalDate.of(year, month, day)
    } catch (_: DateTimeException) {
        null
    }
}
