package com.thecorner.domain.ocr

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.ValidityRule
import com.thecorner.domain.model.ocr.ExtractableField
import com.thecorner.domain.model.ocr.ExtractionConfidence
import com.thecorner.domain.model.ocr.ScannedCode
import com.thecorner.domain.model.ocr.ScannedCodeFormat
import com.thecorner.fake.OcrFixtures
import com.thecorner.fake.ocrDocumentOf
import org.junit.Test
import java.time.LocalDate

/**
 * Analyse de bout en bout, sur des textes tels qu'une reconnaissance les
 * restitue réellement pour des cartes cadeaux françaises.
 */
class GiftCardTextParserTest {

    private val today = LocalDate.of(2026, 6, 15)

    @Test
    fun `carte Carrefour complete`() {
        val extraction = GiftCardTextParser.parse(OcrFixtures.carrefourScreenshot, today)

        assertThat(extraction.merchantName?.value).isEqualTo("Carrefour")
        assertThat(extraction.merchantCategory).isEqualTo(MerchantCategory.SUPERMARKET)
        assertThat(extraction.originalAmount?.value).isEqualTo(Money.ofMajor("100.00"))
        assertThat(extraction.validityRule?.value)
            .isEqualTo(ValidityRule.FixedDate(LocalDate.of(2027, 12, 31)))
        assertThat(extraction.cardNumber?.value?.filter(Char::isDigit))
            .isEqualTo("7083441299812234")
        assertThat(extraction.pin?.value).isEqualTo("4821")
        assertThat(extraction.missingFields).isEmpty()
    }

    /**
     * Cas essentiel : une carte partiellement consommée. La valeur d'origine et
     * le solde restant doivent être distingués, jamais confondus.
     */
    @Test
    fun `valeur d'origine et solde restant sont distingues`() {
        val extraction = GiftCardTextParser.parse(OcrFixtures.fnacPartiallyUsed, today)

        assertThat(extraction.merchantName?.value).isEqualTo("Fnac")
        assertThat(extraction.originalAmount?.value).isEqualTo(Money.ofMajor("150.00"))
        assertThat(extraction.remainingBalance?.value).isEqualTo(Money.ofMajor("42.50"))
        assertThat(extraction.validityRule?.value)
            .isEqualTo(ValidityRule.FixedDate(LocalDate.of(2027, 6, 30)))
    }

    @Test
    fun `duree relative a l'activation`() {
        val extraction = GiftCardTextParser.parse(OcrFixtures.decathlonMonths, today)

        assertThat(extraction.merchantName?.value).isEqualTo("Decathlon")
        assertThat(extraction.merchantCategory).isEqualTo(MerchantCategory.SPORT)
        assertThat(extraction.originalAmount?.value).isEqualTo(Money.ofMajor("50.00"))
        assertThat(extraction.validityRule?.value)
            .isEqualTo(ValidityRule.MonthsAfterActivation(12))
    }

    @Test
    fun `carte sans montant lisible laisse le champ vide et le signale`() {
        val extraction = GiftCardTextParser.parse(OcrFixtures.permanentNoAmount, today)

        assertThat(extraction.merchantName?.value).isEqualTo("IKEA")
        assertThat(extraction.originalAmount).isNull()
        assertThat(extraction.validityRule?.value).isEqualTo(ValidityRule.Permanent)
        assertThat(extraction.missingFields).contains(ExtractableField.AMOUNT)
    }

    /**
     * Enseigne inconnue : on propose la première ligne du haut de l'image, mais
     * explicitement en confiance faible pour que l'interface la mette en avant.
     */
    @Test
    fun `enseigne inconnue proposee avec une confiance faible`() {
        val extraction = GiftCardTextParser.parse(OcrFixtures.unknownMerchant, today)

        assertThat(extraction.merchantName?.value).isEqualTo("BOUTIQUE DU COIN")
        assertThat(extraction.merchantName?.confidence).isEqualTo(ExtractionConfidence.LOW)
        assertThat(extraction.merchantCategory).isNull()
        assertThat(extraction.originalAmount?.value).isEqualTo(Money.ofMajor("25.00"))
    }

