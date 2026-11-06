package com.thecorner.domain.ocr

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.TextNormalizer
import com.thecorner.domain.model.ValidityRule
import com.thecorner.domain.model.ocr.ExtractionConfidence
import org.junit.Test
import java.time.LocalDate

class ValidityPhraseParserTest {

    private val today = LocalDate.of(2026, 6, 15)

    private fun parse(vararg lines: String) =
        ValidityPhraseParser.parse(lines.map(TextNormalizer::normalizeCollapsed), today)

    /** Les trois formes citées explicitement dans le cahier des charges. */
    @Test
    fun `valable jusqu'a une date precise`() {
        val match = parse("Valable jusqu'au 31/12/2027")
        assertThat(match?.rule).isEqualTo(ValidityRule.FixedDate(LocalDate.of(2027, 12, 31)))
        assertThat(match?.confidence).isEqualTo(ExtractionConfidence.HIGH)
    }

    @Test
    fun `valable douze mois apres activation`() {
        val match = parse("Valable 12 mois après activation")
        assertThat(match?.rule).isEqualTo(ValidityRule.MonthsAfterActivation(12))
        assertThat(match?.confidence).isEqualTo(ExtractionConfidence.HIGH)
    }

    @Test
    fun `validite permanente`() {
        assertThat(parse("Validité permanente")?.rule).isEqualTo(ValidityRule.Permanent)
        assertThat(parse("Sans date d'expiration")?.rule).isEqualTo(ValidityRule.Permanent)
        assertThat(parse("Sans limite de validité")?.rule).isEqualTo(ValidityRule.Permanent)
    }

    @Test
    fun `autres tournures d'expiration`() {
        assertThat(parse("À utiliser avant le 30/06/2027")?.rule)
            .isEqualTo(ValidityRule.FixedDate(LocalDate.of(2027, 6, 30)))
        assertThat(parse("Date d'expiration : 15 mars 2028")?.rule)
            .isEqualTo(ValidityRule.FixedDate(LocalDate.of(2028, 3, 15)))
        assertThat(parse("Expire le 01/09/2026")?.rule)
            .isEqualTo(ValidityRule.FixedDate(LocalDate.of(2026, 9, 1)))
    }

    @Test
    fun `duree en annees convertie en mois`() {
        assertThat(parse("Valable 2 ans à compter de l'achat")?.rule)
            .isEqualTo(ValidityRule.MonthsAfterActivation(24))
    }

    /**
     * La mention permanente l'emporte sur une date présente ailleurs : une carte
     * sans expiration ne doit pas hériter de sa date d'émission.
     */
    @Test
    fun `la mention permanente prime sur une date d'emission`() {
        val match = parse("Émise le 01/01/2026", "Validité permanente")
        assertThat(match?.rule).isEqualTo(ValidityRule.Permanent)
    }

    @Test
    fun `une date introduite par un mot-cle prime sur une date isolee`() {
        val match = parse("Achetée le 01/01/2026", "Valable jusqu'au 31/12/2027")
        assertThat(match?.rule).isEqualTo(ValidityRule.FixedDate(LocalDate.of(2027, 12, 31)))
        assertThat(match?.confidence).isEqualTo(ExtractionConfidence.HIGH)
    }

    /** Date isolée : acceptée, mais explicitement signalée comme incertaine. */
    @Test
    fun `une date future isolee est un repli de faible confiance`() {
        val match = parse("Carte cadeau", "31/12/2027")
        assertThat(match?.rule).isEqualTo(ValidityRule.FixedDate(LocalDate.of(2027, 12, 31)))
        assertThat(match?.confidence).isEqualTo(ExtractionConfidence.LOW)
    }

    @Test
    fun `une date passee isolee n'est pas prise pour une expiration`() {
        assertThat(parse("Ticket du 14/02/2026", "Merci de votre visite")).isNull()
    }

    /** Sans aucune mention exploitable, on ne propose rien. */
    @Test
    fun `aucune mention exploitable ne produit aucune regle`() {
        assertThat(parse("CARREFOUR", "Carte cadeau", "Valeur : 100,00 €")).isNull()
    }
}
