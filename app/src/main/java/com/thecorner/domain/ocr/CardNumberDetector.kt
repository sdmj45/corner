package com.thecorner.domain.ocr

import com.thecorner.domain.model.ocr.ExtractionConfidence

/** Un identifiant repéré dans le texte. */
data class CredentialMatch(
    val value: String,
    val confidence: ExtractionConfidence,
    val sourceText: String,
)

/**
 * Repérage du numéro de carte.
 *
 * Difficulté réelle : une carte cadeau contient beaucoup de suites de chiffres
 * qui n'en sont pas — dates, montants, codes postaux, numéros de téléphone,
 * numéros de magasin. Le détecteur combine donc trois signaux :
 *
 * 1. la **longueur** : un numéro de carte cadeau fait entre 12 et 19 chiffres ;
 * 2. une **étiquette** à proximité (« N° de carte », « Numéro », « Card number ») ;
 * 3. des **signaux d'exclusion** : une ligne qui contient un symbole monétaire
 *    ou qui ressemble à une date n'est pas un numéro de carte.
 *
 * En cas de doute il vaut mieux ne rien proposer : un champ vide se complète en
 * dix secondes, un mauvais numéro enregistré se découvre à la caisse.
 */
object CardNumberDetector {

    private const val MIN_DIGITS = 12
    private const val MAX_DIGITS = 19

    private val labels = listOf(
        "numero de carte",
        "n° de carte",
        "no de carte",
        "numero carte",
        "card number",
        "code carte",
        "numero",
        "n°",
        "card no",
    )

    private val excluded = listOf("€", "eur", "telephone", "tel.", "siret", "code postal")

    /** Suite de chiffres éventuellement séparés par espaces, tirets ou points. */
    private val digitGroup = Regex("\\d(?:[ \\u00A0\\u202F\\-.]?\\d){11,22}")

    private val datePattern = Regex("\\b\\d{1,2}[/\\-.]\\d{1,2}[/\\-.]\\d{2,4}\\b")

    fun detect(lines: List<String>, normalizedLines: List<String>): CredentialMatch? {
        var best: Pair<Int, CredentialMatch>? = null

        lines.forEachIndexed { index, rawLine ->
            val normalized = normalizedLines.getOrElse(index) { rawLine.lowercase() }
            if (excluded.any { normalized.contains(it) }) return@forEachIndexed
            if (datePattern.containsMatchIn(normalized)) return@forEachIndexed

            // Une étiquette peut être sur la ligne précédente (« N° de carte »
            // puis le numéro en dessous) : on regarde les deux.
            val previous = normalizedLines.getOrNull(index - 1).orEmpty()
            val labelled = labels.any { normalized.contains(it) || previous.contains(it) }

            digitGroup.findAll(rawLine).forEach { match ->
                val digits = match.value.filter(Char::isDigit)
                if (digits.length !in MIN_DIGITS..MAX_DIGITS) return@forEach

                val score = buildScore(digits.length, labelled)
                val candidate = CredentialMatch(
                    value = match.value.trim(),
                    confidence = if (labelled) {
                        ExtractionConfidence.HIGH
                    } else {
                        ExtractionConfidence.MEDIUM
                    },
                    sourceText = rawLine.trim(),
                )
                if (best == null || score > best!!.first) best = score to candidate
            }
        }
        return best?.second
    }

    private fun buildScore(digitCount: Int, labelled: Boolean): Int {
        var score = 0
        if (labelled) score += 100
        // Les longueurs les plus courantes sur les cartes cadeaux françaises.
        if (digitCount in 16..19) score += 10
        score += digitCount
        return score
    }
}

/**
 * Repérage du code PIN.
 *
 * Contrairement au numéro, un PIN n'est jamais déduit d'une simple suite de
 * chiffres : il **doit** être introduit par une étiquette. Un nombre à quatre
 * chiffres isolé sur une carte est bien plus souvent une année ou un montant
 * qu'un code secret.
 */
object PinDetector {

    private val labels = listOf(
        "code pin",
        "code secret",
        "code confidentiel",
        "code de securite",
        "cryptogramme",
        "pin",
    )

    private val digits = Regex("\\b(\\d{3,8})\\b")

    fun detect(
        lines: List<String>,
        normalizedLines: List<String>,
        excludedValue: String? = null,
    ): CredentialMatch? {
        val excludedDigits = excludedValue?.filter(Char::isDigit)

        normalizedLines.forEachIndexed { index, normalized ->
            if (labels.none { normalized.contains(it) }) return@forEachIndexed

            val rawLine = lines.getOrElse(index) { normalized }
            // Le code peut suivre l'étiquette sur la même ligne ou juste en dessous.
            val candidates = digits.findAll(rawLine).map { it.groupValues[1] } +
                digits.findAll(lines.getOrNull(index + 1).orEmpty()).map { it.groupValues[1] }

            candidates.firstOrNull { it != excludedDigits }?.let { pin ->
                return CredentialMatch(
                    value = pin,
                    confidence = ExtractionConfidence.HIGH,
                    sourceText = rawLine.trim(),
                )
            }
        }
        return null
    }
}
