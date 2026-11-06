package com.thecorner.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Table des cartes cadeaux.
 *
 * Organisation en deux zones strictement séparées :
 *
 * 1. **Métadonnées publiques** (marchand, montants, dates, statut) — stockées en
 *    clair car elles doivent être triables et filtrables en SQL, et ne permettent
 *    pas d'utiliser une carte.
 * 2. **Identifiants confidentiels** (colonnes `*Cipher`) — stockés uniquement sous
 *    forme d'enveloppes AES-256-GCM dont la clé réside dans le Android Keystore.
 *    Aucune requête ne les lit en clair ; seul
 *    [com.thecorner.data.repository.CardSecretsRepositoryImpl] les déchiffre.
 *
 * Les montants sont des entiers en unités mineures (centimes) : aucun flottant.
 * Les dates « calendaires » sont des epochDay, les instants des epochMilli.
 *
 * [resolvedExpirationEpochDay] est un champ dérivé, recalculé à chaque écriture à
 * partir de la règle de validité et de la date d'activation. Il n'existe que pour
 * permettre le tri et le filtrage par expiration directement en SQL ; il vaut null
 * lorsque l'expiration est indéterminée ou que la carte n'expire pas.
 */
@Entity(
    tableName = "gift_cards",
    indices = [
        Index("familyId"),
        Index("status"),
        Index("merchantNameNormalized"),
        Index("resolvedExpirationEpochDay"),
        Index("ownerMemberId"),
        Index("updatedAt"),
    ],
)
data class GiftCardEntity(
    @PrimaryKey val id: String,
    val familyId: String,

    // --- Métadonnées publiques ---
    val merchantName: String,
    /** Version minuscule sans accents, utilisée pour la recherche insensible à la casse. */
    val merchantNameNormalized: String,
    val merchantCategory: String,
    val cardName: String?,

    val originalAmountMinor: Long,
    val remainingBalanceMinor: Long,
    val currency: String,

    val validityRule: String,
    val activationEpochDay: Long?,
    val resolvedExpirationEpochDay: Long?,
    val validityDescription: String?,
    val purchaseEpochDay: Long?,

    val ownerMemberId: String?,
    val notes: String?,
    val imageReference: String?,

    val sourceType: String,
    /**
     * Symbologie du code-barres (EAN_13, CODE_128…). Ce n'est pas une donnée
     * confidentielle — le format seul ne permet rien — mais il est indispensable
     * pour réafficher un code que la caisse du marchand saura lire.
     */
    val barcodeFormat: String?,
    val status: String,
    val syncState: String,
    val version: Long,

    val createdAt: Long,
    val updatedAt: Long,
    val archivedAt: Long?,
    /** Horodatage du dernier mouvement de solde hors transaction initiale. */
    val lastUsedAt: Long?,

    // --- Identifiants confidentiels, chiffrés au repos ---
    @ColumnInfo(name = "cardNumberCipher") val cardNumberCipher: String? = null,
    @ColumnInfo(name = "pinCipher") val pinCipher: String? = null,
    @ColumnInfo(name = "qrCodeCipher") val qrCodeCipher: String? = null,
    @ColumnInfo(name = "barcodeCipher") val barcodeCipher: String? = null,
)
