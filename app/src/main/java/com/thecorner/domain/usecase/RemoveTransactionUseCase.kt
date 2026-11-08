package com.thecorner.domain.usecase

import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.flatMap
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import com.thecorner.domain.repository.TransactionRepository
import javax.inject.Inject

/** What actually happened to the entry the user asked to remove. */
enum class RemovalOutcome {
    /** The row was deleted: nobody else had seen it. */
    REMOVED,

    /** The row was kept and cancelled by a reversal. */
    REVERSED,
}

/**
 * Undoes a balance entry.
 *
 * ## Why this is not always a deletion
 *
 * The ledger is append-only, and that is what makes shared balances safe:
 * two members who spend at the same time each add a row, both survive, and
 * every device recomputes the same balance. The server enforces it — it
 * rejects any attempt to delete a transaction.
 *
 * So an entry that has already reached the family cannot be removed. It is
 * cancelled instead by a reversal, which is both what the server permits and
 * what an honest history looks like: the mistake happened, and it was
 * corrected.
 *
 * An entry this device has not published yet is a different matter. No other
 * member has it and the server has never seen it, so deleting it loses
 * nothing and spares the user a correction line for a typo nobody noticed.
 *
 * ## The balance afterwards
 *
 * Recomputed from the ledger without the entry, not taken from the entry's
 * own previousBalance — that is only the right answer when the entry is the
 * last one, and the user is as likely to undo something from the middle.
 */
class RemoveTransactionUseCase @Inject constructor(
    private val transactions: TransactionRepository,
    private val updateBalance: UpdateBalanceUseCase,
) {

    suspend operator fun invoke(transactionId: String): DomainResult<RemovalOutcome> {
        val transaction = transactions.getTransaction(transactionId)
            ?: return DomainResult.Failure(DomainError.TransactionNotFound)

        return when (val removal = transactions.removeUnpublishedTransaction(transactionId)) {
            is DomainResult.Failure -> removal

            is DomainResult.Success ->
                if (removal.value) {
                    DomainResult.Success(RemovalOutcome.REMOVED)
                } else {
                    reverse(transaction.giftCardId, transactionId)
                }
        }
    }

    private suspend fun reverse(
        giftCardId: String,
        transactionId: String,
    ): DomainResult<RemovalOutcome> =
        transactions.balanceWithout(giftCardId, transactionId).flatMap { restored ->
            updateBalance(
                giftCardId = giftCardId,
                newBalance = restored,
                type = TransactionType.CORRECTION,
                source = TransactionSource.MANUAL,
                confirmed = true,
            ).map { RemovalOutcome.REVERSED }
        }
}

private inline fun <T, R> DomainResult<T>.map(transform: (T) -> R): DomainResult<R> =
    when (this) {
        is DomainResult.Success -> DomainResult.Success(transform(value))
        is DomainResult.Failure -> this
    }
