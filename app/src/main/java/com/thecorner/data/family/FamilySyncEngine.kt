package com.thecorner.data.family

import com.google.firebase.firestore.FirebaseFirestore
import com.thecorner.core.security.SecretCipher
import com.thecorner.core.utils.CurrencyCode
import com.thecorner.data.family.FamilyDocuments.COLLECTION_CARDS
import com.thecorner.data.family.FamilyDocuments.COLLECTION_FAMILIES
import com.thecorner.data.family.FamilyDocuments.COLLECTION_TRANSACTIONS
import com.thecorner.data.family.FamilyDocuments.COLLECTION_TOMBSTONES
import com.thecorner.data.local.dao.CardTombstoneDao
import com.thecorner.data.local.dao.GiftCardDao
import com.thecorner.data.local.dao.GiftCardTransactionDao
import com.thecorner.data.local.entity.CardTombstoneEntity
import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.data.mapper.TransactionMapper
import com.thecorner.data.repository.BalanceProjection
import com.thecorner.di.ApplicationScope
import com.thecorner.di.IoDispatcher
import com.thecorner.domain.family.SyncError
import com.thecorner.domain.repository.AuthRepository
import com.thecorner.domain.sync.MergeOutcome
import com.thecorner.domain.sync.RecordMerger
import com.thecorner.domain.sync.SyncStamp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** What the user is told about sharing, in one value. */
sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Syncing : SyncStatus
    data class UpToDate(val at: Instant) : SyncStatus

    /**
     * Sharing is paused.
     *
     * Never an alarm: the cards remain readable and editable. Only their
     * propagation to the other members is suspended.
     *
     * @property step which part of the round failed. A refusal while reading
     *   the ledger and one while publishing a card point at different causes,
     *   and "paused" alone leaves nothing to act on.
     */
    data class Paused(val error: SyncError, val step: SyncStep? = null) : SyncStatus
}

/** The stages of one round, named so a failure says where it happened. */
enum class SyncStep {
    DOWNLOAD_TOMBSTONES,
    DOWNLOAD_CARDS,
    DOWNLOAD_LEDGER,
    UPLOAD_TOMBSTONES,
    UPLOAD_CARDS,
    UPLOAD_LEDGER,
}

/**
 * Keeps the local database and the family's remote copy in step.
 *
 * ## Two kinds of data, two merge rules
 *
 * **The ledger merges by union.** A transaction is immutable — the server
 * rejects any attempt to modify or delete one — so two members who spend at
 * the same time each append a row, both rows survive, and every device
 * recomputes the same balance from them. No arbitration is required and no
 * money can be lost.
 *
 * **Card metadata merges last-writer-wins**, arbitrated by [RecordMerger],
 * which guarantees that an older copy never replaces a newer one and that
 * every device picks the same winner.
 *
 * ## The balance is never transmitted
 *
 * It is recomputed here, from the merged ledger. A balance arriving from
 * another device would be a figure from before the local purchases that
 * device has not seen yet.
 *
 * ## Failure is not loss
 *
 * Every failure leaves the local database untouched and merely pauses
 * sharing. There is no automatic retry loop: the next change, or the next
 * manual attempt, starts a new round.
 */
