package com.thecorner.domain.repository

import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.GiftCardTransaction
import kotlinx.coroutines.flow.Flow

/**
 * Journal des mouvements de solde, en ajout seul.
 *
 * [appendTransaction] est la **seule** voie autorisée pour faire évoluer le solde
 * d'une carte : l'implémentation écrit la transaction et met à jour le solde
 * projeté dans la même transaction base de données.
 */
interface TransactionRepository {

    fun observeTransactions(giftCardId: String): Flow<List<GiftCardTransaction>>

    fun observeRecentTransactions(limit: Int): Flow<List<GiftCardTransaction>>

    suspend fun getTransactions(giftCardId: String): List<GiftCardTransaction>

    /**
     * Ajoute un mouvement et met à jour le solde projeté de la carte, de façon atomique.
     * Idempotent sur l'identifiant de transaction : un même id réinséré est ignoré.
     */
    suspend fun appendTransaction(
        transaction: GiftCardTransaction,
    ): DomainResult<GiftCardTransaction>

    /** Recalcule le solde d'une carte à partir de l'intégralité de son journal. */
    suspend fun recomputeBalance(giftCardId: String): DomainResult<Unit>
}
