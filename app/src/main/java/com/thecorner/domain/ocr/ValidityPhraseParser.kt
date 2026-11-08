package com.thecorner.domain.ocr

import com.thecorner.domain.model.ValidityRule
import com.thecorner.domain.model.ocr.ExtractionConfidence
import java.time.LocalDate

/** Règle de validité déduite d'une phrase, avec la phrase d'origine. */
data class ValidityMatch(
    val rule: ValidityRule,
    val confidence: ExtractionConfidence,
    val sourceText: String,
)

/**
 * Interprétation des mentions de validité en français.
 *
 * Les trois formes citées dans le cahier des charges sont couvertes :
 *
 * | Mention imprimée                      | Règle déduite                      |
 * |---------------------------------------|------------------------------------|
 * | « Valable jusqu'au 31/12/2027 »       | `FixedDate(2027-12-31)`            |
 * | « Valable 12 mois après activation »  | `MonthsAfterActivation(12)`        |
 * | « Validité permanente »               | `Permanent`                        |
 *
 * Nuance assumée : « valable 12 mois à compter de la date d'achat » est aussi
 * ramené à [ValidityRule.MonthsAfterActivation], le modèle n'ayant qu'un seul
 * point de départ relatif. La phrase d'origine est conservée telle quelle dans
 * la fiche, et l'utilisateur renseigne la date d'achat comme date d'activation.
 *
 * En l'absence de toute mention exploitable, la fonction retourne `null` : le
 * champ reste vide et l'utilisateur est invité à le compléter. **Aucune date
 * n'est inventée.**
 */
object ValidityPhraseParser {

    private val permanentPhrases = listOf(
        "validite permanente",
        "validite illimitee",
        "sans limite de validite",
        "sans date d'expiration",
        "sans date de validite",
        "pas de date d'expiration",
        "sans expiration",
        "n'expire pas",
        "valable sans limite",
        "duree illimitee",
    )

    private val expiryKeywords = listOf(
        "valable jusqu",
        "valide jusqu",
        "utiliser avant",
        "a utiliser avant",
        "date d'expiration",
        "date limite",
        "expire le",
        "expiration",
        "jusqu'au",
        "echeance",
    )

    private val monthsPattern = Regex(
        "(\\d{1,3})\\s*mois",
    )
    private val yearsPattern = Regex(
        "(\\d{1,2})\\s*an(?:s|nees?)?\\b",
    )

    /** Indices qu'une durée est relative à un évènement (activation, achat…). */
    private val relativeMarkers = listOf(
        "activation",
        "a compter",
        "apres",
        "suivant",
        "date d'achat",
        "achat",
        "emission",
        "souscription",
    )

    /**
     * @param normalizedLines lignes déjà normalisées (minuscules, sans accents).
     * @param today date du jour, utilisée uniquement pour écarter les dates passées
     *   lors de la recherche de repli.
     */
    fun parse(normalizedLines: List<String>, today: LocalDate): ValidityMatch? {
        // 1. Mention explicite de validité permanente : la plus fiable.
        normalizedLines.forEach { line ->
            permanentPhrases.firstOrNull { line.contains(it) }?.let {
                return ValidityMatch(ValidityRule.Permanent, ExtractionConfidence.HIGH, line.trim())
            }
        }

        // 2. An explicit date printed on the card.
        //
        // Ahead of any relative rule, and deliberately. A voucher shows its
        // own date in large type and repeats a generic "valid 12 months from
        // activation" in the small print; the printed date is the one already
        // worked out, needs no activation date to be usable, and cannot be
        // computed wrongly. Taking the relative rule first made a Bricomarché
        // card expire on a date of our own invention while the correct one —
        // 24/10/2027 — was printed right there.
        normalizedLines.forEach { line ->
            if (expiryKeywords.none { line.contains(it) }) return@forEach
            FrenchDateParser.findAll(line).maxByOrNull { it.date }?.let { match ->
                return ValidityMatch(
                    ValidityRule.FixedDate(match.date),
                    ExtractionConfidence.HIGH,
                    line.trim(),
                )
            }
        }

        // 3. Relative duration ("12 months after activation"), used only when
        //    no date was printed.
        normalizedLines.forEach { line ->
            if (relativeMarkers.none { line.contains(it) }) return@forEach
            monthsPattern.find(line)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 1..600 }
                ?.let {
                    return ValidityMatch(
                        ValidityRule.MonthsAfterActivation(it),
                        ExtractionConfidence.HIGH,
                        line.trim(),
                    )
                }
            yearsPattern.find(line)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 1..50 }
                ?.let {
                    return ValidityMatch(
                        ValidityRule.MonthsAfterActivation(it * 12),
                        ExtractionConfidence.HIGH,
                        line.trim(),
                    )
                }
        }

        // 4. Relative duration with no explicit marker: "valable 12 mois".
        normalizedLines.forEach { line ->
            if (!line.contains("valab") && !line.contains("validite")) return@forEach
            monthsPattern.find(line)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 1..600 }
                ?.let {
                    return ValidityMatch(
                        ValidityRule.MonthsAfterActivation(it),
                        ExtractionConfidence.MEDIUM,
                        line.trim(),
                    )
                }
        }

        // 5. Repli : la date future la plus lointaine du document. Confiance basse,
        //    car rien ne garantit qu'il s'agisse bien d'une date d'expiration.
        val latestFuture = normalizedLines
            .flatMap { line -> FrenchDateParser.findAll(line).map { line to it } }
            .filter { (_, match) -> !match.date.isBefore(today) }
            .maxByOrNull { (_, match) -> match.date }

        return latestFuture?.let { (line, match) ->
            ValidityMatch(
                ValidityRule.FixedDate(match.date),
                ExtractionConfidence.LOW,
                line.trim(),
            )
        }
    }

    /** Phrase de validité brute à conserver dans la fiche, si elle existe. */
    fun findDescription(lines: List<String>, normalizedLines: List<String>): String? {
        val index = normalizedLines.indexOfFirst { line ->
            permanentPhrases.any { line.contains(it) } ||
                expiryKeywords.any { line.contains(it) } ||
                (line.contains("valab") && monthsPattern.containsMatchIn(line))
        }
        return index.takeIf { it >= 0 }?.let { lines[it].trim() }
    }
}
