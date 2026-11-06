package com.thecorner.domain.repository

import com.thecorner.core.utils.DomainResult

/**
 * Conservation des images sources des cartes.
 *
 * Les images sont copiées dans le stockage **interne** de l'application : elles
 * ne sont pas visibles par la galerie, pas accessibles aux autres applications,
 * et disparaissent avec la désinstallation. Une capture d'écran de carte cadeau
 * laissée dans la pellicule est une fuite en puissance ; en garder une copie
 * privée est un compromis acceptable, l'exposer ne l'est pas.
 */
interface CardImageRepository {

    /** Copie l'image dans le stockage interne et retourne sa référence. */
    suspend fun store(sourceUri: String): DomainResult<String>

    /** Chemin absolu correspondant à une référence, ou null si absente. */
    suspend fun resolve(reference: String): String?

    suspend fun delete(reference: String): DomainResult<Unit>
}
