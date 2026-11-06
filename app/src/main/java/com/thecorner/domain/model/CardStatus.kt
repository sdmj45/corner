package com.thecorner.domain.model

/**
 * Cycle de vie d'une carte cadeau.
 *
 * Règle de sécurité métier : un passage vers [EXPIRED], [EMPTY] ou [ARCHIVED] ne peut
 * résulter que d'un fait **confirmé** (date d'expiration dépassée, solde nul confirmé
 * officiellement, ou action explicite de l'utilisateur).
 * Un échec de vérification en ligne ne doit JAMAIS provoquer un changement de statut.
 */
enum class CardStatus {
    /** Carte utilisable. */
    ACTIVE,

    /** Date d'expiration dépassée (fait vérifiable localement). */
    EXPIRED,

    /** Solde nul confirmé (par l'utilisateur ou par le site officiel du marchand). */
    EMPTY,

    /** Retirée de la liste active mais intégralement conservée en historique. */
    ARCHIVED,

    /** Carte connue mais pas encore activée (solde non encore disponible). */
    INACTIVE,
    ;

    /** Les cartes visibles par défaut dans « Mes cartes ». */
    val isLive: Boolean get() = this == ACTIVE || this == INACTIVE

    val isArchivedLike: Boolean get() = this == ARCHIVED || this == EXPIRED || this == EMPTY
}