    @Test
    fun `les codes lus sont rattaches et leur symbologie conservee`() {
        val extraction = GiftCardTextParser.parse(
            document = OcrFixtures.carrefourScreenshot,
            today = today,
            scannedCodes = listOf(
                ScannedCode(ScannedCodeFormat.EAN_13, "3560070123456"),
                ScannedCode(ScannedCodeFormat.QR_CODE, "https://exemple.test/carte/abc"),
            ),
        )

        assertThat(extraction.barcodeContent).isEqualTo("3560070123456")
        assertThat(extraction.barcodeFormat).isEqualTo(ScannedCodeFormat.EAN_13)
        assertThat(extraction.qrCodeContent).isEqualTo("https://exemple.test/carte/abc")
    }

    @Test
    fun `la phrase de validite brute est conservee`() {
        val extraction = GiftCardTextParser.parse(OcrFixtures.carrefourScreenshot, today)
        assertThat(extraction.validityDescription).isEqualTo("Valable jusqu'au 31/12/2027")
    }

    /**
     * Un ticket de caisse n'est pas une carte cadeau. On accepte que quelque
     * chose soit proposé, mais aucune date passée ne doit devenir une
     * expiration et aucun numéro de ticket ne doit devenir un numéro de carte.
     */
    @Test
    fun `un ticket de caisse ne produit ni expiration ni numero de carte`() {
        val extraction = GiftCardTextParser.parse(OcrFixtures.noisyTicket, today)

        assertThat(extraction.validityRule).isNull()
        assertThat(extraction.cardNumber).isNull()
        assertThat(extraction.pin).isNull()
    }

    /**
     * Cas réel complet : capture d'un bon Carrefour.
     *
     * Ce qui doit être trouvé : l'enseigne, sa catégorie, le code de 23 chiffres
     * et le PIN. Ce qui doit rester vide : le montant et l'expiration, absents
     * de la capture — et donc signalés à compléter plutôt qu'inventés.
     */
    @Test
    fun `bon Carrefour reel`() {
        val extraction = GiftCardTextParser.parse(OcrFixtures.carrefourBonReel, today)

        assertThat(extraction.merchantName?.value).isEqualTo("Carrefour")
        assertThat(extraction.merchantCategory).isEqualTo(MerchantCategory.SUPERMARKET)
        assertThat(extraction.cardNumber?.value?.filter(Char::isDigit))
            .isEqualTo("50320004318075588744847")
        assertThat(extraction.pin?.value).isEqualTo("0501")

        assertThat(extraction.originalAmount).isNull()
        assertThat(extraction.validityRule).isNull()
        assertThat(extraction.missingFields).containsExactly(
            ExtractableField.AMOUNT,
            ExtractableField.EXPIRATION,
        )
    }

    /**
     * Quand le texte n'a pas livré le numéro, le code-barres prend le relais :
     * sur un bon cadeau il encode presque toujours le même numéro.
     */
    @Test
    fun `le code-barres sert de numero de carte quand le texte n'en donne pas`() {
        val document = ocrDocumentOf("Carrefour", "Bon cadeau")
        val extraction = GiftCardTextParser.parse(
            document = document,
            today = today,
            scannedCodes = listOf(
                ScannedCode(ScannedCodeFormat.CODE_128, "50320004318075588744847"),
            ),
        )

        assertThat(extraction.cardNumber?.value).isEqualTo("50320004318075588744847")
        assertThat(extraction.cardNumber?.confidence).isEqualTo(ExtractionConfidence.MEDIUM)
        assertThat(extraction.barcodeContent).isEqualTo("50320004318075588744847")
    }

