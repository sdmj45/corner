package com.thecorner.domain.repository

import com.thecorner.domain.family.SyncResult
import kotlinx.coroutines.flow.Flow

/** Compte connecté sur cet appareil. */
data class AuthAccount(
    val uid: String,
    val email: String,
)

/**
 * Authentification des membres de la famille.
 *
 * Volontairement minimale : l'application fonctionne intégralement sans compte
 * et ne demande jamais de se connecter pour consulter ou modifier une carte.
 * Un compte ne sert qu'au partage.
 */
interface AuthRepository {

    /** Compte courant, ou null hors connexion. Émet à chaque changement d'état. */
    fun observeAccount(): Flow<AuthAccount?>

    val currentAccount: AuthAccount?

    suspend fun signUp(email: String, password: String): SyncResult<AuthAccount>

    suspend fun signIn(email: String, password: String): SyncResult<AuthAccount>

    /**
     * Déconnecte sans rien effacer localement.
     *
     * Les cartes restent sur l'appareil : se déconnecter ne doit jamais
     * ressembler à une perte de données.
     */
    suspend fun signOut()
}
