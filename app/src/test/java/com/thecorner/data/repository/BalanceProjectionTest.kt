package com.thecorner.data.repository

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import com.thecorner.fake.TestFixtures
import org.junit.Test
import java.time.Instant

class BalanceProjectionTest {

    private var sequence = 0

    private fun tx(
        previous: String,
        new: String,
        type: TransactionType,
        minutesAfterStart: Long = (++sequence).toLong(),
    ) = GiftCardTransaction(
        id = "tx-$sequence",
        giftCardId = "card-1",
        familyId = TestFixtures.FAMILY_ID,
        previousBalance = Money.ofMajor(previous),
        newBalance = Money.ofMajor(new),
        type = type,
        source = TransactionSource.MANUAL,
        occurredAt = startInstant.plusSeconds(minutesAfterStart * 60),
        recordedAt = startInstant.plusSeconds(minutesAfterStart * 60),
    )

    private val startInstant: Instant = TestFixtures.NOW

    @Test
    fun `journal nominal`() {
        val ledger = listOf(
            tx("0.00", "100.00", TransactionType.INITIAL),
            tx("100.00", "65.00", TransactionType.USAGE),
            tx("65.00", "40.00", TransactionType.USAGE),
        )
        assertThat(BalanceProjection.compute(ledger, CurrencyCode.EUR))
            .isEqualTo(Money.ofMajor("40.00"))
    }

    /**
     * Scénario de conflit n°8 du cahier des charges : deux membres enregistrent
     * chacun une dépense hors ligne, en partant du même solde.
     *
     * Les deux dépenses ont réellement eu lieu : elles doivent se cumuler, et non
     * s'écraser. Une stratégie « la dernière écriture gagne » aurait donné 80 € ou
     * 65 €, c'est-à-dire un solde faux dans les deux cas.
     */
    @Test
    fun `deux depenses concurrentes se cumulent au lieu de s'ecraser`() {
        val ledger = listOf(
            tx("0.00", "100.00", TransactionType.INITIAL),
            tx("100.00", "65.00", TransactionType.USAGE), // membre A : -35
            tx("100.00", "80.00", TransactionType.USAGE), // membre B : -20
        )
        assertThat(BalanceProjection.compute(ledger, CurrencyCode.EUR))
            .isEqualTo(Money.ofMajor("45.00"))
    }

    /**
     * Un solde officiellement confirmé par le marchand fait autorité et remet les
     * compteurs à plat, quelles que soient les estimations précédentes.
     */
    @Test
    fun `un releve officiel ecrase l'historique relatif`() {
        val ledger = listOf(
            tx("0.00", "100.00", TransactionType.INITIAL),
            tx("100.00", "65.00", TransactionType.USAGE),
            tx("65.00", "52.30", TransactionType.MERCHANT_CONFIRMATION),
            tx("52.30", "42.30", TransactionType.USAGE),
        )
        assertThat(BalanceProjection.compute(ledger, CurrencyCode.EUR))
            .isEqualTo(Money.ofMajor("42.30"))
    }

    @Test
    fun `le solde ne descend jamais sous zero`() {
        val ledger = listOf(
            tx("0.00", "20.00", TransactionType.INITIAL),
            tx("20.00", "5.00", TransactionType.USAGE),
            tx("20.00", "2.00", TransactionType.USAGE),
        )
        assertThat(BalanceProjection.compute(ledger, CurrencyCode.EUR)).isEqualTo(Money.zero())
    }

    /** Journal incomplet : on repart du solde connu, jamais de zéro. */
    @Test
    fun `un journal sans transaction initiale reste coherent`() {
        val ledger = listOf(
            tx("50.00", "150.00", TransactionType.RELOAD),
        )
        assertThat(BalanceProjection.compute(ledger, CurrencyCode.EUR))
            .isEqualTo(Money.ofMajor("150.00"))
    }

    @Test
    fun `journal vide donne zero`() {
        assertThat(BalanceProjection.compute(emptyList(), CurrencyCode.EUR))
            .isEqualTo(Money.zero())
    }

    @Test
    fun `dernier usage ignore la transaction initiale`() {
        val initial = tx("0.00", "100.00", TransactionType.INITIAL)
        val usage = tx("100.00", "65.00", TransactionType.USAGE)
        assertThat(BalanceProjection.lastUsageMillis(listOf(initial)))
            .isNull()
        assertThat(BalanceProjection.lastUsageMillis(listOf(initial, usage)))
            .isEqualTo(usage.occurredAt.toEpochMilli())
    }
}
