package com.thecorner.data.family

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.thecorner.core.security.FamilyKeyDerivation
import com.thecorner.core.security.FamilyKeyMaterial
import com.thecorner.core.security.FamilyKeyVerifier
import com.thecorner.core.utils.IdGenerator
import com.thecorner.data.family.FamilyDocuments.COLLECTION_FAMILIES
import com.thecorner.data.family.FamilyDocuments.COLLECTION_INVITES
import com.thecorner.data.family.FamilyDocuments.COLLECTION_MEMBERS
import com.thecorner.data.local.dao.GiftCardDao
import com.thecorner.data.local.dao.GiftCardTransactionDao
import com.thecorner.data.local.preferences.LocalFamilyRecord
import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.di.IoDispatcher
import com.thecorner.domain.family.Family
import com.thecorner.domain.family.FamilyInvite
import com.thecorner.domain.family.FamilyMember
import com.thecorner.domain.family.FamilyRole
import com.thecorner.domain.family.InviteCode
import com.thecorner.domain.family.map as mapResult
import com.thecorner.domain.family.SyncError
import com.thecorner.domain.family.SyncResult
import com.thecorner.domain.repository.AuthRepository
import com.thecorner.domain.repository.FamilyRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Creating a family, joining one, and managing its members.
 *
 * ## What never leaves the device
 *
 * The passphrase, and the key derived from it. What is published is the salt,
 * the iteration count and a verifier — public parameters by construction.
 *
 * ## Why the passphrase is checked before joining
 *
 * Admitting a member who then cannot decrypt a single card number would be a
 * silent failure: they would see the family's cards, find every credential
 * unreadable, and have no way to tell a wrong passphrase from a bug. So the
 * check happens first, locally, against the verifier carried by the
 * invitation.
 */