    @Test
    fun `un code-barres non numerique ne devient pas un numero de carte`() {
        val extraction = GiftCardTextParser.parse(
            document = ocrDocumentOf("Carrefour"),
            today = today,
            scannedCodes = listOf(
                ScannedCode(ScannedCodeFormat.QR_CODE, "https://exemple.test/bon/abc"),
            ),
        )
        assertThat(extraction.cardNumber).isNull()
    }

    @Test
    fun `une image vide ne produit rien`() {
        val extraction = GiftCardTextParser.parse(ocrDocumentOf(), today)
        assertThat(extraction.hasAnything).isFalse()
    }

    /**
     * Si les étiquettes sont inversées par la reconnaissance, on ne produit
     * jamais un solde supérieur à la valeur faciale : le domaine refuserait la
     * fiche et l'utilisateur se retrouverait bloqué sans comprendre pourquoi.
     */
    @Test
    fun `un solde superieur a la valeur faciale est corrige`() {
        val document = ocrDocumentOf(
            "Carte cadeau",
            "Valeur : 20,00 €",
            "Solde : 80,00 €",
        )
        val extraction = GiftCardTextParser.parse(document, today)

        assertThat(extraction.originalAmount?.value).isEqualTo(Money.ofMajor("80.00"))
        assertThat(extraction.remainingBalance?.value).isEqualTo(Money.ofMajor("20.00"))
        assertThat(extraction.originalAmount?.confidence).isEqualTo(ExtractionConfidence.LOW)
    }

    @Test
    fun `la proposition ne divulgue rien dans son toString`() {
        val extraction = GiftCardTextParser.parse(OcrFixtures.carrefourScreenshot, today)
        val text = extraction.toString()
        assertThat(text).doesNotContain("7083")
        assertThat(text).doesNotContain("4821")
        assertThat(text).contains("redacted")
    }

    @Test
    fun `the Decathlon voucher keeps its own amount, not the issuer's share capital`() {
        // Reported from a real screenshot: the card is worth 44 EUR, and the
        // legal footer announces the issuer's capital of 1 000 000 EUR. The
        // larger figure used to win.
        val extraction = GiftCardTextParser.parse(
            ocrDocumentOf(
                "DECATHLON",
                "Votre carte cadeau !",
                "N° de carte: 7000052509512923",
                "PIN: 7537",
                "D'un montant de:",
                "44 €",
                "Valable jusqu'au:",
                "19/09/2028",
                "Conditions d'utilisation:",
                "E-carte cadeau DECATHLON émise par SPOREKA SAS (société par actions",
                "simplifiée, siège social: 4 boulevard de Mons, 59650 VILLENEUVE D'ASCQ,",
                "n°RCS LILLE METROPOLE 523 457 117).",
                "Sporeka - SAS au capital de 1 000 000 €, 4 bd de Mons, 59650 VILLENEUVE",
            ),
            today,
        )

        assertThat(extraction.originalAmount?.value?.minorUnits).isEqualTo(4_400L)
    }

    @Test
    fun `a label on the line above the figure still counts`() {
        // Vouchers lay this out as a table, so the caption and the figure are
        // almost never on the same line.
        val extraction =
            GiftCardTextParser.parse(ocrDocumentOf("Montant de la carte", "25,00 €", "Autre texte", "80,00 €"), today)

        assertThat(extraction.originalAmount?.value?.minorUnits).isEqualTo(2_500L)
    }

    @Test
    fun `a line above that carries its own amount is not borrowed as a label`() {
        // Two figures in a column must not both claim the same caption.
        val extraction = GiftCardTextParser.parse(ocrDocumentOf("Valeur : 50,00 €", "12,00 €"), today)

        assertThat(extraction.originalAmount?.value?.minorUnits).isEqualTo(5_000L)
    }

