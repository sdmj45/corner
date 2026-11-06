package com.thecorner.core.utils

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal

class MoneyTest {

    @Test
    fun `soustraction exacte sans erreur de virgule flottante`() {
        // Le scénario de référence du cahier des charges.
        val original = Money.ofMajor("100.00")
        val newBalance = Money.ofMajor("65.00")

        val used = original - newBalance

        assertThat(used.minorUnits).isEqualTo(3_500L)
        assertThat(used.toBigDecimal()).isEqualTo(BigDecimal("35.00"))
    }

    @Test
    fun `une suite d'operations decimales reste exacte`() {
        // En Double, 0,10 additionne dix fois ne vaut pas 1,00.
        var total = Money.zero()
        repeat(10) { total += Money.ofMajor("0.10") }
        assertThat(total).isEqualTo(Money.ofMajor("1.00"))
        assertThat(total.minorUnits).isEqualTo(100L)
    }

    @Test
    fun `coerceAtLeastZero ne laisse jamais un solde negatif`() {
        val negative = Money.ofMinor(-500L)
        assertThat(negative.coerceAtLeastZero()).isEqualTo(Money.zero())
    }

    @Test
    fun `comparer deux devises differentes est refuse`() {
        val euros = Money.ofMinor(100, CurrencyCode.EUR)
        val dollars = Money.ofMinor(100, CurrencyCode.USD)
        runCatching { euros + dollars }.also { assertThat(it.isFailure).isTrue() }
        runCatching { euros > dollars }.also { assertThat(it.isFailure).isTrue() }
    }

    @Test
    fun `analyse des saisies francaises`() {
        assertThat(Money.parseUserInput("12,50")).isEqualTo(Money.ofMinor(1250))
        assertThat(Money.parseUserInput("12.50")).isEqualTo(Money.ofMinor(1250))
        assertThat(Money.parseUserInput("12,50 €")).isEqualTo(Money.ofMinor(1250))
        assertThat(Money.parseUserInput("  100 ")).isEqualTo(Money.ofMinor(10_000))
        assertThat(Money.parseUserInput("1 234,56")).isEqualTo(Money.ofMinor(123_456))
        assertThat(Money.parseUserInput("1.234,56")).isEqualTo(Money.ofMinor(123_456))
        assertThat(Money.parseUserInput("1,234.56")).isEqualTo(Money.ofMinor(123_456))
    }

    @Test
    fun `les saisies non interpretables sont rejetees`() {
        assertThat(Money.parseUserInput("")).isNull()
        assertThat(Money.parseUserInput("abc")).isNull()
        assertThat(Money.parseUserInput("12,5,5")).isNull()
        assertThat(Money.parseUserInput("--3")).isNull()
    }

    @Test
    fun `arrondi au centime le plus proche`() {
        assertThat(Money.ofMajor(BigDecimal("12.345")).minorUnits).isEqualTo(1235L)
        assertThat(Money.ofMajor(BigDecimal("12.344")).minorUnits).isEqualTo(1234L)
    }
}
