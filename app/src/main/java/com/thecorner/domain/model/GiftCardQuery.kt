package com.thecorner.domain.model

import java.time.LocalDate

/** Critère de tri de la liste des cartes. */
enum class GiftCardSort {
    EXPIRATION_SOONEST,
    BALANCE_DESC,
    BALANCE_ASC,
    CREATED_DESC,
    CREATED_ASC,
    MERCHANT_ASC,
    LAST_USED_DESC,
}

/** Portée d'affichage : cartes vivantes, archivées, ou tout. */
enum class CardScope {
    LIVE,
    ARCHIVED,
    ALL,
}

/**
 * Requête de liste. Le filtrage structurel est poussé en SQL ; les critères qui
 * dépendent d'un calcul de date (expiration relative à l'activation) sont appliqués
 * en mémoire par le repository, car ils ne sont pas exprimables en SQL.
 */
data class GiftCardQuery(
    val searchText: String? = null,
    val categories: Set<MerchantCategory> = emptySet(),
    val ownerMemberIds: Set<String> = emptySet(),
    val scope: CardScope = CardScope.LIVE,
    val statuses: Set<CardStatus> = emptySet(),
    /** Ne garder que les cartes expirant au plus tard à cette date. */
    val expiringBefore: LocalDate? = null,
    /** Ne garder que les cartes dont le solde est strictement positif. */
    val onlyWithBalance: Boolean = false,
    val sort: GiftCardSort = GiftCardSort.EXPIRATION_SOONEST,
) {
    val isFiltered: Boolean
        get() = !searchText.isNullOrBlank() ||
            categories.isNotEmpty() ||
            ownerMemberIds.isNotEmpty() ||
            statuses.isNotEmpty() ||
            expiringBefore != null ||
            onlyWithBalance
}
