package com.thecorner.domain.usecase

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.IdGenerator
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.repository.TransactionRepository
import java.time.Instant
import javax.inject.Inject

/** Résultat d'une mise à jour de solde. */
data class BalanceUpdateResult(
    val card: GiftCard,
    val transaction: GiftCardTransaction,
    /** Vrai si la carte vient de passer au statut EMPTY suite à un solde nul confirmé. */
    val markedEmpty: Boolean,
)

/**
 * Point d'entrée **unique** pour faire évoluer le solde d'une carte.
 *
 * Exemple du cahier des charges :
 *   valeur faciale 100 €, solde précédent 100 €, nouveau solde 65 €
 *   -> montant utilisé 35 €, une transaction USAGE est journalisée.
 *
 * Garde-fous appliqués ici, et nulle part ailleurs :
 * - un solde négatif est refusé ;
 * - un solde inchangé est refusé (évite les transactions vides) ;
 * - une dépense doit faire baisser le solde, un rechargement le faire monter ;
 * - dépasser la valeur faciale n'est permis que pour un rechargement ou une correction ;
 * - le passage au statut EMPTY n'a lieu que si le solde nul est **confirmé**.
 *
 * Aucune réponse d'IA ne peut atteindre ce code : [TransactionSource] ne comporte
 * volontairement pas de valeur « IA », et les propositions de l'assistant doivent
 * être confirmées par l'utilisateur, ce qui en fait une saisie MANUAL.
 */
class UpdateBalanceUseCase @Inject constructor(
    private val giftCardRepository: GiftCardRepository,
    private val transactionRepository: TransactionRepository,
    private val clock: AppClock,
    private val idGenerator: IdGenerator,
) {

    suspend operator fun invoke(
        giftCardId: String,
        newBalance: Money,
        type: TransactionType,
        source: TransactionSource = TransactionSource.MANUAL,
        description: String? = null,
        confirmed: Boolean = true,
        occurredAt: Instant? = null,
    ): DomainResult<BalanceUpdateResult> {
        val card = giftCardRepository.getCard(giftCardId)
            ?: return DomainResult.Failure(DomainError.CardNotFound)

        val previousBalance = card.remainingBalance

        if (newBalance.currency != previousBalance.currency) {
            return DomainResult.Failure(DomainError.CurrencyMismatch)
        }
        if (newBalance.isNegative) {
            return DomainResult.Failure(DomainError.NegativeBalance)
        }
        if (newBalance == previousBalance) {
            return DomainResult.Failure(DomainError.UnchangedBalance)
        }
        when (type) {
            TransactionType.USAGE, TransactionType.DEPLETION ->
                if (newBalance > previousBalance) {
                    return DomainResult.Failure(DomainError.InvalidAmount)
                }

            TransactionType.RELOAD ->
                if (newBalance < previousBalance) {
                    return DomainResult.Failure(DomainError.InvalidAmount)
                }

            else -> Unit
        }
        val exceedsFaceValue = newBalance > card.originalAmount
        val allowedToExceed = type == TransactionType.RELOAD || type == TransactionType.CORRECTION
        if (exceedsFaceValue && !allowedToExceed) {
            return DomainResult.Failure(
                DomainError.BalanceAboveOriginal(
                    balanceMinor = newBalance.minorUnits,
                    originalMinor = card.originalAmount.minorUnits,
                ),
            )
        }

        val now = clock.now()
        val transaction = GiftCardTransaction(
            id = idGenerator.newId(),
            giftCardId = card.id,
            familyId = card.familyId,
            previousBalance = previousBalance,
            newBalance = newBalance,
            type = type,
            source = source,
            occurredAt = occurredAt ?: now,
            recordedAt = now,
            description = description,
            confirmed = confirmed,
        )

        return when (val appended = transactionRepository.appendTransaction(transaction)) {
            is DomainResult.Failure -> appended
            is DomainResult.Success -> {
                // Un solde nul ne fait basculer la carte en EMPTY que s'il est confirmé.
                // Un relevé non confirmé (p. ex. lecture incertaine) laisse la carte active.
                val shouldMarkEmpty = newBalance.isZero &&
                    confirmed &&
                    card.status == CardStatus.ACTIVE

                if (shouldMarkEmpty) {
                    giftCardRepository.setStatus(
                        id = card.id,
                        status = CardStatus.EMPTY,
                        archivedAt = now,
                        updatedAt = now,
                    )
                }

                val refreshed = giftCardRepository.getCard(card.id)
                    ?: return DomainResult.Failure(DomainError.CardNotFound)

                DomainResult.Success(
                    BalanceUpdateResult(
                        card = refreshed,
                        transaction = appended.value,
                        markedEmpty = shouldMarkEmpty,
                    ),
                )
            }
        }
    }
}