    @Test
    fun `share capital alone yields no amount rather than a wrong one`() {
        // Nothing is better than 1 000 000 EUR: an empty field is obvious to
        // the user, a wrong one is not.
        val extraction = GiftCardTextParser.parse(
            ocrDocumentOf("Carte cadeau", "SAS au capital de 1 000 000 €"),
            today,
        )

        assertThat(extraction.originalAmount?.value).isNull()
    }

    @Test
    fun `the Bricomarche voucher keeps 51 euros, not the range in its terms`() {
        // Reported from a real screenshot. The terms say the card may hold
        // "de 10€ a 150€"; the card holds 51 €. The word "montant" in that
        // sentence used to make 10 € win.
        val extraction = GiftCardTextParser.parse(
            ocrDocumentOf(
                "VOTRE E-CARTE CADEAU BRICOMARCHÉ",
                "51,00 €",
                "Valable jusqu'au 24/10/2027 inclus",
                "Votre code : 5002816018973013620600",
                "Code PIN : 0055",
                "Valable 12 mois à compter de sa date d'activation, dans tous les magasins",
                "Bricomarché participants. Carte non rechargeable, utilisable en une ou",
                "plusieurs fois jusqu'à épuisement du montant crédité (de 10€ à 150€).",
                "Carte prépayée, émise par Banque Chabrières, SA au capital de 10 080 000 €",
            ),
            today,
        )

        assertThat(extraction.originalAmount?.value?.minorUnits).isEqualTo(5_100L)
    }

    @Test
    fun `a printed date beats a relative rule buried in the terms`() {
        // The same voucher states both. The printed date is already worked
        // out and needs no activation date; the relative rule produces a date
        // of our own invention.
        val extraction = GiftCardTextParser.parse(
            ocrDocumentOf(
                "VOTRE E-CARTE CADEAU BRICOMARCHÉ",
                "51,00 €",
                "Valable jusqu'au 24/10/2027 inclus",
                "Valable 12 mois à compter de sa date d'activation, dans tous les magasins",
            ),
            today,
        )

        assertThat(extraction.validityRule?.value)
            .isEqualTo(ValidityRule.FixedDate(java.time.LocalDate.of(2027, 10, 24)))
    }

    @Test
    fun `a relative rule still applies when no date is printed`() {
        val extraction = GiftCardTextParser.parse(
            ocrDocumentOf("Carte cadeau", "Valable 12 mois à compter de la date d'activation"),
            today,
        )

        assertThat(extraction.validityRule?.value)
            .isEqualTo(ValidityRule.MonthsAfterActivation(12))
    }

    @Test
    fun `the Bricomarche amount survives the terms wrapping across lines`() {
        // How the screenshot actually wraps: the range is split, so "150€"
        // sits on a line that says nothing about conditions. Only the layout
        // still distinguishes the face value.
        val extraction = GiftCardTextParser.parse(
            ocrDocumentOf(
                "REDUC FACTORY - N°XGDI6H",
                "VOTRE E-CARTE CADEAU BRICOMARCHÉ",
                "51,00 €",
                "Valable jusqu'au 24/10/2027 inclus",
                "Carte non rechargeable, utilisable en une ou plusieurs fois jusqu'à épuisement du montant crédité (de",
                "10€ à 150€). En cas de paiement partiel, la différence peut être payée par tout autre moyen",
            ),
            today,
        )

        assertThat(extraction.originalAmount?.value?.minorUnits).isEqualTo(5_100L)
    }

    @Test
    fun `the Bricomarche merchant is recognised, not the screenshot's title bar`() {
        // "Détail de votre commande" is the banking app's own header, sitting
        // above the card. It used to win as the merchant name.
        val extraction = GiftCardTextParser.parse(
            ocrDocumentOf(
                "Détail de votre commande",
                "REDUC FACTORY - N°XGDI6H",
                "VOTRE E-CARTE CADEAU BRICOMARCHÉ",
                "51,00 €",
            ),
            today,
        )

        assertThat(extraction.merchantName?.value).isEqualTo("Bricomarché")
    }
}
