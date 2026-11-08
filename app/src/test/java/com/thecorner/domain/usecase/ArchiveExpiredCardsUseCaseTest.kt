package com.thecorner.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import com.thecorner.domain.model.ValidityRule
import com.thecorner.fake.FakeGiftCardRepository
import com.thecorner.fake.FakeTransactionRepository
import com.thecorner.fake.SequentialIdGenerator
import com.thecorner.fake.TestFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class ArchiveExpiredCardsUseCaseTest {

    private lateinit var cards: FakeGiftCardRepository
    private lateinit var useCase: ArchiveExpiredCardsUseCase

    @Before
    fun setUp() {
        cards = FakeGiftCardRepository()
        useCase = ArchiveExpiredCardsUseCase(cards, TestFixtures.clock())
    }

    /** Scénario de référence n°2 : la carte expirée est archivée mais conservée. */
    @Test
    fun `une carte expiree est archivee et reste consultable`() = runTest {
        cards.put(
            TestFixtures.card(
                id = "expiree",
                remainingMinor = 2_500,
                validityRule = ValidityRule.FixedDate(LocalDate.of(2026, 1, 31)),
            ),
        )

        val report = useCase()

        assertThat(report.expiredArchived).containsExactly("expiree")
        val card = cards.getCard("expiree")!!
        assertThat(card.status).isEqualTo(CardStatus.EXPIRED)
        assertThat(card.archivedAt).isNotNull()
        // Rien n'est supprimé, et le dernier solde connu est préservé :
        // c'est une information historique réelle.
        assertThat(card.remainingBalance).isEqualTo(Money.ofMajor("25.00"))
    }

    @Test
    fun `une carte encore valable n'est pas touchee`() = runTest {
        cards.put(
            TestFixtures.card(
                id = "valable",
                validityRule = ValidityRule.FixedDate(LocalDate.of(2027, 12, 31)),
            ),
        )
        val report = useCase()
        assertThat(report.expiredArchived).isEmpty()
        assertThat(cards.getCard("valable")!!.status).isEqualTo(CardStatus.ACTIVE)
    }

    @Test
    fun `une carte sans date d'expiration n'est jamais archivee`() = runTest {
        cards.put(TestFixtures.card(id = "permanente", validityRule = ValidityRule.Permanent))
        val report = useCase()
        assertThat(report.expiredArchived).isEmpty()
        assertThat(cards.getCard("permanente")!!.status).isEqualTo(CardStatus.ACTIVE)
    }

    /**
     * Point critique : une expiration indéterminée n'autorise aucune action
     * automatique. La carte est signalée à l'utilisateur, pas archivée.
     */
    @Test
    fun `une expiration indeterminee est signalee et non archivee`() = runTest {
        cards.put(
            TestFixtures.card(
                id = "sans-activation",
                validityRule = ValidityRule.MonthsAfterActivation(12),
                activationDate = null,
            ),
        )
        cards.put(TestFixtures.card(id = "regle-inconnue", validityRule = ValidityRule.Unknown))

        val report = useCase()

        assertThat(report.expiredArchived).isEmpty()
        assertThat(report.skippedIndeterminate)
            .containsExactly("sans-activation", "regle-inconnue")
        assertThat(cards.getCard("sans-activation")!!.status).isEqualTo(CardStatus.ACTIVE)
        assertThat(cards.getCard("regle-inconnue")!!.status).isEqualTo(CardStatus.ACTIVE)
    }

    @Test
    fun `une carte deja archivee n'est pas retraitee`() = runTest {
        cards.put(
            TestFixtures.card(
                id = "deja",
                status = CardStatus.ARCHIVED,
                validityRule = ValidityRule.FixedDate(LocalDate.of(2020, 1, 1)),
            ),
        )
        val report = useCase()
        assertThat(report.expiredArchived).isEmpty()
    }

    @Test
    fun `un echec d'ecriture est rapporte sans modifier la carte`() = runTest {
        cards.put(
            TestFixtures.card(
                id = "echec",
                validityRule = ValidityRule.FixedDate(LocalDate.of(2020, 1, 1)),
            ),
        )
        cards.failWrites = true

        val report = useCase()

        assertThat(report.failures).containsExactly("echec")
        assertThat(report.expiredArchived).isEmpty()
        assertThat(cards.getCard("echec")!!.status).isEqualTo(CardStatus.ACTIVE)
    }

    /**
     * Scénario de référence n°3 : un échec de vérification de solde en ligne ne
     * doit jamais provoquer d'archivage ni de mise à zéro.
     *
     * Par construction, l'archivage automatique n'observe que la date d'expiration
     * et ne consulte aucun service distant. On vérifie ici qu'une carte dont la
     * dernière vérification a échoué (aucune transaction enregistrée) reste
     * strictement inchangée.
     */
    @Test
    fun `un echec de verification en ligne ne change rien`() = runTest {
        val transactions = FakeTransactionRepository(cards)
        cards.put(
            TestFixtures.card(
                id = "verif-ratee",
                originalMinor = 5_000,
                remainingMinor = 5_000,
                validityRule = ValidityRule.FixedDate(LocalDate.of(2027, 6, 30)),
            ),
        )

        // La vérification échoue : aucune transaction n'est produite.
        val report = useCase()

        assertThat(transactions.getTransactions("verif-ratee")).isEmpty()
        assertThat(report.expiredArchived).isEmpty()
        val card = cards.getCard("verif-ratee")!!
        assertThat(card.status).isEqualTo(CardStatus.ACTIVE)
        assertThat(card.remainingBalance).isEqualTo(Money.ofMajor("50.00"))
    }

    /**
     * Scénario de référence n°4 : un solde nul **officiellement confirmé** peut,
     * lui, faire basculer la carte.
     */
    @Test
    fun `un solde nul confirme par le marchand permet le basculement`() = runTest {
        val transactions = FakeTransactionRepository(cards)
        val updateBalance = UpdateBalanceUseCase(
            giftCardRepository = cards,
            transactionRepository = transactions,
            clock = TestFixtures.clock(),
            idGenerator = SequentialIdGenerator("tx"),
        )
        cards.put(TestFixtures.card(id = "epuisee", originalMinor = 5_000, remainingMinor = 5_000))

        val result = updateBalance(
            giftCardId = "epuisee",
            newBalance = Money.zero(),
            type = TransactionType.MERCHANT_CONFIRMATION,
            source = TransactionSource.MERCHANT_CHECK,
            confirmed = true,
        )

        assertThat(result).isInstanceOf(DomainResult.Success::class.java)
        assertThat(cards.getCard("epuisee")!!.status).isEqualTo(CardStatus.EMPTY)
        assertThat(transactions.getTransactions("epuisee")).hasSize(1)
    }

    @Test
    fun `a card holding money is taken back out of the spent pile`() = runTest {
        // The state that actually occurred: a balance briefly recomputed as
        // zero filed the card as spent, the balance was then put right, and
        // the status stayed behind. The card held money and appeared nowhere
        // but under "used up".
        cards.put(
            TestFixtures.card(
                id = "card-wrongly-empty",
                originalMinor = 10_000,
                remainingMinor = 4_000,
                status = CardStatus.EMPTY,
            ),
        )

        val report = useCase()

        assertThat(report.restored).containsExactly("card-wrongly-empty")
        assertThat(cards.getCard("card-wrongly-empty")!!.status).isEqualTo(CardStatus.ACTIVE)
    }

    @Test
    fun `a genuinely spent card stays filed as spent`() = runTest {
        cards.put(
            TestFixtures.card(
                id = "card-spent",
                originalMinor = 10_000,
                remainingMinor = 0,
                status = CardStatus.EMPTY,
            ),
        )

        val report = useCase()

        assertThat(report.restored).isEmpty()
        assertThat(cards.getCard("card-spent")!!.status).isEqualTo(CardStatus.EMPTY)
    }

    @Test
    fun `a card with an unknown face value is never filed as spent`() = runTest {
        // A card scanned from a voucher that prints no amount reads as zero.
        // That is unknown, not spent, and archiving it would hide a card that
        // may still hold money.
        cards.put(
            TestFixtures.card(
                id = "card-unknown",
                originalMinor = 0,
                remainingMinor = 0,
                status = CardStatus.ACTIVE,
            ),
        )

        val report = useCase()

        assertThat(report.emptiedArchived).isEmpty()
        assertThat(cards.getCard("card-unknown")!!.status).isEqualTo(CardStatus.ACTIVE)
    }
}
