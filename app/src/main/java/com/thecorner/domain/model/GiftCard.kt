package com.thecorner.domain.model

import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.ExpirationCalculator
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.ocr.ScannedCodeFormat
import java.time.Instant
import java.time.LocalDate

/**
 * Carte cadeau — métadonnées publiques uniquement.
 *
 * Les identifiants confidentiels (numéro, PIN, QR, code-barres) **ne figurent pas**
 * dans ce modèle : seule leur présence est signalée par [credentials].
 * Leur valeur en clair s'obtient par un appel séparé et authentifié
 * (voir [com.thecorner.domain.repository.CardSecretsRepository]).
 *
 * Distinction fondamentale : [originalAmount] est la valeur faciale d'origine,
 * [remainingBalance] est le solde restant. Les deux ne sont jamais confondus et
 * évoluent indépendamment.
 */
data class GiftCard(
    val id: String,
    val familyId: String,
    val merchantName: String,
    val merchantCategory: MerchantCategory = MerchantCategory.DEFAULT,
    val cardName: String? = null,

    val originalAmount: Money,
    val remainingBalance: Money,

    val credentials: CredentialAvailability = CredentialAvailability.NONE,

    val validityRule: ValidityRule = ValidityRule.Unknown,
    val activationDate: LocalDate? = null,
    /** Texte brut de validité tel que lu sur la carte (utile si la règle est Unknown). */
    val validityDescription: String? = null,
    val purchaseDate: LocalDate? = null,

    val ownerMemberId: String? = null,
    val notes: String? = null,
    /** Référence locale à l'image source (chemin interne), jamais une URL publique. */
    val imageReference: String? = null,

    val sourceType: SourceType = SourceType.MANUAL,
    /** Symbologie du code-barres enregistré, nécessaire pour le réafficher. */
    val barcodeFormat: ScannedCodeFormat? = null,
    val status: CardStatus = CardStatus.ACTIVE,
    val syncState: SyncState = SyncState.LOCAL_ONLY,
    val version: Long = 1L,

    val createdAt: Instant,
    val updatedAt: Instant,
    val archivedAt: Instant? = null,
    /** Dernier mouvement de solde hors transaction initiale. */
    val lastUsedAt: Instant? = null,
) {
    val currency: CurrencyCode get() = originalAmount.currency

    /** Montant consommé depuis l'origine. Jamais négatif à l'affichage. */
    val consumedAmount: Money get() = (originalAmount - remainingBalance).coerceAtLeastZero()

    /** Part du solde restant, entre 0f et 1f. Retourne 0f si la valeur faciale est nulle. */
    val remainingRatio: Float
        get() = if (originalAmount.minorUnits <= 0L) {
            0f
        } else {
            (remainingBalance.minorUnits.toDouble() / originalAmount.minorUnits.toDouble())
                .coerceIn(0.0, 1.0)
                .toFloat()
        }

    fun expirationStatus(today: LocalDate): ExpirationStatus =
        ExpirationCalculator.resolve(validityRule, activationDate, today)

    /** Vrai si la carte peut encore servir à payer. */
    fun isSpendable(today: LocalDate): Boolean =
        status == CardStatus.ACTIVE &&
            remainingBalance.isPositive &&
            !expirationStatus(today).isExpired

    init {
        require(originalAmount.currency == remainingBalance.currency) {
            "La valeur faciale et le solde doivent utiliser la même devise"
        }
        require(merchantName.isNotBlank()) { "Le nom du marchand est obligatoire" }
    }
}
