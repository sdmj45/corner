package com.thecorner.domain.ocr

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.TextNormalizer
import com.thecorner.domain.model.ocr.ExtractionConfidence
import org.junit.Test

class CredentialDetectorTest {

    private fun normalize(lines: List<String>) = lines.map(TextNormalizer::normalizeCollapsed)

    @Test
    fun `numero etiquete sur la meme ligne`() {
        val lines = listOf("N° de carte : 7083 4412 9981 2234")
        val match = CardNumberDetector.detect(lines, normalize(lines))
        assertThat(match?.value?.filter(Char::isDigit)).isEqualTo("7083441299812234")
        assertThat(match?.confidence).isEqualTo(ExtractionConfidence.HIGH)
    }

    /** Cas très fréquent : l'étiquette est au-dessus, le numéro en dessous. */
    @Test
    fun `numero sur la ligne suivant l'etiquette`() {
        val lines = listOf("Numéro de carte", "7083 4412 9981 2234")
        val match = CardNumberDetector.detect(lines, normalize(lines))
        assertThat(match?.value?.filter(Char::isDigit)).isEqualTo("7083441299812234")
        assertThat(match?.confidence).isEqualTo(ExtractionConfidence.HIGH)
    }

    @Test
    fun `numero sans etiquette accepte avec une confiance moindre`() {
        val lines = listOf("IKEA", "4455667788990011")
        val match = CardNumberDetector.detect(lines, normalize(lines))
        assertThat(match?.value).isEqualTo("4455667788990011")
        assertThat(match?.confidence).isEqualTo(ExtractionConfidence.MEDIUM)
    }

    @Test
    fun `une ligne contenant un montant n'est pas un numero`() {
        val lines = listOf("Total 123456789012 €")
        assertThat(CardNumberDetector.detect(lines, normalize(lines))).isNull()
    }

    @Test
    fun `une date n'est pas prise pour un numero`() {
        val lines = listOf("Valable jusqu'au 31/12/2027")
        assertThat(CardNumberDetector.detect(lines, normalize(lines))).isNull()
    }

    @Test
    fun `les suites trop courtes ou trop longues sont ignorees`() {
        val tooShort = listOf("12345678901")
        val tooLong = listOf("123456789012345678901234567")
        assertThat(CardNumberDetector.detect(tooShort, normalize(tooShort))).isNull()
        assertThat(CardNumberDetector.detect(tooLong, normalize(tooLong))).isNull()
    }

    /**
     * Cas réel : bon Carrefour, code de 23 chiffres introduit par « Code : ».
     * Les deux hypothèses d'origine — maximum 19 chiffres, et étiquette toujours
     * de la forme « N° de carte » — étaient fausses.
     */
    @Test
    fun `code de 23 chiffres etiquete par Code deux-points`() {
        val lines = listOf("Carrefour", "Bon n°1", "Code : 50320004318075588744847")
        val match = CardNumberDetector.detect(lines, normalize(lines))
        assertThat(match?.value?.filter(Char::isDigit)).isEqualTo("50320004318075588744847")
        assertThat(match?.confidence).isEqualTo(ExtractionConfidence.HIGH)
    }

    /** « Carrefour » contient « our », pas « eur » — mais la garde doit tenir. */
    @Test
    fun `une mention monetaire exclut la ligne, pas un mot qui lui ressemble`() {
        val amount = listOf("Valeur : 123456789012 EUR")
        assertThat(CardNumberDetector.detect(amount, normalize(amount))).isNull()

        val valid = listOf("Meilleur bon", "Code : 50320004318075588744847")
        assertThat(CardNumberDetector.detect(valid, normalize(valid))).isNotNull()
    }

    @Test
    fun `le PIN exige une etiquette`() {
        val labelled = listOf("Code PIN : 4821")
        assertThat(PinDetector.detect(labelled, normalize(labelled))?.value).isEqualTo("4821")

        // Un nombre isolé de quatre chiffres est bien plus souvent une année.
        val bare = listOf("2027")
        assertThat(PinDetector.detect(bare, normalize(bare))).isNull()
    }

    @Test
    fun `le PIN peut suivre son etiquette sur la ligne d'apres`() {
        val lines = listOf("Code secret", "731902")
        assertThat(PinDetector.detect(lines, normalize(lines))?.value).isEqualTo("731902")
    }

    @Test
    fun `le PIN ne reprend jamais les chiffres du numero de carte`() {
        val lines = listOf("Code PIN 7083441299812234")
        val match = PinDetector.detect(lines, normalize(lines), excludedValue = "7083441299812234")
        assertThat(match).isNull()
    }
}
