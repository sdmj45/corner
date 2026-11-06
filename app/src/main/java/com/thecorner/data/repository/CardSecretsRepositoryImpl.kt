package com.thecorner.data.repository

import com.thecorner.core.security.SecretCipher
import com.thecorner.core.security.SecretCipherException
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.data.local.dao.GiftCardDao
import com.thecorner.di.IoDispatcher
import com.thecorner.domain.model.CardSecrets
import com.thecorner.domain.model.CredentialAvailability
import com.thecorner.domain.repository.CardSecretsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Seul composant autorisé à manipuler les identifiants confidentiels en clair.
 *
 * Toute valeur entrante est chiffrée avant d'atteindre la base ; toute valeur
 * sortante est déchiffrée à la demande, pour un usage immédiat. Aucun message
 * d'erreur produit ici ne contient de donnée confidentielle.
 */
@Singleton
class CardSecretsRepositoryImpl @Inject constructor(
    private val dao: GiftCardDao,
    private val cipher: SecretCipher,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : CardSecretsRepository {

    override suspend fun availability(giftCardId: String): CredentialAvailability =
        withContext(ioDispatcher) {
            val entity = dao.getById(giftCardId) ?: return@withContext CredentialAvailability.NONE
            CredentialAvailability(
                hasCardNumber = !entity.cardNumberCipher.isNullOrEmpty(),
                hasPin = !entity.pinCipher.isNullOrEmpty(),
                hasQrCode = !entity.qrCodeCipher.isNullOrEmpty(),
                hasBarcode = !entity.barcodeCipher.isNullOrEmpty(),
            )
        }

    override suspend fun reveal(giftCardId: String): DomainResult<CardSecrets> =
        withContext(ioDispatcher) {
            val entity = dao.getById(giftCardId)
                ?: return@withContext DomainResult.Failure(DomainError.CardNotFound)
            try {
                DomainResult.Success(
                    CardSecrets(
                        giftCardId = giftCardId,
                        cardNumber = cipher.decryptOrNull(entity.cardNumberCipher),
                        pin = cipher.decryptOrNull(entity.pinCipher),
                        qrCodeContent = cipher.decryptOrNull(entity.qrCodeCipher),
                        barcodeContent = cipher.decryptOrNull(entity.barcodeCipher),
                    ),
                )
            } catch (e: SecretCipherException) {
                DomainResult.Failure(DomainError.Unexpected(e))
            }
        }

    override suspend fun store(secrets: CardSecrets): DomainResult<CredentialAvailability> =
        withContext(ioDispatcher) {
            dao.getById(secrets.giftCardId)
                ?: return@withContext DomainResult.Failure(DomainError.CardNotFound)
            try {
                dao.updateSecretCiphers(
                    id = secrets.giftCardId,
                    cardNumberCipher = cipher.encryptOrNull(secrets.cardNumber),
                    pinCipher = cipher.encryptOrNull(secrets.pin),
                    qrCodeCipher = cipher.encryptOrNull(secrets.qrCodeContent),
                    barcodeCipher = cipher.encryptOrNull(secrets.barcodeContent),
                    updatedAt = System.currentTimeMillis(),
                )
                DomainResult.Success(secrets.availability)
            } catch (e: SecretCipherException) {
                DomainResult.Failure(DomainError.Unexpected(e))
            }
        }

    override suspend fun delete(giftCardId: String): DomainResult<Unit> =
        withContext(ioDispatcher) {
            dao.updateSecretCiphers(
                id = giftCardId,
                cardNumberCipher = null,
                pinCipher = null,
                qrCodeCipher = null,
                barcodeCipher = null,
                updatedAt = System.currentTimeMillis(),
            )
            DomainResult.Success(Unit)
        }
}
