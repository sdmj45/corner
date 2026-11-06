package com.thecorner.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import com.thecorner.fake.FakeGiftCardRepository
import com.thecorner.fake.FakeTransactionRepository
import com.thecorner.fake.SequentialIdGenerator
import com.thecorner.fake.TestFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class UpdateBalanceUseCaseTest {

    private lateinit var cards: FakeGiftCardRepository
    private lateinit var transactions: FakeTransactionRepository
    private lateinit var useCase: UpdateBalanceUseCase

    @Before
    fun setUp() {
        cards = FakeGiftCardRepository()
        transactions = FakeTransactionRepository(cards)
        useCase = UpdateBalanceUseCase(
            giftCardRepository = cards,
            transactionRepository = transactions,
            clock = TestFixtures.clock(),
            idGenerator = SequentialIdGenerator("tx"),
        )
    }

    /** Scénario de référence n°1 du cahier des charges. */
    @Test
    fun `une carte de 100 euros utilisee pour 35 euros tombe a 65 euros`() = runTest {
        cards.put(TestFixtures.card(originalMinor = 10_000, remainingMinor = 10_000))

        val result = useCase(
            giftCardId = "card-1",
            newBalance = Money.ofMajor("65.00"),
            type = TransactionType.USAGE,
        )

        assertThat(result).isInstanceOf(DomainResult.Success::class.java)
        val success = (result as DomainResult.Success).value

        assertThat(success.card.remainingBalance).isEqualTo(Money.ofMajor("65.00"))
        // La valeur faciale ne bouge pas : elle ne doit jamais être confondue
        // avec le solde.
        assertThat(success.card.originalAmount).isEqualTo(Money.ofMajor("100.00"))
        assertThat(success.transaction.amountUsed).isEqualTo(Money.ofMajor("35.00"))
        assertThat(success.transaction.type).isEqualTo(TransactionType.USAGE)
        assertThat(success.markedEmpty).isFalse()
    }

    @Test
    fun `chaque mise a jour laisse une trace dans le journal`() = runTest {
        cards.put(TestFixtures.card(originalMinor = 10_000, remainingMinor = 10_000))

        useCase("card-1", Money.ofMajor("80.00"), TransactionType.USAGE)
        useCase("card-1", Money.ofMajor("55.00"), TransactionType.USAGE)
        useCase("card-1", Money.ofMajor("20.00"), TransactionType.USAGE)

        val ledger = transactions.getTransactions("card-1")
        assertThat(ledger).hasSize(3)
        assertThat(ledger.map { it.amountUsed.toBigDecimal().toPlainString() })
            .containsExactly("20.00", "25.00", "35.00")
            .inOrder()
        assertThat(cards.getCard("card-1")!!.remainingBalance).isEqualTo(Money.ofMajor("20.00"))
    }

    @Test
    fun `un solde nul confirme marque la carte comme epuisee`() = runTest {
        cards.put(TestFixtures.card(originalMinor = 5_000, remainingMinor = 5_000))

        val result = useCase(
            giftCardId = "card-1",
            newBalance = Money.zero(),
            type = TransactionType.USAGE,
            confirmed = true,
        )

        assertThat((result as DomainResult.Success).value.markedEmpty).isTrue()
        assertThat(cards.getCard("card-1")!!.status).isEqualTo(CardStatus.EMPTY)
    }

    /**
     * Garde-fou essentiel : un relevé non confirmé ne doit jamais provoquer de
     * changement de statut. C'est ce qui empêche un échec de vérification en ligne
     * d'archiver une carte encore valable.
     */
    @Test
    fun `un solde nul non confirme laisse la carte active`() = runTest {
        cards.put(TestFixtures.card(originalMinor = 5_000, remainingMinor = 5_000))

        val result = useCase(
            giftCardId = "card-1",
            newBalance = Money.zero(),
            type = TransactionType.USAGE,
            source = TransactionSource.MERCHANT_CHECK,
            confirmed = false,
        )

        assertThat((result as DomainResult.Success).value.markedEmpty).isFalse()
        assertThat(cards.getCard("card-1")!!.status).isEqualTo(CardStatus.ACTIVE)
    }

    @Test
    fun `un solde negatif est refuse`() = runTest {
        cards.put(TestFixtures.card())
        val result = useCase("card-1", Money.ofMinor(-100), TransactionType.USAGE)
        assertThat((result as DomainResult.Failure).error).isEqualTo(DomainError.NegativeBalance)
    }

    @Test
    fun `un solde identique ne cree pas de transaction vide`() = runTest {
        cards.put(TestFixtures.card(remainingMinor = 10_000))
        val result = useCase("card-1", Money.ofMajor("100.00"), TransactionType.USAGE)
        assertThat((result as DomainResult.Failure).error).isEqualTo(DomainError.UnchangedBalance)
        assertThat(transactions.getTransactions("card-1")).isEmpty()
    }

    @Test
    fun `une depense ne peut pas faire monter le solde`() = runTest {
        cards.put(TestFixtures.card(originalMinor = 10_000, remainingMinor = 5_000))
        val result = useCase("card-1", Money.ofMajor("80.00"), TransactionType.USAGE)
        assertThat((result as DomainResult.Failure).error).isEqualTo(DomainError.InvalidAmount)
    }

    @Test
    fun `depasser la valeur faciale est refuse hors rechargement`() = runTest {
        cards.put(TestFixtures.card(originalMinor = 10_000, remainingMinor = 5_000))
        val result = useCase("card-1", Money.ofMajor("150.00"), TransactionType.RELOAD)
        assertThat(result).isInstanceOf(DomainResult.Success::class.java)

        cards.put(TestFixtures.card(id = "card-2", originalMinor = 10_000, remainingMinor = 5_000))
        val refused = useCase("card-2", Money.ofMajor("150.00"), TransactionType.MERCHANT_CONFIRMATION)
        assertThat((refused as DomainResult.Failure).error)
            .isInstanceOf(DomainError.BalanceAboveOriginal::class.java)
    }

    @Test
    fun `une devise differente est refusee`() = runTest {
        cards.put(TestFixtures.card())
        val result = useCase(
            "card-1",
            Money.ofMinor(5_000, CurrencyCode.USD),
            TransactionType.USAGE,
        )
        assertThat((result as DomainResult.Failure).error).isEqualTo(DomainError.CurrencyMismatch)
    }

    @Test
    fun `une carte inexistante est signalee`() = runTest {
        val result = useCase("inconnue", Money.ofMajor("10.00"), TransactionType.USAGE)
        assertThat((result as DomainResult.Failure).error).isEqualTo(DomainError.CardNotFound)
    }
}
