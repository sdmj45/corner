package com.thecorner.domain.model

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.Money
import com.thecorner.fake.TestFixtures
import org.junit.Test
import java.time.LocalDate

class GiftCardTest {

    private val today = LocalDate.of(2026, 6, 15)

    @Test
    fun `montant consomme et ratio restant`() {
        val card = TestFixtures.card(originalMinor = 10_000, remainingMinor = 6_500)
        assertThat(card.consumedAmount).isEqualTo(Money.ofMajor("35.00"))
        assertThat(card.remainingRatio).isWithin(0.0001f).of(0.65f)
    }

    @Test
    fun `une valeur faciale nulle ne provoque pas de division par zero`() {
        val card = TestFixtures.card(originalMinor = 0, remainingMinor = 0)
        assertThat(card.remainingRatio).isEqualTo(0f)
        assertThat(card.consumedAmount).isEqualTo(Money.zero())
    }

    @Test
    fun `une carte utilisable requiert un statut actif un solde et une validite`() {
        val valable = TestFixtures.card(
            remainingMinor = 1_000,
            validityRule = ValidityRule.FixedDate(LocalDate.of(2027, 1, 1)),
        )
        assertThat(valable.isSpendable(today)).isTrue()

        val sansSolde = valable.copy(remainingBalance = Money.zero())
        assertThat(sansSolde.isSpendable(today)).isFalse()

        val expiree = valable.copy(
            validityRule = ValidityRule.FixedDate(LocalDate.of(2025, 1, 1)),
        )
        assertThat(expiree.isSpendable(today)).isFalse()

        val archivee = valable.copy(status = CardStatus.ARCHIVED)
        assertThat(archivee.isSpendable(today)).isFalse()
    }

    @Test
    fun `une expiration indeterminee n'empeche pas d'utiliser la carte`() {
        // On ne bloque pas l'utilisateur sur une information qu'on ignore.
        val card = TestFixtures.card(
            remainingMinor = 1_000,
            validityRule = ValidityRule.MonthsAfterActivation(12),
            activationDate = null,
        )
        assertThat(card.isSpendable(today)).isTrue()
    }

    @Test
    fun `une carte doit avoir un marchand`() {
        val failure = runCatching { TestFixtures.card(merchantName = "  ") }
        assertThat(failure.isFailure).isTrue()
    }

    @Test
    fun `valeur faciale et solde doivent partager la devise`() {
        val failure = runCatching {
            TestFixtures.card().copy(
                remainingBalance = Money.ofMinor(100, CurrencyCode.USD),
            )
        }
        assertThat(failure.isFailure).isTrue()
    }
}
