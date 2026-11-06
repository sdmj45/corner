package com.thecorner.domain.repository

import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.CardSecrets
import com.thecorner.domain.model.CredentialAvailability

/**
 * Accès aux identifiants confidentiels, chiffrés au repos.
 *
 * Contrat de sécurité :
 * - [reveal] ne doit être appelé qu'après une authentification réussie de
 *   l'utilisateur (biométrie ou code de verrouillage de l'appareil) ;
 * - la valeur retournée est à usage immédiat et ne doit jamais être conservée
 *   dans un état durable, ni journalisée, ni envoyée à un service d'IA ;
 * - [availability] est libre d'accès car elle ne divulgue rien d'exploitable.
 */
interface CardSecretsRepository {

    suspend fun availability(giftCardId: String): CredentialAvailability

    /** Déchiffre les identifiants. Appel soumis à authentification préalable. */
    suspend fun reveal(giftCardId: String): DomainResult<CardSecrets>

    /** Chiffre et enregistre les identifiants. Les champs null sont effacés. */
    suspend fun store(secrets: CardSecrets): DomainResult<CredentialAvailability>

    suspend fun delete(giftCardId: String): DomainResult<Unit>
}
