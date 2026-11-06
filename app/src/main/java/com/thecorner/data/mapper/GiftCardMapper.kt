package com.thecorner.data.mapper

import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.ExpirationCalculator
import com.thecorner.core.utils.Money
import com.thecorner.core.utils.TextNormalizer
import com.thecorner.data.local.entity.GiftCardEntity
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.CredentialAvailability
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.SourceType
import com.thecorner.domain.model.SyncState
import com.thecorner.domain.model.ocr.ScannedCodeFormat
import com.thecorner.domain.model.ValidityRule
import java.time.Instant
import java.time.LocalDate

/**
 * Conversion entité <-> modèle de domaine.
 *
 * Le mapper ne touche jamais aux valeurs en clair des identifiants : il se contente
 * de déduire leur *présence* à partir des colonnes chiffrées.
 *
 * Les énumérations sont décodées de façon tolérante : une valeur inconnue (base
 * écrite par une version plus récente, donnée corrompue) retombe sur une valeur par
 * défaut sûre au lieu de faire planter l'application.
 */
object GiftCardMapper {

    fun toDomain(entity: GiftCardEntity): GiftCard {
        val currency = CurrencyCode.fromIsoOrDefault(entity.currency)
        return GiftCard(
            id = entity.id,
            familyId = entity.familyId,
            merchantName = entity.merchantName,
            merchantCategory = decodeEnum(
                entity.merchantCategory,
                MerchantCategory.entries,
                MerchantCategory.DEFAULT,
            ),
            cardName = entity.cardName,
            originalAmount = Money(entity.originalAmountMinor, currency),
            remainingBalance = Money(entity.remainingBalanceMinor, currency),
            credentials = CredentialAvailability(
                hasCardNumber = !entity.cardNumberCipher.isNullOrEmpty(),
                hasPin = !entity.pinCipher.isNullOrEmpty(),
                hasQrCode = !entity.qrCodeCipher.isNullOrEmpty(),
                hasBarcode = !entity.barcodeCipher.isNullOrEmpty(),
            ),
            validityRule = ValidityRule.decode(entity.validityRule),
            activationDate = entity.activationEpochDay?.let(LocalDate::ofEpochDay),
            validityDescription = entity.validityDescription,
            purchaseDate = entity.purchaseEpochDay?.let(LocalDate::ofEpochDay),
            ownerMemberId = entity.ownerMemberId,
            notes = entity.notes,
            imageReference = entity.imageReference,
            sourceType = decodeEnum(entity.sourceType, SourceType.entries, SourceType.MANUAL),
            barcodeFormat = entity.barcodeFormat?.let {
                ScannedCodeFormat.entries.firstOrNull { format -> format.name == it }
            },
            status = decodeEnum(entity.status, CardStatus.entries, CardStatus.ACTIVE),
            syncState = decodeEnum(entity.syncState, SyncState.entries, SyncState.LOCAL_ONLY),
            version = entity.version,
            createdAt = Instant.ofEpochMilli(entity.createdAt),
            updatedAt = Instant.ofEpochMilli(entity.updatedAt),
            archivedAt = entity.archivedAt?.let(Instant::ofEpochMilli),
            lastUsedAt = entity.lastUsedAt?.let(Instant::ofEpochMilli),
        )
    }

    /**
     * Conversion vers l'entité.
     *
     * Les colonnes chiffrées existantes sont préservées : ce mapper ne sert qu'aux
     * métadonnées, les identifiants sont écrits par un chemin dédié.
     */
    fun toEntity(
        card: GiftCard,
        existing: GiftCardEntity? = null,
    ): GiftCardEntity = GiftCardEntity(
        id = card.id,
        familyId = card.familyId,
        merchantName = card.merchantName,
        merchantNameNormalized = TextNormalizer.normalize(card.merchantName),
        merchantCategory = card.merchantCategory.name,
        cardName = card.cardName,
        originalAmountMinor = card.originalAmount.minorUnits,
        remainingBalanceMinor = card.remainingBalance.minorUnits,
        currency = card.originalAmount.currency.isoCode,
        validityRule = ValidityRule.encode(card.validityRule),
        activationEpochDay = card.activationDate?.toEpochDay(),
        resolvedExpirationEpochDay = ExpirationCalculator
            .resolveDate(card.validityRule, card.activationDate)
            ?.toEpochDay(),
        validityDescription = card.validityDescription,
        purchaseEpochDay = card.purchaseDate?.toEpochDay(),
        ownerMemberId = card.ownerMemberId,
        notes = card.notes,
        imageReference = card.imageReference,
        sourceType = card.sourceType.name,
        barcodeFormat = card.barcodeFormat?.name,
        status = card.status.name,
        syncState = card.syncState.name,
        version = card.version,
        createdAt = card.createdAt.toEpochMilli(),
        updatedAt = card.updatedAt.toEpochMilli(),
        archivedAt = card.archivedAt?.toEpochMilli(),
        lastUsedAt = existing?.lastUsedAt,
        cardNumberCipher = existing?.cardNumberCipher,
        pinCipher = existing?.pinCipher,
        qrCodeCipher = existing?.qrCodeCipher,
        barcodeCipher = existing?.barcodeCipher,
    )

    private inline fun <reified T : Enum<T>> decodeEnum(
        raw: String?,
        values: List<T>,
        fallback: T,
    ): T = values.firstOrNull { it.name == raw } ?: fallback
}