@Singleton
class FirestoreFamilyRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: AuthRepository,
    private val keyStore: FamilyKeyStore,
    private val preferences: UserPreferencesRepository,
    private val cardDao: GiftCardDao,
    private val transactionDao: GiftCardTransactionDao,
    private val idGenerator: IdGenerator,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : FamilyRepository {

    private val random = SecureRandom()

    override fun observeCurrentFamily(): Flow<Family?> =
        preferences.localFamily.map { it?.toFamily() }

    override fun observeMembers(familyId: String): Flow<List<FamilyMember>> = callbackFlow {
        val registration = firestore
            .collection(COLLECTION_FAMILIES).document(familyId)
            .collection(COLLECTION_MEMBERS)
            .addSnapshotListener { snapshot, _ ->
                // An error here is not reported: the member list is secondary,
                // and losing it must not look like losing the family.
                snapshot ?: return@addSnapshotListener
                trySend(
                    snapshot.documents.mapNotNull { FamilyDocuments.readMember(it.id, it.data) }
                        .sortedWith(compareByDescending<FamilyMember> { it.isOwner }.thenBy { it.displayName }),
                )
            }
        awaitClose { registration.remove() }
    }

    override suspend fun createFamily(name: String, passphrase: String): SyncResult<Family> =
        withContext(ioDispatcher) {
            val account = auth.currentAccount
                ?: return@withContext SyncResult.Failure(SyncError.NotSignedIn)
            FamilyKeyDerivation.rejectionReason(passphrase)?.let {
                return@withContext SyncResult.Failure(SyncError.WrongPassphrase)
            }

            val salt = FamilyKeyDerivation.newSalt(random)
            val normalized = FamilyKeyDerivation.normalize(passphrase)
            val key = try {
                FamilyKeyDerivation.deriveKey(normalized, salt)
            } finally {
                normalized.fill('\u0000')
            }
            val material = FamilyKeyMaterial(
                saltBase64 = Base64.getEncoder().withoutPadding().encodeToString(salt),
                iterations = FamilyKeyDerivation.DEFAULT_ITERATIONS,
                verifier = FamilyKeyVerifier.create(key),
            )

            val familyId = idGenerator.newId()
            runRemote {
                // Two sequential writes, not a batch: the rules evaluate
                // exists() against already-committed state, so the member
                // document cannot be validated in the same batch that creates
                // the family it belongs to.
                firestore.collection(COLLECTION_FAMILIES).document(familyId)
                    .set(FamilyDocuments.familyPayload(name.trim(), account.uid, material)).await()

                firestore.collection(COLLECTION_FAMILIES).document(familyId)
                    .collection(COLLECTION_MEMBERS).document(account.uid)
                    .set(
                        FamilyDocuments.memberPayload(
                            displayName = displayNameFor(account.email),
                            role = FamilyRole.OWNER,
                        ),
                    ).await()
            }?.let { return@withContext SyncResult.Failure(it) }

            keyStore.adopt(familyId, key)
            val family = Family(
                id = familyId,
                name = name.trim(),
                createdBy = account.uid,
                createdAt = Instant.now(),
                keyMaterial = material,
            )
            attachLocally(family, account.uid)
            SyncResult.Success(family)
        }

    override suspend fun peekInvite(code: String): SyncResult<FamilyInvite> =
        withContext(ioDispatcher) {
            readInvite(code).mapResult { it.first }
        }

    override suspend fun joinFamily(
        code: String,
        passphrase: String,
        displayName: String,
    ): SyncResult<Family> = withContext(ioDispatcher) {
        val account = auth.currentAccount
            ?: return@withContext SyncResult.Failure(SyncError.NotSignedIn)

        val (invite, material) = when (val read = readInvite(code)) {
            is SyncResult.Success -> read.value
            is SyncResult.Failure -> return@withContext read
        }

        // Checked before writing anything: a member who cannot decrypt is
        // worse off than one who was never admitted.
        when (val unlocked = keyStore.unlock(invite.familyId, passphrase, material)) {
            is SyncResult.Failure -> return@withContext unlocked
            is SyncResult.Success -> Unit
        }

        runRemote {
            firestore.collection(COLLECTION_FAMILIES).document(invite.familyId)
                .collection(COLLECTION_MEMBERS).document(account.uid)
                .set(
                    FamilyDocuments.memberPayload(
                        displayName = displayName.trim().ifBlank { displayNameFor(account.email) },
                        role = FamilyRole.MEMBER,
                        inviteCode = invite.code,
                    ),
                ).await()
        }?.let {
            // The key was unlocked before the write; a refused write must not
            // leave this device holding a family key it has no right to.
            keyStore.lock()
            return@withContext SyncResult.Failure(it)
        }

        val family = Family(
            id = invite.familyId,
            name = invite.familyName,
            createdBy = invite.createdBy,
            createdAt = Instant.now(),
            keyMaterial = material,
        )
        attachLocally(family, account.uid)
        SyncResult.Success(family)
    }

    override suspend fun createInvite(): SyncResult<FamilyInvite> = withContext(ioDispatcher) {
        val account = auth.currentAccount
            ?: return@withContext SyncResult.Failure(SyncError.NotSignedIn)
        val local = preferences.localFamily.firstRecord()
            ?: return@withContext SyncResult.Failure(SyncError.NoFamily)

        val code = InviteCode.generate(random)
        val expiresAt = Instant.now().plus(INVITE_LIFETIME)
        val invite = FamilyInvite(
            code = code,
            familyId = local.id,
            familyName = local.name,
            createdBy = account.uid,
            expiresAt = expiresAt,
        )

        runRemote {
            firestore.collection(COLLECTION_INVITES).document(code)
                .set(
                    FamilyDocuments.invitePayload(
                        familyId = local.id,
                        familyName = local.name,
                        createdBy = account.uid,
                        keyMaterial = local.toFamily().keyMaterial,
                        expiresAt = expiresAt,
                    ),
                ).await()
        }?.let { return@withContext SyncResult.Failure(it) }

        SyncResult.Success(invite)
    }

    override suspend fun revokeInvite(code: String): SyncResult<Unit> = withContext(ioDispatcher) {
        val normalized = InviteCode.normalize(code)
            ?: return@withContext SyncResult.Failure(SyncError.InviteNotFound)
        runRemote { firestore.collection(COLLECTION_INVITES).document(normalized).delete().await() }
            ?.let { return@withContext SyncResult.Failure(it) }
        SyncResult.Success(Unit)
    }

    override suspend fun setDisplayName(name: String): SyncResult<Unit> = withContext(ioDispatcher) {
        val account = auth.currentAccount
            ?: return@withContext SyncResult.Failure(SyncError.NotSignedIn)
        val local = preferences.localFamily.firstRecord()
            ?: return@withContext SyncResult.Failure(SyncError.NoFamily)
        val role = if (local.createdBy == account.uid) FamilyRole.OWNER else FamilyRole.MEMBER

        runRemote {
            firestore.collection(COLLECTION_FAMILIES).document(local.id)
                .collection(COLLECTION_MEMBERS).document(account.uid)
                .set(FamilyDocuments.memberPayload(name.trim(), role)).await()
        }?.let { return@withContext SyncResult.Failure(it) }

        preferences.setMemberDisplayName(name.trim())
        SyncResult.Success(Unit)
    }

    override suspend fun leaveFamily(): SyncResult<Unit> = withContext(ioDispatcher) {
        val account = auth.currentAccount
            ?: return@withContext SyncResult.Failure(SyncError.NotSignedIn)
        val local = preferences.localFamily.firstRecord()
            ?: return@withContext SyncResult.Failure(SyncError.NoFamily)
        if (local.createdBy == account.uid) {
            return@withContext SyncResult.Failure(SyncError.OwnerCannotLeave)
        }

        runRemote {
            firestore.collection(COLLECTION_FAMILIES).document(local.id)
                .collection(COLLECTION_MEMBERS).document(account.uid).delete().await()
        }?.let { return@withContext SyncResult.Failure(it) }

        // The cards stay. Leaving a family stops the sharing; it never
        // removes anything the user had on their own device.
        keyStore.lock()
        preferences.clearLocalFamily()
        SyncResult.Success(Unit)
    }

    override suspend fun removeMember(uid: String): SyncResult<Unit> = withContext(ioDispatcher) {
        val local = preferences.localFamily.firstRecord()
            ?: return@withContext SyncResult.Failure(SyncError.NoFamily)
        runRemote {
            firestore.collection(COLLECTION_FAMILIES).document(local.id)
                .collection(COLLECTION_MEMBERS).document(uid).delete().await()
        }?.let { return@withContext SyncResult.Failure(it) }
        SyncResult.Success(Unit)
    }

    // ------------------------------------------------------------------ internals

    private suspend fun readInvite(
        code: String,
    ): SyncResult<Pair<FamilyInvite, FamilyKeyMaterial>> {
        val normalized = InviteCode.normalize(code)
            ?: return SyncResult.Failure(SyncError.InviteNotFound)

        val snapshot = try {
            firestore.collection(COLLECTION_INVITES).document(normalized).get().await()
        } catch (e: Exception) {
            return SyncResult.Failure(e.toSyncErrorForFirestore())
        }

        val read = FamilyDocuments.readInvite(normalized, snapshot.data)
            ?: return SyncResult.Failure(SyncError.InviteNotFound)
        if (read.first.isExpired(Instant.now())) {
            return SyncResult.Failure(SyncError.InviteExpired)
        }
        return SyncResult.Success(read)
    }

    /**
     * Records the family locally and brings the existing cards into it.
     *
     * The migration matters: until now the cards carried a family identifier
     * generated on this device. Left alone they would never reach the other
     * members, and the security rules would reject them because their
     * familyId would not match the path they are written to.
     */
    private suspend fun attachLocally(family: Family, uid: String) {
        // Order matters, and getting it wrong is silent. Storing the family
        // wakes the sync engine immediately, so the cards must already carry
        // the new family identifier by then — otherwise they are uploaded to
        // the new family's path while still naming the old one inside, and
        // the security rules reject every one of them.
        cardDao.reassignFamily(family.id)
        transactionDao.reassignFamily(family.id)
        preferences.setMemberId(uid)
        preferences.storeLocalFamily(
            LocalFamilyRecord(
                id = family.id,
                name = family.name,
                createdBy = family.createdBy,
                createdAtEpochSeconds = family.createdAt.epochSecond,
                saltBase64 = family.keyMaterial.saltBase64,
                iterations = family.keyMaterial.iterations,
                verifier = family.keyMaterial.verifier,
            ),
        )
    }

    /** @return the error, or null on success. */
    private suspend fun runRemote(block: suspend () -> Unit): SyncError? = try {
        block()
        null
    } catch (e: Exception) {
        e.toSyncErrorForFirestore()
    }

    private fun displayNameFor(email: String): String =
        email.substringBefore('@').ifBlank { "Membre" }

    private fun LocalFamilyRecord.toFamily() = Family(
        id = id,
        name = name,
        createdBy = createdBy,
        createdAt = Instant.ofEpochSecond(createdAtEpochSeconds),
        keyMaterial = FamilyKeyMaterial(
            saltBase64 = saltBase64,
            iterations = iterations,
            verifier = verifier,
        ),
    )

    private suspend fun Flow<LocalFamilyRecord?>.firstRecord(): LocalFamilyRecord? = first()

    private companion object {
        /**
         * How long an invitation stays valid.
         *
         * Kept well under the seven days the security rules allow: a forgotten
         * invitation is an open door, and a day is long enough to pass a code
         * to someone in the same household.
         */
        val INVITE_LIFETIME: Duration = Duration.ofDays(1)
    }
}

/**
 * Translates a Firestore failure into a cause the user can act on.
 *
 * [SyncError.PermissionDenied] is kept distinct on purpose. It almost always
 * means the security rules were never deployed, or were deployed in an older
 * form — a situation worth naming rather than hiding behind a generic error,
 * because nothing the user does in the application will fix it.
 */
internal fun Exception.toSyncErrorForFirestore(): SyncError = when {
    this is FirebaseFirestoreException -> when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> SyncError.PermissionDenied
        FirebaseFirestoreException.Code.NOT_FOUND -> SyncError.InviteNotFound
        FirebaseFirestoreException.Code.UNAVAILABLE -> SyncError.Offline
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> SyncError.QuotaExhausted
        FirebaseFirestoreException.Code.UNAUTHENTICATED -> SyncError.NotSignedIn
        FirebaseFirestoreException.Code.ABORTED,
        FirebaseFirestoreException.Code.FAILED_PRECONDITION,
        -> SyncError.StaleWrite

        else -> SyncError.Unexpected(code.name)
    }

    else -> toSyncError()
}
