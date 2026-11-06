package com.thecorner.domain.ocr

import com.thecorner.core.utils.Money
import com.thecorner.core.utils.TextNormalizer
import com.thecorner.domain.model.SourceType
import com.thecorner.domain.model.ocr.ExtractedField
import com.thecorner.domain.model.ocr.ExtractionConfidence
import com.thecorner.domain.model.ocr.GiftCardExtraction
import com.thecorner.domain.model.ocr.OcrDocument
import com.thecorner.domain.model.ocr.ScannedCode
import java.time.LocalDate

/**
 * Transformation d'un texte reconnu en proposition de fiche.
 *
 * Entièrement déterministe et sans dépendance Android : toute l'intelligence de
 * la phase 2 est donc testable sur JVM avec de vrais textes de cartes
 * françaises, sans appareil ni émulateur.
 *
 * Principe directeur : **ne rien proposer plutôt que proposer faux**. Chaque
 * champ non identifié avec un minimum de certitude reste `null`, et l'interface
 * demande alors explicitement à l'utilisateur de le compléter.
 */
object GiftCardTextParser {

    /** Mots indiquant que le montant qui suit est le solde restant. */
    private val remainingMarkers = listOf(
        "solde",
        "restant",
        "disponible",
        "il vous reste",
        "reste a utiliser",
        "balance",
    )

    /** Mots indiquant que le montant qui suit est la valeur faciale. */
    private val originalMarkers = listOf(
        "valeur",
        "montant",
        "valeur faciale",
        "carte cadeau de",
        "bon d'achat de",
        "cheque cadeau de",
    )

    /** Lignes qui ne peuvent pas être un nom d'enseigne. */
    private val merchantNoise = listOf(
        "carte cadeau",
        "bon d'achat",
        "cheque cadeau",
        "gift card",
        "conditions",
        "www",
        "http",
        "service client",
        "merci",
    )

    fun parse(
        document: OcrDocument,
        today: LocalDate,
        scannedCodes: List<ScannedCode> = emptyList(),
        sourceType: SourceType = SourceType.OCR_SCREENSHOT,
        imageReference: String? = null,
    ): GiftCardExtraction {
        val lines = document.lines.map { it.text }
        val normalizedLines = document.lines.map { it.normalizedText }
        val normalizedText = normalizedLines.joinToString("\n")

        val merchant = detectMerchant(document, normalizedText)
        val amounts = detectAmounts(lines, normalizedLines)
        val validity = ValidityPhraseParser.parse(normalizedLines, today)
        val qr = scannedCodes.firstOrNull { it.format.isTwoDimensional }
        val barcode = scannedCodes.firstOrNull { !it.format.isTwoDimensional }

        val cardNumber = CardNumberDetector.detect(lines, normalizedLines)
            ?: barcodeAsCardNumber(barcode)
        val pin = PinDetector.detect(lines, normalizedLines, excludedValue = cardNumber?.value)

        return GiftCardExtraction(
            merchantName = merchant?.first,
            merchantCategory = merchant?.second,
            originalAmount = amounts.first,
            remainingBalance = amounts.second,
            validityRule = validity?.let {
                ExtractedField(it.rule, it.confidence, it.sourceText)
            },
            validityDescription = ValidityPhraseParser.findDescription(lines, normalizedLines),
            cardNumber = cardNumber?.let {
                ExtractedField(it.value, it.confidence, it.sourceText)
            },
            pin = pin?.let { ExtractedField(it.value, it.confidence, it.sourceText) },
            qrCodeContent = qr?.value,
            barcodeContent = barcode?.value,
            barcodeFormat = barcode?.format,
            sourceType = sourceType,
            imageReference = imageReference,
        )
    }

    // ---------------------------------------------------------------- enseigne

