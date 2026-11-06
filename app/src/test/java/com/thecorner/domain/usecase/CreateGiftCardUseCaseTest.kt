package com.thecorner.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.TransactionType
import com.thecorner.domain.model.ValidityRule
import com.thecorner.fake.FakeCardSecretsRepository
import com.thecorner.fake.FakeGiftCardRepository
import com.thecorner.fake.FakeTransactionRepository
import com.thecorner.fake.SequentialIdGenerator
import com.thecorner.fake.TestFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class CreateGiftCardUseCaseTest {

    private lateinit var cards: FakeGiftCardRepository
    private lateinit var transactions: FakeTransactionRepository
    private lateinit var secrets: FakeCardSecretsRepository
    private lateinit var useCase: CreateGiftCardUseCase

    @Before
    fun setUp() {
        cards = FakeGiftCardRepository()
        transactions = FakeTransactionRepository(cards)
        secrets = FakeCardSecretsRepository()
        useCase = CreateGiftCardUseCase(
            giftCardRepository = cards,
            transactionRepository = transactions,
            secretsRepository = secrets,
            clock = TestFixtures.clock(),
            idGenerator = SequentialIdGenerator("card"),
        )
    }

    private fun input(
        merchant: String = "Fnac",
        original: String = "50.00",
        remaining: String? = null,
        cardNumber: String? = null,
        pin: String? = null,
        validityRule: ValidityRule = ValidityRule.Unknown,
        activationDate: LocalDate? = null,
    ) = NewGiftCardInput(
        merchantName = merchant,
        merchantCategory = MerchantCategory.CULTURE,
        originalAmount = Money.ofMajor(original),
        remainingBalance = remaining?.let { Money.ofMajor(it) },
        cardNumber = cardNumber,
        pin = pin,
        validityRule = validityRule,
        activationDate = activationDate,
    )

    @Test
    fun `creation nominale avec journalisation du solde initial`() = runTest {
        val result = useCase(input(), TestFixtures.FAMILY_ID)

        assertThat(result).isInstanceOf(DomainResult.Success::class.java)
        val card = (result as DomainResult.Success).value

        assertThat(card.merchantName).isEqualTo("Fnac")
        assertThat(card.originalAmount).isEqualTo(Money.ofMajor("50.00"))
        assertThat(card.remainingBalance).isEqualTo(Money.ofMajor("50.00"))

        val ledger = transactions.getTransactions(card.id)
        assertThat(ledger).hasSize(1)
        assertThat(ledger.first().type).isEqualTo(TransactionType.INITIAL)
        assertThat(ledger.first().previousBalance).isEqualTo(Money.zero())
        assertThat(ledger.first().newBalance).isEqualTo(Money.ofMajor("50.00"))
    }

    @Test
    fun `un solde partiel est accepte a la creation`() = runTest {
        val result = useCase(input(original = "100.00", remaining = "35.00"), TestFixtures.FAMILY_ID)
        val card = (result as DomainResult.Success).value

        assertThat(card.originalAmount).isEqualTo(Money.ofMajor("100.00"))
        assertThat(card.remainingBalance).isEqualTo(Money.ofMajor("35.00"))
        assertThat(card.consumedAmount).isEqualTo(Money.ofMajor("65.00"))
    }

    @Test
    fun `le nom du marchand est obligatoire`() = runTest {
        val result = useCase(input(merchant = "   "), TestFixtures.FAMILY_ID)
        assertThat((result as DomainResult.Failure).error)
            .isEqualTo(DomainError.MerchantNameRequired)
        assertThat(cards.cards.value).isEmpty()
    }

    @Test
    fun `un solde superieur a la valeur faciale est refuse`() = runTest {
        val result = useCase(
            input(original = "50.00", remaining = "80.00"),
            TestFixtures.FAMILY_ID,
        )
        assertThat((result as DomainResult.Failure).error)
            .isInstanceOf(DomainError.BalanceAboveOriginal::class.java)
    }

    /**
     * Les identifiants confidentiels ne doivent jamais apparaître sur le modèle
     * public : seule leur présence est exposée.
     */
    @Test
    fun `les identifiants sont stockes a part et seule leur presence est exposee`() = runTest {
        val result = useCase(
            input(cardNumber = "1234 5678 9012 3456", pin = "4821"),
            TestFixtures.FAMILY_ID,
        )
        val card = (result as DomainResult.Success).value

        assertThat(card.credentials.hasCardNumber).isTrue()
        assertThat(card.credentials.hasPin).isTrue()
        assertThat(card.credentials.hasQrCode).isFalse()
        assertThat(card.toString()).doesNotContain("1234 5678")
        assertThat(card.toString()).doesNotContain("4821")

        val revealed = (secrets.reveal(card.id) as DomainResult.Success).value
        assertThat(revealed.cardNumber).isEqualTo("1234 5678 9012 3456")
        assertThat(revealed.pin).isEqualTo("4821")
    }

    @Test
    fun `une carte sans identifiant n'a aucune disponibilite`() = runTest {
        val card = (useCase(input(), TestFixtures.FAMILY_ID) as DomainResult.Success).value
        assertThat(card.credentials.hasAny).isFalse()
    }

    @Test
    fun `la regle de validite est conservee telle quelle`() = runTest {
        val card = (
            useCase(
                input(
                    validityRule = ValidityRule.MonthsAfterActivation(12),
                    activationDate = LocalDate.of(2026, 3, 1),
                ),
                TestFixtures.FAMILY_ID,
            ) as DomainResult.Success
            ).value

        assertThat(card.validityRule).isEqualTo(ValidityRule.MonthsAfterActivation(12))
        assertThat(card.activationDate).isEqualTo(LocalDate.of(2026, 3, 1))
        assertThat(card.expirationStatus(LocalDate.of(2026, 6, 15)).resolvedDate)
            .isEqualTo(LocalDate.of(2027, 3, 1))
    }
}
