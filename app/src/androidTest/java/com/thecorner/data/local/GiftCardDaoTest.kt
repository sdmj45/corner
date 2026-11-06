package com.thecorner.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.thecorner.data.local.dao.GiftCardDao
import com.thecorner.data.local.dao.GiftCardQueryBuilder
import com.thecorner.data.local.dao.GiftCardTransactionDao
import com.thecorner.data.local.entity.GiftCardEntity
import com.thecorner.data.local.entity.GiftCardTransactionEntity
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.model.GiftCardSort
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests de la couche Room.
 *
 * Ces tests nécessitent un appareil ou un émulateur Android : ils ne peuvent pas
 * s'exécuter sur une simple JVM. Toute la logique métier est testée séparément
 * côté `src/test`, sans Android.
 */
@RunWith(AndroidJUnit4::class)
class GiftCardDaoTest {

    private lateinit var database: CornerDatabase
    private lateinit var cardDao: GiftCardDao
    private lateinit var transactionDao: GiftCardTransactionDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CornerDatabase::class.java,
        ).build()
        cardDao = database.giftCardDao()
        transactionDao = database.giftCardTransactionDao()
    }

    @After
    fun tearDown() = database.close()

    private fun entity(
        id: String,
        merchant: String = "Carrefour",
        balance: Long = 10_000,
        expirationEpochDay: Long? = null,
        status: String = "ACTIVE",
    ) = GiftCardEntity(
        id = id,
        familyId = "family",
        merchantName = merchant,
        merchantNameNormalized = merchant.lowercase(),
        merchantCategory = "SUPERMARKET",
        cardName = null,
        originalAmountMinor = 10_000,
        remainingBalanceMinor = balance,
        currency = "EUR",
        validityRule = "UNKNOWN",
        activationEpochDay = null,
        resolvedExpirationEpochDay = expirationEpochDay,
        validityDescription = null,
        purchaseEpochDay = null,
        ownerMemberId = null,
        notes = null,
        imageReference = null,
        sourceType = "MANUAL",
        barcodeFormat = null,
        status = status,
        syncState = "LOCAL_ONLY",
        version = 1,
        createdAt = 1_000,
        updatedAt = 1_000,
        archivedAt = null,
        lastUsedAt = null,
    )

    @Test
    fun insertionEtLecture() = runBlocking {
        cardDao.insert(entity("a"))
        assertThat(cardDao.getById("a")).isNotNull()
    }

    @Test
    fun requeteDynamiqueFiltreParPortee() = runBlocking {
        cardDao.insert(entity("active"))
        cardDao.insert(entity("archivee", status = "ARCHIVED"))

        val live = cardDao.observeByRawQuery(
            GiftCardQueryBuilder.build(GiftCardQuery(scope = CardScope.LIVE)),
        ).first()
        assertThat(live.map { it.id }).containsExactly("active")

        val archived = cardDao.observeByRawQuery(
            GiftCardQueryBuilder.build(GiftCardQuery(scope = CardScope.ARCHIVED)),
        ).first()
        assertThat(archived.map { it.id }).containsExactly("archivee")
    }

    @Test
    fun triParExpirationPlaceLesDatesInconnuesEnDernier() = runBlocking {
        cardDao.insert(entity("sans-date", expirationEpochDay = null))
        cardDao.insert(entity("tardive", expirationEpochDay = 30_000))
        cardDao.insert(entity("proche", expirationEpochDay = 20_000))

        val sorted = cardDao.observeByRawQuery(
            GiftCardQueryBuilder.build(GiftCardQuery(sort = GiftCardSort.EXPIRATION_SOONEST)),
        ).first()
        assertThat(sorted.map { it.id }).containsExactly("proche", "tardive", "sans-date").inOrder()
    }

    @Test
    fun rechercheInsensibleALaCasse() = runBlocking {
        cardDao.insert(entity("fnac", merchant = "Fnac"))
        val results = cardDao.observeByRawQuery(
            GiftCardQueryBuilder.build(GiftCardQuery(searchText = "FNAC")),
        ).first()
        assertThat(results.map { it.id }).containsExactly("fnac")
    }

    @Test
    fun reinsertionIdempotenteDUneTransaction() = runBlocking {
        cardDao.insert(entity("a"))
        val transaction = GiftCardTransactionEntity(
            id = "tx-1",
            giftCardId = "a",
            familyId = "family",
            previousBalanceMinor = 10_000,
            newBalanceMinor = 6_500,
            currency = "EUR",
            type = "USAGE",
            source = "MANUAL",
            occurredAt = 2_000,
            recordedAt = 2_000,
            description = null,
            confirmed = true,
            confirmationNote = null,
            syncState = "LOCAL_ONLY",
        )

        assertThat(transactionDao.insertIgnoring(transaction)).isNotEqualTo(-1L)
        assertThat(transactionDao.insertIgnoring(transaction)).isEqualTo(-1L)
        assertThat(transactionDao.getForCardChronological("a")).hasSize(1)
    }

    @Test
    fun suppressionEnCascadeDuJournal() = runBlocking {
        cardDao.insert(entity("a"))
        transactionDao.insertIgnoring(
            GiftCardTransactionEntity(
                id = "tx-1",
                giftCardId = "a",
                familyId = "family",
                previousBalanceMinor = 10_000,
                newBalanceMinor = 0,
                currency = "EUR",
                type = "USAGE",
                source = "MANUAL",
                occurredAt = 2_000,
                recordedAt = 2_000,
                description = null,
                confirmed = true,
                confirmationNote = null,
                syncState = "LOCAL_ONLY",
            ),
        )
        cardDao.deleteById("a")
        assertThat(transactionDao.getForCardChronological("a")).isEmpty()
    }
}
