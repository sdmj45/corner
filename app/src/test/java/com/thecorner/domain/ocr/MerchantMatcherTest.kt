package com.thecorner.domain.ocr

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.TextNormalizer
import com.thecorner.domain.model.MerchantCategory
import org.junit.Test

class MerchantMatcherTest {

    private fun match(text: String) =
        MerchantMatcher.match(TextNormalizer.normalizeCollapsed(text))

    @Test
    fun `reconnaissance insensible a la casse et aux accents`() {
        listOf("DÉCATHLON", "decathlon", "Decathlon").forEach { spelling ->
            val merchant = match(spelling)
            assertThat(merchant?.canonicalName).isEqualTo("Decathlon")
            assertThat(merchant?.category).isEqualTo(MerchantCategory.SPORT)
        }
    }

    @Test
    fun `la categorie accompagne l'enseigne`() {
        assertThat(match("carrefour")?.category).isEqualTo(MerchantCategory.SUPERMARKET)
        assertThat(match("fnac")?.category).isEqualTo(MerchantCategory.CULTURE)
        assertThat(match("sephora")?.category).isEqualTo(MerchantCategory.BEAUTY)
        assertThat(match("illicado")?.category).isEqualTo(MerchantCategory.MULTI_BRAND)
    }

    /** Sans cette règle, « Carrefour City » serait réduit à « Carrefour ». */
    @Test
    fun `l'alias le plus long gagne`() {
        assertThat(match("Carrefour City Paris 11")?.canonicalName).isEqualTo("Carrefour")
        assertThat(match("Nature & Découvertes")?.canonicalName)
            .isEqualTo("Nature & Découvertes")
    }

    /** Sans frontière de mot, « but » serait reconnu dans « début ». */
    @Test
    fun `pas de correspondance au milieu d'un mot`() {
        assertThat(match("debut de validite")).isNull()
        assertThat(match("attribut")).isNull()
    }

    @Test
    fun `une enseigne inconnue ne produit rien`() {
        assertThat(match("boutique du coin")).isNull()
    }

    @Test
    fun `l'apostrophe typographique est traitee comme une apostrophe simple`() {
        assertThat(match("L’Occitane en Provence")?.canonicalName).isEqualTo("L'Occitane")
    }
}
