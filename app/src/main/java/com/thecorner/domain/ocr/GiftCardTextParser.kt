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

    /**
     * Lines whose amounts belong to the issuer, not to the card.
     *
     * Every one of these comes from the legal footer printed on French
     * vouchers. Without them the share capital of the issuing company — a
     * round, very large number — wins any "largest amount" contest.
     */
    private val legalNoise = listOf(
        "capital",
        "rcs ",
        "siege social",
        "siren",
        "siret",
        "tva intracommunautaire",
        // Phrasing used to state the range a card may be loaded with, never
        // the amount actually on it.
        "epuisement",
        "montant credite",
        "rechargeable",
        "orias",
    )

    /**
     * Longest line still treated as a caption rather than prose.
     *
     * A caption is "D'un montant de :". Anything much longer is a sentence
     * from the terms, where the same words carry no promise about this card.
     */
    private const val MAX_CAPTION_LENGTH = 48

    /**
     * Longest line still considered to hold nothing but an amount.
     *
     * "51,00 €" is seven characters; "1 234,56 €" is ten. Anything longer is
     * a sentence that happens to mention a figure.
     */
    private const val STANDALONE_MAX = 16

    /** Beyond this, an amount is far likelier to be legal text than a card. */
    private const val MAX_PLAUSIBLE_MINOR = 1_000_000L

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
        // Chrome from the app the screenshot was taken in. These lines sit
        // at the very top, above the card itself, so the fallback "first
        // meaningful line" rule picked them: a Bricomarché voucher came back
        // named "Détail de votre commande".
        "detail de votre comman",
        "votre commande",
        "commande est validee",
        "telecharger",
        "copier vos codes",
        "actions rapides",
        "reduc factory",
        "partager la commande",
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

        // Order matters: printed text first, then the linear barcode, then the
        // QR code. A card carrying only a QR code used to end up with no number
        // at all, which looked to the user like nothing had been recognised.
        val cardNumber = CardNumberDetector.detect(lines, normalizedLines)
            ?: CardNumberDetector.fromScannedCode(barcode)
            ?: CardNumberDetector.fromScannedCode(qr)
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
        data class Candidate(
            val money: Money,
            val line: String,
            val normalized: String,
            val index: Int,
        )

        val allCandidates = lines.flatMapIndexed { index, rawLine ->
            val normalized = normalizedLines.getOrElse(index) { rawLine.lowercase() }
            FrenchAmountParser.findAll(rawLine)
                .map { Candidate(it.money, rawLine, normalized, index) }
        }

        // Legal boilerplate carries amounts that have nothing to do with the
        // card: a Decathlon voucher footer announces the issuer's share
        // capital of 1 000 000 €, which beat the card's own 44 € as soon as
        // the largest amount was taken. These lines are discarded outright.
        val candidates = allCandidates.filterNot { c ->
            legalNoise.any { c.normalized.contains(it) }
        }
        if (candidates.isEmpty()) return null to null

        val occupiedLines = candidates.map { it.index }.toSet()

        /**
         * The text a label may be read from: the amount's own line, plus the
         * line above when that one holds no amount of its own.
         *
         * Vouchers lay these out as a table — the caption on one line, the
         * figure on the next — so a label-on-the-same-line rule finds nothing
         * and falls through to guessing.
         */
        fun labelText(c: Candidate): String {
            val previous = normalizedLines.getOrNull(c.index - 1).orEmpty()
            val borrowable = previous.isNotBlank() && (c.index - 1) !in occupiedLines
            return if (borrowable) c.normalized + " " + previous else c.normalized
        }

        /**
         * Whether this line can carry a caption at all.
         *
         * Terms and conditions are full of words that look like captions.
         * A Bricomarché voucher reads "jusqu'a epuisement du montant credite
         * (de 10€ a 150€)" — it contains "montant", so it was taken as the
         * face value and the card became worth 10 € instead of the 51 €
         * printed above in large type.
         *
         * Two things separate a caption from prose: a caption is short, and
         * it introduces one figure rather than a range.
         */
        fun canCarryLabel(c: Candidate): Boolean {
            val amountsOnLine = allCandidates.count { it.index == c.index }
            return c.normalized.length <= MAX_CAPTION_LENGTH && amountsOnLine < 2
        }

        val labelledRemaining = candidates.firstOrNull { c ->
            canCarryLabel(c) && remainingMarkers.any { labelText(c).contains(it) }
        }
        val labelledOriginal = candidates.firstOrNull { c ->
            canCarryLabel(c) && originalMarkers.any { labelText(c).contains(it) }
        }

        var original = labelledOriginal?.let {
            ExtractedField(it.money, ExtractionConfidence.HIGH, it.line.trim())
        }
        var remaining = labelledRemaining?.let {
            ExtractedField(it.money, ExtractionConfidence.HIGH, it.line.trim())
        }

        if (original == null) {
            // Among plausible amounts first. A gift card is not worth tens of
            // thousands of euros, and an outsized figure almost always comes
            // from text that is not about the card at all.
            val plausible = candidates.filter { it.money.minorUnits <= MAX_PLAUSIBLE_MINOR }

            // Then, by how the amount is laid out rather than by its size.
            //
            // A face value is printed on its own, in large type: its line is
            // the amount and nothing else. Amounts quoted in the terms sit
            // inside sentences. Taking the largest figure made a Bricomarché
            // voucher worth 150 € — the top of the range its conditions say
            // the card may be loaded with — while 51,00 € stood alone above.
            //
            // Layout survives what wording does not: the sentence wraps
            // across lines differently on every screen, so a rule based on
            // the words next to the figure misses it half the time.
            val standalone = plausible.filter { it.normalized.trim().length <= STANDALONE_MAX }
            val pool = standalone.ifEmpty { plausible.ifEmpty { candidates } }
            val largest = pool.maxByOrNull { it.money.minorUnits }!!
            original = ExtractedField(
                value = largest.money,
                confidence = if (pool.size == 1) {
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
