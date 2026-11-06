package com.thecorner.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.ValidityRule
import com.thecorner.fake.FakeCardImageRepository
import com.thecorner.fake.FakeCardSecretsRepository
import com.thecorner.fake.FakeGiftCardRepository
import com.thecorner.fake.TestFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class ArchiveAndRestoreUseCaseTest {

    private lateinit var cards: FakeGiftCardRepository
    private lateinit var archive: ArchiveCardUseCase
    private lateinit var restore: RestoreCardUseCase
    private lateinit var delete: DeleteGiftCardUseCase
    private lateinit var secrets: FakeCardSecretsRepository
    private lateinit var images: FakeCardImageRepository

    @Before
    fun setUp() {
        cards = FakeGiftCardRepository()
        secrets = FakeCardSecretsRepository()
        images = FakeCardImageRepository()
        val clock = TestFixtures.clock()
        archive = ArchiveCardUseCase(cards, clock)
        restore = RestoreCardUseCase(cards, clock)
        delete = DeleteGiftCardUseCase(cards, secrets, images)
    }

    @Test
    fun `archivage manuel puis restauration`() = runTest {
        cards.put(TestFixtures.card(remainingMinor = 4_000))

        assertThat(archive("card-1")).isInstanceOf(DomainResult.Success::class.java)
        assertThat(cards.getCard("card-1")!!.status).isEqualTo(CardStatus.ARCHIVED)

        val restored = restore("card-1")
        assertThat((restored as DomainResult.Success).value).isEqualTo(CardStatus.ACTIVE)
        assertThat(cards.getCard("card-1")!!.status).isEqualTo(CardStatus.ACTIVE)
        assertThat(cards.getCard("card-1")!!.archivedAt).isNull()
    }

    @Test
    fun `archiver deux fois est refuse`() = runTest {
        cards.put(TestFixtures.card(status = CardStatus.ARCHIVED))
        val result = archive("card-1")
        assertThat((result as DomainResult.Failure).error)
            .isEqualTo(DomainError.CardAlreadyArchived)
    }

    /**
     * L'application ne ment pas sur l'état réel : une carte dont la date
     * d'expiration reste dépassée ne peut pas repasser active par un simple clic.
     */
    @Test
    fun `une carte toujours expiree ne redevient pas active`() = runTest {
        cards.put(
            TestFixtures.card(
                status = CardStatus.EXPIRED,
                remainingMinor = 3_000,
                validityRule = ValidityRule.FixedDate(LocalDate.of(2025, 1, 1)),
            ),
        )
        val result = restore("card-1")
        assertThat((result as DomainResult.Failure).error).isEqualTo(DomainError.CardNotArchived)
        assertThat(cards.getCard("card-1")!!.status).isEqualTo(CardStatus.EXPIRED)
    }

    @Test
    fun `une carte expiree dont la date a ete corrigee peut etre restauree`() = runTest {
        cards.put(
            TestFixtures.card(
                status = CardStatus.EXPIRED,
                remainingMinor = 3_000,
                validityRule = ValidityRule.FixedDate(LocalDate.of(2028, 1, 1)),
            ),
        )
        val result = restore("card-1")
        assertThat((result as DomainResult.Success).value).isEqualTo(CardStatus.ACTIVE)
    }

    @Test
    fun `une carte epuisee restauree reste epuisee tant que le solde est nul`() = runTest {
        cards.put(TestFixtures.card(status = CardStatus.ARCHIVED, remainingMinor = 0))
        val result = restore("card-1")
        assertThat((result as DomainResult.Success).value).isEqualTo(CardStatus.EMPTY)
    }

    @Test
    fun `la suppression retire la carte et ses identifiants`() = runTest {
        cards.put(TestFixtures.card())
        secrets.store(
            com.thecorner.domain.model.CardSecrets(giftCardId = "card-1", pin = "1234"),
        )

        assertThat(delete("card-1")).isInstanceOf(DomainResult.Success::class.java)
        assertThat(cards.getCard("card-1")).isNull()
        assertThat(secrets.availability("card-1").hasAny).isFalse()
    }

    /** L'image source ne doit pas survivre à la fiche qu'elle illustrait. */
    @Test
    fun `la suppression emporte aussi l'image source`() = runTest {
        val reference = (images.store("content://photo") as DomainResult.Success).value
        cards.put(TestFixtures.card().copy(imageReference = reference))

        assertThat(delete("card-1")).isInstanceOf(DomainResult.Success::class.java)
        assertThat(images.contains(reference)).isFalse()
        assertThat(images.count()).isEqualTo(0)
    }

    @Test
    fun `supprimer une carte inexistante est signale`() = runTest {
        val result = delete("inconnue")
        assertThat((result as DomainResult.Failure).error).isEqualTo(DomainError.CardNotFound)
    }
}