@Singleton
class FamilySyncEngine @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: AuthRepository,
    private val keyStore: FamilyKeyStore,
    private val preferences: UserPreferencesRepository,
    private val cardDao: GiftCardDao,
    private val transactionDao: GiftCardTransactionDao,
    private val tombstoneDao: CardTombstoneDao,
    private val deviceCipher: SecretCipher,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val mutex = Mutex()

    private val FIELD_DELETED_AT = "deletedAt"
    private val FIELD_DELETED_BY = "deletedBy"

    /** Bumped by the remote listeners; any change starts a new round. */
    private val remoteRevision = MutableStateFlow(0)
    private var listenerJob: Job? = null

    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    /**
     * Keeps the local database and the family in step for as long as both an
     * account and a family exist.
     *
     * Four things wake a round: joining a family, signing in, local work
     * waiting to be published, and the family's remote copy changing.
     *
     * Reacting to the pending count, and not only to joining a family,
     * matters more than it looks. A round that fails — rules not yet
     * published, no connectivity — used to be the end of it: nothing ever
     * tried again, and the cards stayed invisible to everyone else with no
     * sign that anything was wrong. Now any later change starts a fresh
     * round, and the user's own "sync now" always can.
     */
    fun start() {
        if (listenerJob != null) return
        listenerJob = appScope.launch {
            val familyFlow = combine(
                preferences.localFamily,
                auth.observeAccount(),
            ) { family, account -> family?.id?.takeIf { account != null } }
                .distinctUntilChanged()

            familyFlow.collectLatest { familyId ->
                if (familyId == null) {
                    _status.value = SyncStatus.Idle
                    return@collectLatest
                }
                coroutineScope {
                    launch { watchRemote(familyId) }
                    combine(
                        cardDao.observePendingCount(),
                        transactionDao.observePendingCount(),
                        tombstoneDao.observePendingCount(),
                        remoteRevision,
                    ) { cards, transactions, buried, revision ->
                        listOf(cards, transactions, buried, revision)
                    }
                        .distinctUntilChanged()
                        .collect { syncOnce(familyId) }
                }
            }
        }
    }

    /**
     * Watches the family's remote copy.
     *
     * Only bumps a counter rather than merging here: the merge belongs in one
     * place, behind the same lock as everything else, so two snapshots
     * arriving together cannot interleave.
     */
    private suspend fun watchRemote(familyId: String) {
        val family = firestore.collection(COLLECTION_FAMILIES).document(familyId)
        val registrations = listOf(
            COLLECTION_CARDS,
            COLLECTION_TRANSACTIONS,
            COLLECTION_TOMBSTONES,
        ).map { name ->
            family.collection(name).addSnapshotListener { snapshot, error ->
                // A listener error is not surfaced: the next manual or local
                // trigger will retry, and sharing being briefly behind is not
                // worth alarming the user about.
                if (error == null && snapshot != null) remoteRevision.update { it + 1 }
            }
        }
        try {
            awaitCancellation()
        } finally {
            registrations.forEach { it.remove() }
        }
    }

    /** Runs one full round. Safe to call from a screen's refresh action. */
    suspend fun syncNow() {
        val familyId = preferences.sealedFamilyKey()?.familyId
            ?: run { _status.value = SyncStatus.Idle; return }
        syncOnce(familyId)
    }

    private suspend fun syncOnce(familyId: String) = withContext(ioDispatcher) {
        mutex.withLock {
            val uid = auth.currentAccount?.uid ?: run {
                _status.value = SyncStatus.Paused(SyncError.NotSignedIn)
                return@withLock
            }
            val familyCipher = keyStore.cipherFor(familyId) ?: run {
                _status.value = SyncStatus.Paused(SyncError.FamilyKeyLocked)
                return@withLock
            }

            _status.value = SyncStatus.Syncing
            val mapper = CardSyncMapper(deviceCipher, familyCipher)

            // Every stage is attempted, even after one of them fails.
            //
            // Aborting the round on the first error meant a single refused
            // read stopped this device from ever publishing anything — the
            // other members saw nothing, and the cause pointed at a stage
            // that had nothing to do with it. The stages are independent, and
            // publishing after a failed read is safe: the server rejects a
            // write whose version is not newer than the stored one.
            var failure: Pair<SyncError, SyncStep>? = null
            suspend fun stage(step: SyncStep, block: suspend () -> Unit) {
                try {
                    block()
                } catch (e: Exception) {
                    if (failure == null) failure = e.toSyncErrorForFirestore() to step
                }
            }

            // Tombstones come first, in both directions. Learning that a card
            // is gone before reading the card list is what stops a deletion
            // from being undone by the very same round that should carry it.
            stage(SyncStep.DOWNLOAD_TOMBSTONES) { pullTombstones(familyId) }
            stage(SyncStep.UPLOAD_TOMBSTONES) { pushTombstones(familyId, uid) }

            // Then download, so a local change merges against the most recent
            // known remote state instead of being rejected as stale.
            stage(SyncStep.DOWNLOAD_CARDS) { pullCards(familyId, mapper) }
            stage(SyncStep.DOWNLOAD_LEDGER) { pullLedger(familyId, mapper) }
            stage(SyncStep.UPLOAD_CARDS) { pushCards(familyId, uid, mapper) }
            stage(SyncStep.UPLOAD_LEDGER) { pushLedger(familyId, uid, mapper) }

            // Always recomputed, including after a partial round: the local
            // balance must match the local ledger whatever reached the server.
            runCatching { recomputeBalances() }

            _status.value = failure
                ?.let { (error, step) -> SyncStatus.Paused(error, step) }
                ?: SyncStatus.UpToDate(Instant.now())
        }
    }

    private suspend fun pullTombstones(familyId: String) {
        val buried = firestore.collection(COLLECTION_FAMILIES).document(familyId)
            .collection(COLLECTION_TOMBSTONES).get().await()

        for (document in buried.documents) {
            val data = document.data ?: continue
            tombstoneDao.insertIgnoring(
                CardTombstoneEntity(
                    cardId = document.id,
                    familyId = familyId,
                    deletedAt = (data[FIELD_DELETED_AT] as? Number)?.toLong() ?: 0L,
                    deletedBy = data[FIELD_DELETED_BY] as? String,
                    syncState = "SYNCED",
                ),
            )
            // Applied locally too: a member who deletes a card expects it gone
            // from every phone, not only from theirs.
            cardDao.getById(document.id)?.let { cardDao.deleteById(document.id) }
        }
    }

    private suspend fun pushTombstones(familyId: String, uid: String) {
        val family = firestore.collection(COLLECTION_FAMILIES).document(familyId)
        for (tombstone in tombstoneDao.getPending()) {
            family.collection(COLLECTION_TOMBSTONES).document(tombstone.cardId)
                .set(
                    mapOf(
                        FIELD_DELETED_AT to tombstone.deletedAt,
                        FIELD_DELETED_BY to uid,
                    ),
                ).await()
            tombstoneDao.markSynced(tombstone.cardId)
        }
    }

    private suspend fun pullCards(familyId: String, mapper: CardSyncMapper) {
        val cards = firestore.collection(COLLECTION_FAMILIES).document(familyId)
            .collection(COLLECTION_CARDS).get().await()

        // A buried identifier is never brought back. The remote document may
        // still exist — the rules forbid deleting a card outright — so the
        // tombstone is the only thing that keeps it from reappearing.
        val buried = tombstoneDao.allCardIds().toSet()

        for (document in cards.documents) {
            if (document.id in buried) continue
            val data = document.data ?: continue
            val local = cardDao.getById(document.id)
            val remoteStamp = SyncStamp(
                version = (data[CardSyncMapper.FIELD_VERSION] as? Number)?.toLong() ?: 0L,
                updatedAt = Instant.ofEpochSecond(
                    (data[CardSyncMapper.FIELD_UPDATED_AT] as? com.google.firebase.Timestamp)
                        ?.seconds ?: 0L,
                ),
                updatedBy = data[CardSyncMapper.FIELD_UPDATED_BY] as? String ?: "",
            )
            val localStamp = local?.let {
                SyncStamp(
                    version = it.version,
                    updatedAt = Instant.ofEpochMilli(it.updatedAt),
                    updatedBy = it.ownerMemberId.orEmpty(),
                )
            }

            if (RecordMerger.merge(localStamp, remoteStamp) != MergeOutcome.TAKE_REMOTE) continue
            val entity = mapper.toEntity(document.id, data, local) ?: continue
            if (local == null) cardDao.insert(entity) else cardDao.update(entity)
        }

    }

    private suspend fun pullLedger(familyId: String, mapper: CardSyncMapper) {
        val ledger = firestore.collection(COLLECTION_FAMILIES).document(familyId)
            .collection(COLLECTION_TRANSACTIONS).get().await()

        // A ledger row belonging to no local card cannot be stored: the
        // table has a foreign key on the card, and inserting one raises
        // SQLiteConstraintException.
        //
        // This is not an edge case but the normal consequence of two rules
        // meeting. The server refuses to delete a transaction — that is what
        // makes the ledger trustworthy — while a card can be deleted and the
        // deletion propagates. Every deleted card therefore leaves its rows
        // behind for good, and each sync tried to re-import them.
        //
        // Rows for a card that has merely not arrived yet are skipped too:
        // cards are downloaded first, so a card still missing at this point
        // is one this device is not entitled to or does not want.
        val known = cardDao.allIds().toSet()
        val buried = tombstoneDao.allCardIds().toSet()

        for (document in ledger.documents) {
            val data = document.data ?: continue
            val entity = mapper.transactionToEntity(document.id, data) ?: continue
            if (entity.giftCardId in buried || entity.giftCardId !in known) continue
            // insertIgnoring is what makes the union work: a row already known
            // is left exactly as it is, and the ledger never gains a duplicate
            // nor loses an entry.
            //
            // Guarded all the same: one unusable row must not abandon the
            // rest of the ledger.
            runCatching { transactionDao.insertIgnoring(entity) }
        }
    }

    private suspend fun pushCards(familyId: String, uid: String, mapper: CardSyncMapper) {
        // Idempotent, and deliberately unconditional. A row still naming an
        // earlier family would be written to this family's path while
        // declaring another inside, which the security rules reject — the
        // whole round then fails and nothing of this device's is ever shared.
        // Repairing it here costs one statement and removes the entire class
        // of problem, whatever ordering mistake upstream produced it.
        cardDao.reassignFamily(familyId)
        transactionDao.reassignFamily(familyId)
        tombstoneDao.reassignFamily(familyId)

        val family = firestore.collection(COLLECTION_FAMILIES).document(familyId)

        for (card in cardDao.getPendingCards()) {
            // The author is this device: the rules require updatedBy to equal
            // the caller, and the version must strictly increase.
            val published = card.copy(ownerMemberId = uid, version = card.version + 1)
            family.collection(COLLECTION_CARDS).document(card.id)
                .set(mapper.toRemote(published)).await()
            cardDao.update(published)
            cardDao.markSynced(card.id, published.version)
        }

    }

    private suspend fun pushLedger(familyId: String, uid: String, mapper: CardSyncMapper) {
        val family = firestore.collection(COLLECTION_FAMILIES).document(familyId)
        for (transaction in transactionDao.getPendingTransactions()) {
            val published = transaction.copy(recordedBy = uid)
            family.collection(COLLECTION_TRANSACTIONS).document(transaction.id)
                .set(mapper.transactionToRemote(published)).await()
            transactionDao.markSynced(transaction.id)
        }
    }

    /**
     * Rebuilds every balance from the merged ledger.
     *
     * This is where concurrent spending is settled. Two members who each
     * recorded a purchase offline end up with both rows, and the balance each
     * of them sees is the projection of both — not whichever figure happened
     * to arrive last.
     */
    private suspend fun recomputeBalances() {
        val touched = (cardDao.getPendingCards() + cardDao.getLiveCards())
            .distinctBy { it.id }
        for (card in touched) {
            val ledger = transactionDao.getForCardChronological(card.id)
            if (ledger.isEmpty()) continue
            val currency = runCatching { CurrencyCode.valueOf(card.currency) }
                .getOrNull() ?: continue
            val projected = BalanceProjection
                .compute(ledger.map(TransactionMapper::toDomain), currency)
            if (projected.minorUnits != card.remainingBalanceMinor) {
                cardDao.setProjectedBalance(card.id, projected.minorUnits)
            }
        }
    }
}
