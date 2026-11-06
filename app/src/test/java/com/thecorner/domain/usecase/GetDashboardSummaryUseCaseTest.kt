package com.thecorner.domain.usecase

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.ValidityRule
import com.thecorner.fake.FakeGiftCardRepository
import com.thecorner.fake.FakeTransactionRepository
import com.thecorner.fake.TestFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class GetDashboardSummaryUseCaseTest {

    private lateinit var cards: FakeGiftCardRepository
    private lateinit var transactions: FakeTransactionRepository
    private lateinit var useCase: GetDashboardSummaryUseCase

    @Before
    fun setUp() {
        cards = FakeGiftCardRepository()
        transactions = FakeTransactionRepository(cards)
        useCase = GetDashboardSummaryUseCase(cards, transactions, TestFixtures.clock())
    }

    @Test
    fun `les totaux sont calcules a partir de la base locale`() = runTest {
        cards.put(TestFixtures.card(id = "a", originalMinor = 10_000, remainingMinor = 6_500))
        cards.put(TestFixtures.card(id = "b", originalMinor = 5_000, remainingMinor = 5_000))
        cards.put(TestFixtures.card(id = "c", originalMinor = 2_000, remainingMinor = 0))

        useCase().test {
            val summary = awaitItem()
            assertThat(summary.totalOriginalValue).isEqualTo(Money.ofMajor("170.00"))
            assertThat(summary.totalRemainingBalance).isEqualTo(Money.ofMajor("115.00"))
            assertThat(summary.totalConsumed).isEqualTo(Money.ofMajor("55.00"))
            assertThat(summary.activeCardCount).isEqualTo(3)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `les cartes archivees sortent des totaux mais restent comptees`() = runTest {
        cards.put(TestFixtures.card(id = "active", originalMinor = 10_000, remainingMinor = 10_000))
        cards.put(
            TestFixtures.card(
                id = "archivee",
                originalMinor = 9_900,
                remainingMinor = 9_900,
                status = CardStatus.ARCHIVED,
            ),
        )
        cards.put(
            TestFixtures.card(
                id = "expiree",
                originalMinor = 8_800,
                remainingMinor = 8_800,
                status = CardStatus.EXPIRED,
            ),
        )

        useCase().test {
            val summary = awaitItem()
            assertThat(summary.totalRemainingBalance).isEqualTo(Money.ofMajor("100.00"))
            assertThat(summary.activeCardCount).isEqualTo(1)
            assertThat(summary.archivedCount).isEqualTo(1)
            assertThat(summary.expiredCount).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `le comptage des expirations proches respecte la fenetre choisie`() = runTest {
        // Aujourd'hui = 15/06/2026 (horloge figée).
        cards.put(
            TestFixtures.card(
                id = "dans-10-jours",
                validityRule = ValidityRule.FixedDate(LocalDate.of(2026, 6, 25)),
            ),
        )
        cards.put(
            TestFixtures.card(
                id = "dans-60-jours",
                validityRule = ValidityRule.FixedDate(LocalDate.of(2026, 8, 14)),
            ),
        )

        useCase(expiringWithinDays = 30L).test {
            assertThat(awaitItem().expiringSoonCount).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }

        useCase(expiringWithinDays = 90L).test {
            assertThat(awaitItem().expiringSoonCount).isEqualTo(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `les cartes a expiration indeterminee sont comptees separement`() = runTest {
        cards.put(
            TestFixtures.card(
                id = "sans-activation",
                validityRule = ValidityRule.MonthsAfterActivation(6),
            ),
        )
        cards.put(TestFixtures.card(id = "permanente", validityRule = ValidityRule.Permanent))

        useCase().test {
            val summary = awaitItem()
            assertThat(summary.indeterminateExpirationCount).isEqualTo(1)
            assertThat(summary.expiringSoonCount).isEqualTo(0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `tableau de bord vide`() = runTest {
        useCase().test {
            val summary = awaitItem()
            assertThat(summary.hasAnyCard).isFalse()
            assertThat(summary.totalRemainingBalance).isEqualTo(Money.zero())
            cancelAndIgnoreRemainingEvents()
        }
    }
}
