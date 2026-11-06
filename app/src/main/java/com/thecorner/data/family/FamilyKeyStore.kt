package com.thecorner.data.family

import com.thecorner.core.security.FamilyKeyCipher
import com.thecorner.core.security.FamilyKeyMaterial
import com.thecorner.core.security.FamilyKeyUnlock
import com.thecorner.core.security.FamilyKeyVerifier
import com.thecorner.core.security.SecretCipher
import com.thecorner.data.local.preferences.SealedFamilyKey
import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.di.IoDispatcher
import com.thecorner.domain.family.SyncError
import com.thecorner.domain.family.SyncResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Détient la clé familiale déverrouillée et la met à l'abri entre deux usages.
 *
 * ## Pourquoi la phrase secrète n'est demandée qu'une fois par appareil
 *
 * Dériver la clé coûte volontairement près d'une seconde ; la redemander à
 * chaque opération serait inutilisable. La clé dérivée est donc scellée par le
 * magasin de clés de l'appareil, dont la propre clé n'est pas exportable.
 *
 * Les deux protections ne font pas double emploi :
 *
 * - la **phrase secrète** empêche le serveur — et quiconque obtiendrait la
 *   base distante — de lire les identifiants confidentiels ;
 * - le **magasin de clés** empêche quiconque obtiendrait le fichier de
 *   préférences de l'appareil d'en extraire la clé familiale.
 *
 * ## Ce que cette classe refuse de faire
 *
 * Elle n'applique jamais une clé à une autre famille que celle qui l'a
 * produite, et elle ne conserve rien qui permette de retrouver la phrase
 * secrète. Une phrase erronée est détectée **avant** toute écriture, grâce au
 * vérificateur publié avec la famille.
 */
@Singleton
class FamilyKeyStore @Inject constructor(
    private val deviceCipher: SecretCipher,
    private val preferences: UserPreferencesRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val mutex = Mutex()

    /** Clé en clair, en mémoire uniquement. Jamais écrite telle quelle. */
    private var cachedKey: ByteArray? = null
    private var cachedFamilyId: String? = null

    private val _unlockedFamilyId = MutableStateFlow<String?>(null)

    /** Famille dont la clé est actuellement utilisable, ou null. */
    val unlockedFamilyId: StateFlow<String?> = _unlockedFamilyId.asStateFlow()

    /**
     * Dérive la clé à partir de la phrase secrète, la vérifie, puis la scelle.
     *
     * @return [SyncError.WrongPassphrase] si la phrase ne correspond pas à
     *   celle qui a créé la famille — vérifié localement, sans aucun aller-retour.
     */
    suspend fun unlock(
        familyId: String,
        passphrase: String,
        material: FamilyKeyMaterial,
    ): SyncResult<Unit> = withContext(ioDispatcher) {
        when (val outcome = FamilyKeyVerifier.unlock(passphrase, material)) {
            is FamilyKeyUnlock.Success -> {
                mutex.withLock { seal(familyId, outcome.key) }
                SyncResult.Success(Unit)
            }

            FamilyKeyUnlock.WrongPassphrase ->
                SyncResult.Failure(SyncError.WrongPassphrase)

            is FamilyKeyUnlock.WeakParameters ->
                SyncResult.Failure(SyncError.UnsafeKeyParameters(outcome.reason))
        }
    }

    /**
     * Enregistre une clé fraîchement créée, sans vérification : utilisé par la
     * création de famille, où la clé fait foi par construction.
     */
    suspend fun adopt(familyId: String, key: ByteArray): Unit = withContext(ioDispatcher) {
        mutex.withLock { seal(familyId, key) }
    }

    /** Chiffreur prêt à l'emploi, ou null si la clé n'est pas déverrouillée. */
    suspend fun cipherFor(familyId: String): FamilyKeyCipher? =
        keyFor(familyId)?.let(::FamilyKeyCipher)

    suspend fun isUnlocked(familyId: String): Boolean = keyFor(familyId) != null

    /**
     * Oublie la clé sur cet appareil. Les données distantes restent chiffrées
     * et redeviennent lisibles en ressaisissant la phrase secrète.
     */
    suspend fun lock(): Unit = withContext(ioDispatcher) {
        mutex.withLock {
            cachedKey?.fill(0)
            cachedKey = null
            cachedFamilyId = null
            _unlockedFamilyId.value = null
            preferences.clearSealedFamilyKey()
        }
    }

    private suspend fun keyFor(familyId: String): ByteArray? = withContext(ioDispatcher) {
        mutex.withLock {
            cachedKey?.takeIf { cachedFamilyId == familyId }?.let { return@withLock it }

            val sealed = preferences.sealedFamilyKey() ?: return@withLock null
            // Une enveloppe appartenant à une autre famille n'est pas une
            // erreur : c'est l'état normal après un changement de famille.
            if (sealed.familyId != familyId) return@withLock null

            val key = runCatching {
                Base64.getDecoder().decode(deviceCipher.decrypt(sealed.envelope))
            }.getOrNull()

            if (key == null || key.size != FamilyKeyCipher.KEY_LENGTH_BYTES) {
                // Enveloppe illisible : magasin de clés réinitialisé, ou
                // données altérées. On repart d'un état propre plutôt que de
                // laisser traîner une valeur inutilisable.
                preferences.clearSealedFamilyKey()
                return@withLock null
            }

            cachedKey = key
            cachedFamilyId = familyId
            _unlockedFamilyId.value = familyId
            key
        }
    }

    /** Appelé sous [mutex]. */
    private suspend fun seal(familyId: String, key: ByteArray) {
        cachedKey?.fill(0)
        cachedKey = key
        cachedFamilyId = familyId
        _unlockedFamilyId.value = familyId
        preferences.storeSealedFamilyKey(
            SealedFamilyKey(
                envelope = deviceCipher.encrypt(
                    Base64.getEncoder().withoutPadding().encodeToString(key),
                ),
                familyId = familyId,
            ),
        )
    }
}
