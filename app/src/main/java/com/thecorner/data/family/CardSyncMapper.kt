package com.thecorner.data.family

import com.google.firebase.Timestamp
import com.thecorner.core.security.FamilyKeyCipher
import com.thecorner.core.security.SecretCipher
import com.thecorner.core.utils.TextNormalizer
import com.thecorner.data.local.entity.GiftCardEntity
import com.thecorner.data.local.entity.GiftCardTransactionEntity

/**
 * Converts a card between its local row and its remote document.
 *
 * ## Two fields deliberately absent from the remote document
 *
 * **The balance.** It is a projection of the ledger, and the ledger
 * synchronises by union. Publishing the balance would let a device that has
 * not yet seen a concurrent purchase overwrite it with a stale figure — money
 * lost on the very first simultaneous spend. By never putting it on the wire,
 * recomputing it locally after every merge is not a discipline to remember but
 * the only thing possible.
 *
 * **The image.** It is a path inside this device's private storage, which
 * means nothing elsewhere. Card images are not shared at all, because Cloud
 * Storage now requires a billing account.
 *
 * ## Credentials
 *
 * On disk, card numbers and PINs are encrypted with a key held in this
 * device's key store, which by design cannot leave it. Sharing therefore means
 * decrypting with the device key and re-encrypting with the family key, here,
 * on the device. What travels is ciphertext the server cannot read.
 */
