package com.thecorner.data.mapper

import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.Money
import com.thecorner.data.local.entity.GiftCardTransactionEntity
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.domain.model.SyncState
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import java.time.Instant

object TransactionMapper {

    fun toDomain(entity: GiftCardTransactionEntity): GiftCardTransaction {
        val currency = CurrencyCode.fromIsoOrDefault(entity.currency)
        return GiftCardTransaction(
            id = entity.id,
            giftCardId = entity.giftCardId,
            familyId = entity.familyId,
            previousBalance = Money(entity.previousBalanceMinor, currency),
            newBalance = Money(entity.newBalanceMinor, currency),
            type = decodeEnum(entity.type, TransactionType.entries, TransactionType.CORRECTION),
            source = decodeEnum(entity.source, TransactionSource.entries, TransactionSource.MANUAL),
            occurredAt = Instant.ofEpochMilli(entity.occurredAt),
            recordedAt = Instant.ofEpochMilli(entity.recordedAt),
            description = entity.description,
            confirmed = entity.confirmed,
            confirmationNote = entity.confirmationNote,
            syncState = decodeEnum(entity.syncState, SyncState.entries, SyncState.LOCAL_ONLY),
        )
    }

    fun toEntity(transaction: GiftCardTransaction): GiftCardTransactionEntity =
        GiftCardTransactionEntity(
            id = transaction.id,
            giftCardId = transaction.giftCardId,
            familyId = transaction.familyId,
            previousBalanceMinor = transaction.previousBalance.minorUnits,
            newBalanceMinor = transaction.newBalance.minorUnits,
            currency = transaction.newBalance.currency.isoCode,
            type = transaction.type.name,
            source = transaction.source.name,
            occurredAt = transaction.occurredAt.toEpochMilli(),
            recordedAt = transaction.recordedAt.toEpochMilli(),
            description = transaction.description,
            confirmed = transaction.confirmed,
            confirmationNote = transaction.confirmationNote,
            syncState = transaction.syncState.name,
        )

    private inline fun <reified T : Enum<T>> decodeEnum(
        raw: String?,
        values: List<T>,
        fallback: T,
    ): T = values.firstOrNull { it.name == raw } ?: fallback
}
