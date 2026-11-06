package com.thecorner.domain.ocr

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.TextNormalizer
import org.junit.Test
import java.time.LocalDate

class FrenchDateParserTest {

    private fun parse(text: String) =
        FrenchDateParser.findFirst(TextNormalizer.normalizeCollapsed(text))

    @Test
    fun `formats numeriques`() {
        assertThat(parse("31/12/2027")?.date).isEqualTo(LocalDate.of(2027, 12, 31))
        assertThat(parse("31-12-2027")?.date).isEqualTo(LocalDate.of(2027, 12, 31))
        assertThat(parse("31.12.2027")?.date).isEqualTo(LocalDate.of(2027, 12, 31))
        assertThat(parse("31/12/27")?.date).isEqualTo(LocalDate.of(2027, 12, 31))
    }

    /**
     * Règle non négociable : en France l'ordre est jour/mois/année. Lire
     * `03/04/2027` à l'américaine donnerait le 4 mars au lieu du 3 avril, soit
     * un mois d'écart sur une date d'expiration.
     */
    @Test
    fun `l'ordre est toujours jour mois annee`() {
        assertThat(parse("03/04/2027")?.date).isEqualTo(LocalDate.of(2027, 4, 3))
    }

    @Test
    fun `formats en toutes lettres`() {
        assertThat(parse("31 décembre 2027")?.date).isEqualTo(LocalDate.of(2027, 12, 31))
        assertThat(parse("1er janvier 2028")?.date).isEqualTo(LocalDate.of(2028, 1, 1))
        assertThat(parse("15 août 2026")?.date).isEqualTo(LocalDate.of(2026, 8, 15))
        assertThat(parse("5 févr. 2027")?.date).isEqualTo(LocalDate.of(2027, 2, 5))
    }

    /** « 12/2027 » reste utilisable jusqu'au dernier jour du mois. */
    @Test
    fun `mois seul resolu en fin de mois`() {
        val match = parse("Expire 02/2028")
        assertThat(match?.date).isEqualTo(LocalDate.of(2028, 2, 29))
        assertThat(match?.wasMonthOnly).isTrue()
    }

    @Test
    fun `les dates impossibles sont ignorees`() {
        assertThat(parse("32/13/2027")).isNull()
        assertThat(parse("31/02/2027")).isNull()
    }

    @Test
    fun `plusieurs dates sont toutes trouvees`() {
        val dates = FrenchDateParser.findAll(
            TextNormalizer.normalizeCollapsed("Émis le 01/01/2026, valable jusqu'au 31/12/2027"),
        )
        assertThat(dates.map { it.date }).containsExactly(
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2027, 12, 31),
        ).inOrder()
    }
}
