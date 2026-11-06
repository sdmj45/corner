package com.thecorner.fake

import com.thecorner.core.utils.TextNormalizer
import com.thecorner.domain.model.ocr.OcrDocument
import com.thecorner.domain.model.ocr.OcrLine

/**
 * Construit un document OCR à partir de lignes de texte.
 *
 * Les positions sont simulées : chaque ligne fait 40 px de haut et se place
 * sous la précédente. Cela suffit à exercer les heuristiques qui raisonnent sur
 * le haut de l'image (recherche du nom d'enseigne).
 */
fun ocrDocumentOf(vararg lines: String, imageHeight: Int = lines.size * 40): OcrDocument =
    OcrDocument(
        lines = lines.mapIndexed { index, text ->
            OcrLine(
                text = text,
                normalizedText = TextNormalizer.normalizeCollapsed(text),
                top = index * 40,
                left = 0,
                width = text.length * 12,
                height = 40,
            )
        },
        imageHeight = imageHeight,
        imageWidth = 800,
    )

/**
 * Textes de cartes cadeaux françaises, tels qu'une reconnaissance les restitue
 * réellement : lignes séparées, étiquettes et valeurs parfois éclatées, mentions
 * légales en vrac.
 */
object OcrFixtures {

    val carrefourScreenshot = ocrDocumentOf(
        "CARREFOUR",
        "Carte Cadeau",
        "Valeur : 100,00 €",
        "N° de carte",
        "7083 4412 9981 2234",
        "Code PIN : 4821",
        "Valable jusqu'au 31/12/2027",
        "Non remboursable, non échangeable",
    )

    val fnacPartiallyUsed = ocrDocumentOf(
        "FNAC",
        "Chèque cadeau",
        "Valeur d'origine 150 €",
        "Solde disponible : 42,50 €",
        "N° 3344556677889900",
        "À utiliser avant le 30/06/2027",
    )

    val decathlonMonths = ocrDocumentOf(
        "Décathlon",
        "Carte cadeau",
        "Montant : 50€",
        "Valable 12 mois après activation",
        "Carte n° 9988 7766 5544 3322",
    )

    val permanentNoAmount = ocrDocumentOf(
        "IKEA",
        "Carte cadeau",
        "Validité permanente",
        "4455667788990011",
    )

    val unknownMerchant = ocrDocumentOf(
        "BOUTIQUE DU COIN",
        "Bon d'achat",
        "25,00 €",
        "Valable jusqu'au 01/03/2028",
    )

    /**
     * Bon cadeau Carrefour réel, tel qu'affiché par l'application du fournisseur.
     *
     * Trois enseignements tirés de ce cas réel :
     * - le code fait **23 chiffres**, bien au-delà des 19 que supposait la
     *   première version du détecteur ;
     * - l'étiquette est un simple « Code : », pas « N° de carte » ;
     * - ni montant ni date d'expiration n'apparaissent : ces champs doivent
     *   rester vides et être signalés à compléter.
     */
    val carrefourBonReel = ocrDocumentOf(
        "Votre commande est validée",
        "Retrouvez vos bons à tout moment dans votre espace Mes commandes.",
        "50320004318075588744847",
        "Carrefour",
        "Bon n°1",
        "Code : 50320004318075588744847",
        "PIN : 0501",
        "Actions rapides",
        "Partager la commande",
    )

    val noisyTicket = ocrDocumentOf(
        "Merci de votre visite",
        "Ticket n° 00123",
        "Le 14/02/2026 à 15h32",
        "Total : 23,40 €",
        "TVA 20% : 3,90 €",
    )
}
