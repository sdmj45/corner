package com.thecorner.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Journal des mouvements de solde — table en **ajout seul**.
 *
 * Aucune opération de l'application ne met à jour ni ne supprime une ligne de cette
 * table ; une erreur se corrige par une nouvelle ligne de type CORRECTION.
 * La suppression définitive d'une carte entraîne la suppression en cascade de son
 * journal, et c'est la seule suppression possible.
 */
@Entity(
    tableName = "gift_card_transactions",
    foreignKeys = [
        ForeignKey(
            entity = GiftCardEntity::class,
            parentColumns = ["id"],
            childColumns = ["giftCardId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("giftCardId"),
        Index("occurredAt"),
        Index("familyId"),
    ],
)
data class GiftCardTransactionEntity(
    @PrimaryKey val id: String,
    val giftCardId: String,
    val familyId: String,

    val previousBalanceMinor: Long,
    val newBalanceMinor: Long,
    val currency: String,

    val type: String,
    val source: String,

    val occurredAt: Long,
    val recordedAt: Long,

    val description: String?,
    val confirmed: Boolean,
    val confirmationNote: String?,

    /**
     * Account that recorded this movement.
     *
     * Null on rows written before the device joined a family. The security
     * rules require it to equal the caller's own account, which is what stops
     * one member from attributing a purchase to another.
     */
    val recordedBy: String? = null,

    val syncState: String,
)
