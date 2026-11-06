package com.thecorner.domain.usecase

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.IdGenerator
import com.thecorner.core.utils.Money
import com.thecorner.core.utils.flatMap
import com.thecorner.domain.model.CardSecrets
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.CredentialAvailability
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.SourceType
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import com.thecorner.domain.model.ValidityRule
import com.thecorner.domain.model.ocr.ScannedCodeFormat
import com.thecorner.domain.repository.CardSecretsRepository
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.repository.TransactionRepository
import java.time.LocalDate
import javax.inject.Inject

/** Données saisies pour créer une carte. */
data class NewGiftCardInput(
    val merchantName: String,
    val merchantCategory: MerchantCategory = MerchantCategory.DEFAULT,
    val cardName: String? = null,
    val originalAmount: Money,
    /** Solde actuel ; par défaut égal à la valeur faciale. */
    val remainingBalance: Money? = null,
    val cardNumber: String? = null,
    val pin: String? = null,
    val qrCodeContent: String? = null,
    val barcodeContent: String? = null,
    val barcodeFormat: ScannedCodeFormat? = null,
    val validityRule: ValidityRule = ValidityRule.Unknown,
    val activationDate: LocalDate? = null,
    val validityDescription: String? = null,
    val purchaseDate: LocalDate? = null,
    val ownerMemberId: String? = null,
    val notes: String? = null,
    val imageReference: String? = null,
    val sourceType: SourceType = SourceType.MANUAL,
    val status: CardStatus = CardStatus.ACTIVE,
)

/**
 * Crée une carte, chiffre ses identifiants confidentiels et journalise la
 * transaction INITIAL qui ancre le solde de départ.
 */
class CreateGiftCardUseCase @Inject constructor(
    private val giftCardRepository: GiftCardRepository,
    private val transactionRepository: TransactionRepository,
    private val secretsRepository: CardSecretsRepository,
    private val clock: AppClock,
    private val idGenerator: IdGenerator,
) {

    suspend operator fun invoke(
        input: NewGiftCardInput,
        familyId: String,
    ): DomainResult<GiftCard> {
        if (input.merchantName.isBlank()) {
            return DomainResult.Failure(DomainError.MerchantNameRequired)
        }
        if (input.originalAmount.isNegative) {
            return DomainResult.Failure(DomainError.InvalidAmount)
        }

        val balance = input.remainingBalance ?: input.originalAmount
        if (balance.currency != input.originalAmount.currency) {
            return DomainResult.Failure(DomainError.CurrencyMismatch)
        }
        if (balance.isNegative) {
            return DomainResult.Failure(DomainError.NegativeBalance)
        }
        if (balance > input.originalAmount) {
            return DomainResult.Failure(
                DomainError.BalanceAboveOriginal(
                    balanceMinor = balance.minorUnits,
                    originalMinor = input.originalAmount.minorUnits,
                ),
            )
        }

        val now = clock.now()
        val cardId = idGenerator.newId()

        val secrets = CardSecrets(
            giftCardId = cardId,
            cardNumber = input.cardNumber?.takeIf { it.isNotBlank() },
            pin = input.pin?.takeIf { it.isNotBlank() },
            qrCodeContent = input.qrCodeContent?.takeIf { it.isNotBlank() },
            barcodeContent = input.barcodeContent?.takeIf { it.isNotBlank() },
        )

        val card = GiftCard(
            id = cardId,
            familyId = familyId,
            merchantName = input.merchantName.trim(),
            merchantCategory = input.merchantCategory,
            cardName = input.cardName?.trim()?.takeIf { it.isNotEmpty() },
            originalAmount = input.originalAmount,
            remainingBalance = balance,
            credentials = CredentialAvailability.NONE,
            validityRule = input.validityRule,
            activationDate = input.activationDate,
            validityDescription = input.validityDescription?.trim()?.takeIf { it.isNotEmpty() },
            purchaseDate = input.purchaseDate,
            ownerMemberId = input.ownerMemberId,
            notes = input.notes?.trim()?.takeIf { it.isNotEmpty() },
            imageReference = input.imageReference,
            sourceType = input.sourceType,
            barcodeFormat = input.barcodeFormat,
            status = input.status,
            createdAt = now,
            updatedAt = now,
        )

        return giftCardRepository.createCard(card).flatMap { created ->
            val availability = if (secrets.isEmpty) {
                CredentialAvailability.NONE
            } else {
                when (val stored = secretsRepository.store(secrets)) {
                    is DomainResult.Failure -> return@flatMap stored
                    is DomainResult.Success -> stored.value
                }
            }

            val initial = GiftCardTransaction(
                id = idGenerator.newId(),
                giftCardId = created.id,
                familyId = familyId,
                previousBalance = Money.zero(balance.currency),
                newBalance = balance,
                type = TransactionType.INITIAL,
                source = TransactionSource.MANUAL,
                occurredAt = now,
                recordedAt = now,
                description = null,
                confirmed = true,
            )
            when (val appended = transactionRepository.appendTransaction(initial)) {
                is DomainResult.Failure -> appended
                is DomainResult.Success -> DomainResult.Success(
                    created.copy(credentials = availability),
                )
            }
        }
    }
}
