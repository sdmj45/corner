package com.thecorner.domain.ocr

import com.thecorner.domain.model.ocr.ExtractionConfidence
import com.thecorner.domain.model.ocr.ScannedCode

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

    /**
     * 24 chiffres, et non 19.
     *
     * Valeur corrigée d'après un bon Carrefour réel, dont le code fait
     * 23 chiffres. La borne précédente venait d'une supposition calquée sur les
     * cartes bancaires ; les bons cadeaux français vont nettement plus loin.
     */
    private const val MAX_DIGITS = 24

    private val labels = listOf(
        "numero de carte",
        "n° de carte",
        "no de carte",
        "numero carte",
        "card number",
        "code carte",
        "code du bon",
        "reference",
        "numero",
        // « Code : » tout court est la forme la plus répandue sur les bons
        // cadeaux français. Sans étiquette de longueur suffisante le PIN ne
        // risque rien : il fait quatre chiffres, loin du minimum de douze.
        "code",
        "n°",
        "card no",
    )

    private val excluded = listOf("telephone", "tel.", "siret", "code postal")

    /**
     * Mention monétaire sur la ligne : c'est un montant, pas un numéro.
     *
     * Le test porte sur une frontière de mot, sinon « Carrefour », « Valeur » ou
     * « meilleur » feraient écarter des lignes parfaitement valides.
     */
    private val currencyMention =
        Regex("€|(?<!\\p{L})eur(?:os?)?\\b", RegexOption.IGNORE_CASE)

    /**
     * Suite de chiffres éventuellement séparés par espaces, tirets ou points.
     *
     * Les ancres de part et d'autre sont essentielles : sans elles, une suite de
     * 27 chiffres verrait ses 24 premiers acceptés comme un numéro valide. Une
     * suite trop longue doit être rejetée **entièrement**, pas tronquée.
     */
    private val digitGroup = Regex("(?<!\\d)\\d(?:[ \\u00A0\\u202F\\-.]?\\d){11,23}(?!\\d)")

    private val datePattern = Regex("\\b\\d{1,2}[/\\-.]\\d{1,2}[/\\-.]\\d{2,4}\\b")

    /**
     * Uses the content of a scanned code as the card number, when it plausibly
     * is one.
     *
     * On most French gift vouchers the barcode or QR code encodes exactly the
     * number printed next to it. When text recognition missed that number
     * (glare, framing, font), or when there is no printed text at all because
     * the user scanned the code live, this is the only source available.
     *
     * Deliberately conservative: only an all-digit payload of a plausible
     * length is accepted. A QR code holding a URL, a JSON payload or a signed
     * token is rejected rather than offered as a card number, because a wrong
     * number is worse than an empty field — the user would trust it and
     * discover at the till that it does not work.
     *
     * Offered at medium confidence: true most of the time, not always, and the
     * UI must invite the user to check.
     */
    fun fromScannedCode(code: ScannedCode?): CredentialMatch? {
        val value = code?.value?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (!value.all(Char::isDigit)) return null
        if (value.length !in MIN_DIGITS..MAX_DIGITS) return null
        return CredentialMatch(
            value = value,
            confidence = ExtractionConfidence.MEDIUM,
            sourceText = if (code!!.format.isTwoDimensional) "qr-code" else "barcode",
        )
    }

    fun detect(lines: List<String>, normalizedLines: List<String>): CredentialMatch? {
        var best: Pair<Int, CredentialMatch>? = null

        lines.forEachIndexed { index, rawLine ->
            val normalized = normalizedLines.getOrElse(index) { rawLine.lowercase() }
            if (excluded.any { normalized.contains(it) }) return@forEachIndexed
            if (currencyMention.containsMatchIn(normalized)) return@forEachIndexed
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
        // Longueurs les plus courantes sur les bons et cartes cadeaux français.
        if (digitCount in 16..24) score += 10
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
