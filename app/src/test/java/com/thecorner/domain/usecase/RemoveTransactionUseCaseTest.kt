package com.thecorner.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.SyncState
import com.thecorner.domain.model.TransactionType
import com.thecorner.fake.FakeGiftCardRepository
import com.thecorner.fake.FakeTransactionRepository
import com.thecorner.fake.SequentialIdGenerator
import com.thecorner.fake.TestFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/**
 * Undoing a balance entry.
 *
 * The property that must survive is the one the shared ledger rests on: a row
 * the family has already seen is never rewritten. Undoing such a row adds a
 * correction; only a row still on this device alone may actually go.
 */
class RemoveTransactionUseCaseTest {

    private lateinit var cards: FakeGiftCardRepository
    private lateinit var transactions: FakeTransactionRepository
    private lateinit var updateBalance: UpdateBalanceUseCase
    private lateinit var remove: RemoveTransactionUseCase

    @Before
    fun setUp() {
        cards = FakeGiftCardRepository()
        transactions = FakeTransactionRepository(cards)
        updateBalance = UpdateBalanceUseCase(
            giftCardRepository = cards,
            transactionRepository = transactions,
            clock = TestFixtures.clock(),
            idGenerator = SequentialIdGenerator("tx"),
        )
        remove = RemoveTransactionUseCase(transactions, updateBalance)
    }

    /** Marks everything recorded so far as already shared with the family. */
    private fun markAllPublished() {
        transactions.ledger.value =
            transactions.ledger.value.map { it.copy(syncState = SyncState.SYNCED) }
    }

    private fun lastId(): String = transactions.ledger.value.last().id

    /** A real card always opens with an INITIAL entry; so must the fixture. */
    private suspend fun seedCard() {
        cards.put(TestFixtures.card(originalMinor = 10_000, remainingMinor = 0))
        updateBalance("card-1", Money.ofMinor(10_000), TransactionType.INITIAL)
    }

    @Test
    fun `an unpublished entry is removed outright`() = runTest {
        seedCard()
        updateBalance("card-1", Money.ofMinor(9_000), TransactionType.USAGE)
        val typo = lastId()

        val result = remove(typo)

        assertThat((result as DomainResult.Success).value).isEqualTo(RemovalOutcome.REMOVED)
        assertThat(transactions.ledger.value.map { it.id }).doesNotContain(typo)
        assertThat(cards.getCard("card-1")!!.remainingBalance).isEqualTo(Money.ofMinor(10_000))
    }

    @Test
    fun `a published entry is kept and corrected instead`() = runTest {
        // The shared ledger is never rewritten: the server would refuse, and
        // another member may already hold the row.
        seedCard()
        updateBalance("card-1", Money.ofMinor(6_000), TransactionType.USAGE)
        markAllPublished()
        val shared = lastId()

        val result = remove(shared)

        assertThat((result as DomainResult.Success).value).isEqualTo(RemovalOutcome.REVERSED)
        assertThat(transactions.ledger.value.map { it.id }).contains(shared)
        assertThat(cards.getCard("card-1")!!.remainingBalance).isEqualTo(Money.ofMinor(10_000))
    }

    @Test
    fun `undoing an entry from the middle restores the right balance`() = runTest {
        // The trap: an entry's own previousBalance is the right answer only
        // when it is the last one.
        seedCard()
        updateBalance("card-1", Money.ofMinor(7_000), TransactionType.USAGE)
        val mistake = lastId()
        updateBalance("card-1", Money.ofMinor(5_000), TransactionType.USAGE)
        markAllPublished()

        remove(mistake)

        // Without the 30 EUR mistake: 100 - 20 = 80.
        assertThat(cards.getCard("card-1")!!.remainingBalance).isEqualTo(Money.ofMinor(8_000))
    }

    @Test
    fun `an unknown entry is reported, not silently ignored`() = runTest {
        assertThat(remove("inexistant")).isInstanceOf(DomainResult.Failure::class.java)
    }

    @Test
    fun `undoing the only entry leaves the balance alone instead of zeroing it`() = runTest {
        // An empty ledger says nothing about the balance. Writing the zero a
        // projection of nothing produces would empty a card that still holds
        // money, and an emptied card gets archived out of sight.
        cards.put(TestFixtures.card(originalMinor = 10_000, remainingMinor = 10_000))
        updateBalance("card-1", Money.ofMinor(9_000), TransactionType.USAGE)

        remove(lastId())

        assertThat(cards.getCard("card-1")!!.remainingBalance)
            .isNotEqualTo(Money.ofMinor(0))
    }
}