    private fun detectMerchant(
        document: OcrDocument,
        normalizedText: String,
    ): Pair<ExtractedField<String>, com.thecorner.domain.model.MerchantCategory?>? {
        // 1. Enseigne connue : de loin le signal le plus fiable, et il donne
        //    en prime la catégorie.
        MerchantMatcher.match(normalizedText)?.let { known ->
            return ExtractedField(
                value = known.canonicalName,
                confidence = ExtractionConfidence.HIGH,
                sourceText = known.canonicalName,
            ) to known.category
        }

        // 2. Repli : la première ligne exploitable du haut de l'image. Sur une
        //    carte cadeau, le logo et le nom de l'enseigne y sont presque
        //    toujours. Confiance basse : à relire impérativement.
        val cutoff = if (document.imageHeight > 0) document.imageHeight / 3 else Int.MAX_VALUE
        val candidate = document.lines
            .asSequence()
            .filter { it.top <= cutoff || document.imageHeight == 0 }
            .filter { !it.isBlank }
            .filter { line ->
                val n = line.normalizedText
                n.length in 2..40 &&
                    n.any(Char::isLetter) &&
                    merchantNoise.none { n.contains(it) } &&
                    FrenchAmountParser.findFirst(line.text) == null &&
                    FrenchDateParser.findFirst(n) == null
            }
            .firstOrNull()
            ?: return null

        return ExtractedField(
            value = candidate.text.trim(),
            confidence = ExtractionConfidence.LOW,
            sourceText = candidate.text.trim(),
        ) to null
    }

    /**
     * Repli : le contenu du code-barres comme numéro de carte.
     *
     * Sur la plupart des bons cadeaux français, le code-barres encode exactement
     * le numéro imprimé à côté — c'est le cas sur les bons Carrefour. Quand la
     * reconnaissance de texte a manqué le numéro (reflet, cadrage, police), le
     * code-barres l'a souvent lu correctement.
     *
     * Proposé en confiance moyenne : ce n'est vrai que la plupart du temps, pas
     * toujours, et l'interface doit inviter à vérifier.
     */
    private fun barcodeAsCardNumber(
        barcode: com.thecorner.domain.model.ocr.ScannedCode?,
    ): com.thecorner.domain.ocr.CredentialMatch? {
        val value = barcode?.value?.trim() ?: return null
        val digits = value.filter(Char::isDigit)
        // Mêmes bornes que la détection textuelle : en dehors, ce n'est
        // vraisemblablement pas un numéro de carte.
        if (digits.length != value.length || digits.length !in 12..24) return null
        return CredentialMatch(
            value = value,
            confidence = ExtractionConfidence.MEDIUM,
            sourceText = "code-barres",
        )
    }

    // ----------------------------------------------------------------- montants

    /**
     * Distingue la valeur faciale du solde restant.
     *
     * Les deux ne doivent jamais être confondus : une carte de 100 € dont il
     * reste 35 € n'est pas une carte de 35 €. On se fie d'abord aux étiquettes
     * (« Solde : », « Valeur : ») ; à défaut, le montant le plus élevé est
     * retenu comme valeur faciale, ce qui est le cas de très loin le plus
     * fréquent.
     *
     * @return (valeur faciale, solde restant)
     */
    private fun detectAmounts(
        lines: List<String>,
        normalizedLines: List<String>,
    ): Pair<ExtractedField<Money>?, ExtractedField<Money>?> {
        data class Candidate(val money: Money, val line: String, val normalized: String)

        val candidates = lines.flatMapIndexed { index, rawLine ->
            val normalized = normalizedLines.getOrElse(index) { rawLine.lowercase() }
            FrenchAmountParser.findAll(rawLine).map { Candidate(it.money, rawLine, normalized) }
        }
        if (candidates.isEmpty()) return null to null

        val labelledRemaining = candidates.firstOrNull { c ->
            remainingMarkers.any { c.normalized.contains(it) }
        }
        val labelledOriginal = candidates.firstOrNull { c ->
            originalMarkers.any { c.normalized.contains(it) }
        }

        var original = labelledOriginal?.let {
            ExtractedField(it.money, ExtractionConfidence.HIGH, it.line.trim())
        }
        var remaining = labelledRemaining?.let {
            ExtractedField(it.money, ExtractionConfidence.HIGH, it.line.trim())
        }

        if (original == null) {
            val largest = candidates.maxByOrNull { it.money.minorUnits }!!
            original = ExtractedField(
                value = largest.money,
                confidence = if (candidates.size == 1) {
                    ExtractionConfidence.MEDIUM
                } else {
                    ExtractionConfidence.LOW
                },
                sourceText = largest.line.trim(),
            )
        }

        // Un solde supérieur à la valeur faciale ne peut pas être correct :
        // les deux étiquettes ont alors forcément été inversées.
        if (remaining != null && remaining.value > original.value) {
            val swapped = original
            original = remaining.copy(confidence = ExtractionConfidence.LOW)
            remaining = swapped.copy(confidence = ExtractionConfidence.LOW)
        }

        return original to remaining
    }
}
