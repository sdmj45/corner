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
}