class CardSyncMapper(
    private val deviceCipher: SecretCipher,
    private val familyCipher: FamilyKeyCipher,
) {

    fun toRemote(card: GiftCardEntity): Map<String, Any?> = mapOf(
        FIELD_FAMILY_ID to card.familyId,
        FIELD_VERSION to card.version,
        FIELD_UPDATED_BY to requireNotNull(card.ownerMemberId) { "ownerMemberId" },
        FIELD_UPDATED_AT to Timestamp(card.updatedAt / 1000, 0),

        FIELD_MERCHANT_NAME to card.merchantName,
        FIELD_MERCHANT_CATEGORY to card.merchantCategory,
        FIELD_CARD_NAME to card.cardName,
        FIELD_ORIGINAL_AMOUNT to card.originalAmountMinor,
        FIELD_CURRENCY to card.currency,
        FIELD_VALIDITY_RULE to card.validityRule,
        FIELD_ACTIVATION_DAY to card.activationEpochDay,
        FIELD_VALIDITY_DESCRIPTION to card.validityDescription,
        FIELD_PURCHASE_DAY to card.purchaseEpochDay,
        FIELD_NOTES to card.notes,
        FIELD_SOURCE_TYPE to card.sourceType,
        FIELD_BARCODE_FORMAT to card.barcodeFormat,
        FIELD_STATUS to card.status,
        FIELD_CREATED_AT to card.createdAt,
        FIELD_ARCHIVED_AT to card.archivedAt,
        FIELD_LAST_USED_AT to card.lastUsedAt,

        FIELD_CARD_NUMBER to reseal(card.cardNumberCipher),
        FIELD_PIN to reseal(card.pinCipher),
        FIELD_QR to reseal(card.qrCodeCipher),
        FIELD_BARCODE to reseal(card.barcodeCipher),
    )

    /**
     * @param existing the local row, when there is one. Its balance and image
     *   are preserved, since the remote document carries neither.
     */
    fun toEntity(
        id: String,
        data: Map<String, Any?>,
        existing: GiftCardEntity?,
    ): GiftCardEntity? {
        val familyId = data[FIELD_FAMILY_ID] as? String ?: return null
        val merchantName = data[FIELD_MERCHANT_NAME] as? String ?: return null
        val createdAt = (data[FIELD_CREATED_AT] as? Number)?.toLong() ?: 0L
        return GiftCardEntity(
            id = id,
            familyId = familyId,
            merchantName = merchantName,
            // Derived, so recomputed rather than trusted from the wire.
            merchantNameNormalized = TextNormalizer.normalize(merchantName),
            merchantCategory = data[FIELD_MERCHANT_CATEGORY] as? String ?: "DEFAULT",
            cardName = data[FIELD_CARD_NAME] as? String,
            originalAmountMinor = (data[FIELD_ORIGINAL_AMOUNT] as? Number)?.toLong() ?: 0L,
            // Never read from the remote document. Recomputed from the merged
            // ledger; until then the local figure stands.
            remainingBalanceMinor = existing?.remainingBalanceMinor ?: 0L,
            currency = data[FIELD_CURRENCY] as? String ?: "EUR",
            validityRule = data[FIELD_VALIDITY_RULE] as? String ?: "UNKNOWN",
            activationEpochDay = (data[FIELD_ACTIVATION_DAY] as? Number)?.toLong(),
            // Derived from the rule, recomputed by the caller.
            resolvedExpirationEpochDay = existing?.resolvedExpirationEpochDay,
            validityDescription = data[FIELD_VALIDITY_DESCRIPTION] as? String,
            purchaseEpochDay = (data[FIELD_PURCHASE_DAY] as? Number)?.toLong(),
            ownerMemberId = data[FIELD_UPDATED_BY] as? String,
            notes = data[FIELD_NOTES] as? String,
            // Strictly local: a path in another device's storage would be a
            // dangling reference here.
            imageReference = existing?.imageReference,
            sourceType = data[FIELD_SOURCE_TYPE] as? String ?: "MANUAL",
            barcodeFormat = data[FIELD_BARCODE_FORMAT] as? String,
            status = data[FIELD_STATUS] as? String ?: "ACTIVE",
            syncState = "SYNCED",
            version = (data[FIELD_VERSION] as? Number)?.toLong() ?: 1L,
            createdAt = createdAt,
            updatedAt = (data[FIELD_UPDATED_AT] as? Timestamp)?.seconds?.times(1000) ?: createdAt,
            archivedAt = (data[FIELD_ARCHIVED_AT] as? Number)?.toLong(),
            lastUsedAt = (data[FIELD_LAST_USED_AT] as? Number)?.toLong(),
            cardNumberCipher = unseal(data[FIELD_CARD_NUMBER] as? String),
            pinCipher = unseal(data[FIELD_PIN] as? String),
            qrCodeCipher = unseal(data[FIELD_QR] as? String),
            barcodeCipher = unseal(data[FIELD_BARCODE] as? String),
        )
    }

    fun transactionToRemote(tx: GiftCardTransactionEntity): Map<String, Any?> = mapOf(
        FIELD_FAMILY_ID to tx.familyId,
        FIELD_GIFT_CARD_ID to tx.giftCardId,
        FIELD_RECORDED_BY to tx.recordedBy,
        FIELD_PREVIOUS_BALANCE to tx.previousBalanceMinor,
        FIELD_NEW_BALANCE to tx.newBalanceMinor,
        FIELD_CURRENCY to tx.currency,
        FIELD_TYPE to tx.type,
        FIELD_SOURCE to tx.source,
        FIELD_OCCURRED_AT to tx.occurredAt,
        FIELD_RECORDED_AT to tx.recordedAt,
        FIELD_DESCRIPTION to tx.description,
        FIELD_CONFIRMED to tx.confirmed,
        FIELD_CONFIRMATION_NOTE to tx.confirmationNote,
    )

    fun transactionToEntity(id: String, data: Map<String, Any?>): GiftCardTransactionEntity? {
        val familyId = data[FIELD_FAMILY_ID] as? String ?: return null
        val cardId = data[FIELD_GIFT_CARD_ID] as? String ?: return null
        return GiftCardTransactionEntity(
            id = id,
            giftCardId = cardId,
            familyId = familyId,
            previousBalanceMinor = (data[FIELD_PREVIOUS_BALANCE] as? Number)?.toLong() ?: 0L,
            newBalanceMinor = (data[FIELD_NEW_BALANCE] as? Number)?.toLong() ?: 0L,
            currency = data[FIELD_CURRENCY] as? String ?: "EUR",
            type = data[FIELD_TYPE] as? String ?: "USAGE",
            source = data[FIELD_SOURCE] as? String ?: "MANUAL",
            occurredAt = (data[FIELD_OCCURRED_AT] as? Number)?.toLong() ?: 0L,
            recordedAt = (data[FIELD_RECORDED_AT] as? Number)?.toLong() ?: 0L,
            description = data[FIELD_DESCRIPTION] as? String,
            confirmed = data[FIELD_CONFIRMED] as? Boolean ?: false,
            confirmationNote = data[FIELD_CONFIRMATION_NOTE] as? String,
            syncState = "SYNCED",
        )
    }

    /** Device envelope to family envelope. Plaintext exists only in between. */
    private fun reseal(deviceEnvelope: String?): String? {
        val envelope = deviceEnvelope?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { familyCipher.encrypt(deviceCipher.decrypt(envelope)) }.getOrNull()
    }

    /** Family envelope to device envelope. */
    private fun unseal(familyEnvelope: String?): String? {
        val envelope = familyEnvelope?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { deviceCipher.encrypt(familyCipher.decrypt(envelope)) }.getOrNull()
    }

    companion object {
        const val FIELD_FAMILY_ID = "familyId"
        const val FIELD_VERSION = "version"
        const val FIELD_UPDATED_BY = "updatedBy"
        const val FIELD_UPDATED_AT = "updatedAt"
        const val FIELD_MERCHANT_NAME = "merchantName"
        const val FIELD_MERCHANT_CATEGORY = "merchantCategory"
        const val FIELD_CARD_NAME = "cardName"
        const val FIELD_ORIGINAL_AMOUNT = "originalAmountMinor"
        const val FIELD_CURRENCY = "currency"
        const val FIELD_VALIDITY_RULE = "validityRule"
        const val FIELD_ACTIVATION_DAY = "activationEpochDay"
        const val FIELD_VALIDITY_DESCRIPTION = "validityDescription"
        const val FIELD_PURCHASE_DAY = "purchaseEpochDay"
        const val FIELD_NOTES = "notes"
        const val FIELD_SOURCE_TYPE = "sourceType"
        const val FIELD_BARCODE_FORMAT = "barcodeFormat"
        const val FIELD_STATUS = "status"
        const val FIELD_CREATED_AT = "createdAt"
        const val FIELD_ARCHIVED_AT = "archivedAt"
        const val FIELD_LAST_USED_AT = "lastUsedAt"
        const val FIELD_CARD_NUMBER = "cardNumberSealed"
        const val FIELD_PIN = "pinSealed"
        const val FIELD_QR = "qrCodeSealed"
        const val FIELD_BARCODE = "barcodeSealed"

        const val FIELD_GIFT_CARD_ID = "giftCardId"
        const val FIELD_RECORDED_BY = "recordedBy"
        const val FIELD_PREVIOUS_BALANCE = "previousBalanceMinor"
        const val FIELD_NEW_BALANCE = "newBalanceMinor"
        const val FIELD_TYPE = "type"
        const val FIELD_SOURCE = "source"
        const val FIELD_OCCURRED_AT = "occurredAt"
        const val FIELD_RECORDED_AT = "recordedAt"
        const val FIELD_DESCRIPTION = "description"
        const val FIELD_CONFIRMED = "confirmed"
        const val FIELD_CONFIRMATION_NOTE = "confirmationNote"
    }
}
