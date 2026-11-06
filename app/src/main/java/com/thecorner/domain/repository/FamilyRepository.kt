package com.thecorner.domain.repository

import com.thecorner.domain.family.Family
import com.thecorner.domain.family.FamilyInvite
import com.thecorner.domain.family.FamilyMember
import com.thecorner.domain.family.SyncResult
import kotlinx.coroutines.flow.Flow

/**
 * Création d'une famille, adhésion, et gestion des membres.
 *
 * Toutes les opérations supposent un compte connecté ; sans compte elles
 * échouent par `SyncError.NotSignedIn` plutôt que de lever une exception.
 */
interface FamilyRepository {

    /** Famille rattachée à cet appareil, ou null. Lue localement, donc disponible hors ligne. */
    fun observeCurrentFamily(): Flow<Family?>

    fun observeMembers(familyId: String): Flow<List<FamilyMember>>

    /**
     * Crée une famille et y inscrit l'auteur comme propriétaire.
     *
     * @param passphrase phrase secrète familiale. Elle ne quitte pas
     *   l'appareil : seuls le sel, le nombre d'itérations et un vérificateur
     *   sont publiés, aucun ne permettant de la retrouver.
     */
    suspend fun createFamily(name: String, passphrase: String): SyncResult<Family>

    /**
     * Lit une invitation sans y adhérer, pour pouvoir afficher à l'invité le
     * nom de la famille avant qu'il ne confirme.
     */
    suspend fun peekInvite(code: String): SyncResult<FamilyInvite>

    /**
     * Rejoint une famille.
     *
     * @param passphrase doit correspondre à celle qui a créé la famille, sans
     *   quoi les identifiants confidentiels resteraient indéchiffrables. La
     *   vérification a lieu avant l'adhésion : on n'inscrit pas un membre qui
     *   ne pourra rien lire.
     */
    suspend fun joinFamily(code: String, passphrase: String, displayName: String): SyncResult<Family>

    /** Produit une invitation à durée de vie courte. */
    suspend fun createInvite(): SyncResult<FamilyInvite>

    suspend fun revokeInvite(code: String): SyncResult<Unit>

    suspend fun setDisplayName(name: String): SyncResult<Unit>

    /** Quitte la famille. Refusé au propriétaire. */
    suspend fun leaveFamily(): SyncResult<Unit>

    /** Exclut un membre. Réservé au propriétaire. */
    suspend fun removeMember(uid: String): SyncResult<Unit>
}
