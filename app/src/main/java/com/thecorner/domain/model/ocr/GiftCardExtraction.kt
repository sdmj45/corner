package com.thecorner.domain.model.ocr

import com.thecorner.core.utils.Money
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.SourceType
import com.thecorner.domain.model.ValidityRule

/**
 * Degré de confiance accordé à une valeur extraite.
 *
 * Sert uniquement à guider l'utilisateur dans sa relecture : une valeur [LOW]
 * est mise en évidence dans le formulaire. **Aucune décision automatique n'est
 * prise sur cette base** — rien n'est enregistré sans confirmation.
 */
enum class ExtractionConfidence { HIGH, MEDIUM, LOW }

/**
 * Valeur extraite d'une image, accompagnée du texte qui l'a produite.
 *
 * Conserver [sourceText] permet à l'utilisateur de vérifier d'où vient la valeur
 * proposée, et au développeur de diagnostiquer une mauvaise interprétation sans
 * avoir à journaliser l'image.
 */
data class ExtractedField<T>(
    val value: T,
    val confidence: ExtractionConfidence,
    val sourceText: String,
)

/** Champs que l'analyse tente de renseigner. */
enum class ExtractableField { MERCHANT, AMOUNT, EXPIRATION, CARD_NUMBER, PIN }

/**
 * Proposition issue de l'analyse d'une image.
 *
 * Contrat fondamental de la phase 2 : **ceci est une proposition, pas une
 * donnée**. Rien n'est enregistré tant que l'utilisateur n'a pas relu et validé
 * le formulaire. Un champ non reconnu reste `null` — l'application ne devine
 * jamais une valeur pour éviter un trou dans le formulaire.
 */
data class GiftCardExtraction(
    val merchantName: ExtractedField<String>? = null,
    val merchantCategory: MerchantCategory? = null,
    val originalAmount: ExtractedField<Money>? = null,
    val remainingBalance: ExtractedField<Money>? = null,
    val validityRule: ExtractedField<ValidityRule>? = null,
    /** Texte de validité tel qu'imprimé, conservé même si la règle est illisible. */
    val validityDescription: String? = null,
    val cardNumber: ExtractedField<String>? = null,
    val pin: ExtractedField<String>? = null,
    val qrCodeContent: String? = null,
    val barcodeContent: String? = null,
    /** Symbologie du code-barres lu, nécessaire pour le réafficher fidèlement. */
    val barcodeFormat: ScannedCodeFormat? = null,
    val sourceType: SourceType = SourceType.OCR_SCREENSHOT,
    val imageReference: String? = null,
) {
    val recognizedFields: Set<ExtractableField>
        get() = buildSet {
            if (merchantName != null) add(ExtractableField.MERCHANT)
            if (originalAmount != null) add(ExtractableField.AMOUNT)
            if (validityRule != null) add(ExtractableField.EXPIRATION)
            if (cardNumber != null) add(ExtractableField.CARD_NUMBER)
            if (pin != null) add(ExtractableField.PIN)
        }

    /**
     * Champs que l'utilisateur devra compléter lui-même.
     *
     * Le PIN n'y figure pas : beaucoup de cartes n'en ont tout simplement pas,
     * le réclamer systématiquement serait une fausse alerte.
     */
    val missingFields: List<ExtractableField>
        get() = listOf(
            ExtractableField.MERCHANT,
            ExtractableField.AMOUNT,
            ExtractableField.EXPIRATION,
            ExtractableField.CARD_NUMBER,
        ).filterNot { it in recognizedFields }

    val hasAnything: Boolean
        get() = recognizedFields.isNotEmpty() ||
            qrCodeContent != null ||
            barcodeContent != null

    /** Neutralisé : la proposition contient un numéro de carte et un PIN. */
    override fun toString(): String =
        "GiftCardExtraction(reconnus=${recognizedFields.size}, <redacted>)"
}
