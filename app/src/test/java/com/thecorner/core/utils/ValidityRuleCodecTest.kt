package com.thecorner.core.utils

import com.google.common.truth.Truth.assertThat
import com.thecorner.domain.model.ValidityRule
import org.junit.Test
import java.time.LocalDate

class ValidityRuleCodecTest {

    @Test
    fun `aller-retour pour chaque regle`() {
        val rules = listOf(
            ValidityRule.FixedDate(LocalDate.of(2027, 12, 31)),
            ValidityRule.MonthsAfterActivation(12),
            ValidityRule.Permanent,
            ValidityRule.Unknown,
        )
        rules.forEach { rule ->
            assertThat(ValidityRule.decode(ValidityRule.encode(rule))).isEqualTo(rule)
        }
    }

    @Test
    fun `une valeur corrompue retombe sur Unknown au lieu de planter`() {
        assertThat(ValidityRule.decode(null)).isEqualTo(ValidityRule.Unknown)
        assertThat(ValidityRule.decode("")).isEqualTo(ValidityRule.Unknown)
        assertThat(ValidityRule.decode("FIXED_DATE:pas-une-date"))
            .isEqualTo(ValidityRule.Unknown)
        assertThat(ValidityRule.decode("MONTHS_AFTER_ACTIVATION:0"))
            .isEqualTo(ValidityRule.Unknown)
        assertThat(ValidityRule.decode("REGLE_DU_FUTUR:42")).isEqualTo(ValidityRule.Unknown)
    }
}
