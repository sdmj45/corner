package com.thecorner.domain.ai

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.ValidityRule
import com.thecorner.domain.usecase.AnswerCardQuestionUseCase
import com.thecorner.fake.FakeAiProvider
import com.thecorner.fake.FakeGiftCardRepository
import com.thecorner.fake.TestFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.LocalDate

/**
 * Exécution locale des requêtes de l'assistant.
 *
 * Ces tests vérifient le point central de la phase 5 : **le modèle ne fournit
 * qu'une requête, l'application fournit toutes les données et tous les
 * montants**. Aucun test ici n'a besoin de réseau.
 */
class AnswerCardQuestionUseCaseTest {

    private lateinit var cards: FakeGiftCardRepository
    private lateinit var ai: FakeAiProvider
    private lateinit var useCase: AnswerCardQuestionUseCase

    @Before
    fun setUp() {
        cards = FakeGiftCardRepository()
        ai = FakeAiProvider()
        useCase = AnswerCardQuestionUseCase(ai, cards, TestFixtures.clock())

        // Aujourd'hui = 15/06/2026 (horloge figée).
        cards.put(
            TestFixtures.card(
                id = "carrefour",
                merchantName = "Carrefour",
                category = MerchantCategory.SUPERMARKET,
                originalMinor = 10_000,
                remainingMinor = 6_500,
                validityRule = ValidityRule.FixedDate(LocalDate.of(2026, 6, 30)),
            ),
        )
        cards.put(
            TestFixtures.card(
                id = "fnac",
                merchantName = "Fnac",
                category = MerchantCategory.CULTURE,
                originalMinor = 5_000,
                remainingMinor = 5_000,
                validityRule = ValidityRule.FixedDate(LocalDate.of(2027, 12, 31)),
            ),
        )
        cards.put(
            TestFixtures.card(
                id = "ikea",
                merchantName = "IKEA",
                category = MerchantCategory.HOME,
                originalMinor = 2_000,
                remainingMinor = 1_000,
                validityRule = ValidityRule.Permanent,
            ),
        )
    }

    @Test
    fun `filtrage par categorie`() = runTest {
        val answer = useCase.execute(
            AiCardQuery(categories = listOf(MerchantCategory.SUPERMARKET)),
        )
        assertThat(answer.cards.map { it.id }).containsExactly("carrefour")
    }

    @Test
    fun `filtrage par echeance`() = runTest {
        val answer = useCase.execute(AiCardQuery(expiringWithinDays = 30))
        assertThat(answer.cards.map { it.id }).containsExactly("carrefour")
    }

    @Test
    fun `filtrage par solde minimum`() = runTest {
        val answer = useCase.execute(AiCardQuery(minBalanceMinor = 2_000))
        assertThat(answer.cards.map { it.id }).containsExactly("carrefour", "fnac")
    }

    /** Le total est additionné par l'application, jamais fourni par le modèle. */
    @Test
    fun `le total est calcule localement`() = runTest {
        val answer = useCase.execute(AiCardQuery(intent = AiQueryIntent.TOTAL_BALANCE))
        assertThat(answer.totalBalance).isEqualTo(Money.ofMajor("125.00"))
    }

    @Test
    fun `recherche par nom de marchand, sans accent ni casse`() = runTest {
        val answer = useCase.execute(AiCardQuery(merchantContains = "CARREFOUR"))
        assertThat(answer.cards.map { it.id }).containsExactly("carrefour")
    }

    /**
     * « Quelles cartes peuvent couvrir 100 € ? »
     *
     * Les échéances les plus proches passent en premier : c'est l'argent qui
     * risque d'être perdu.
     */
    @Test
    fun `combinaison pour atteindre un montant`() = runTest {
        val answer = useCase.execute(
            AiCardQuery(
                intent = AiQueryIntent.COMBINE_FOR_AMOUNT,
                targetAmountMinor = 10_000,
            ),
        )
        assertThat(answer.targetReached).isTrue()
        assertThat(answer.cards.first().id).isEqualTo("carrefour")
        assertThat(answer.totalBalance).isAtLeast(Money.ofMajor("100.00"))
    }

    @Test
    fun `combinaison insuffisante annonce le manque`() = runTest {
        val answer = useCase.execute(
            AiCardQuery(
                intent = AiQueryIntent.COMBINE_FOR_AMOUNT,
                targetAmountMinor = 20_000,
            ),
        )
        assertThat(answer.targetReached).isFalse()
        assertThat(answer.shortfall).isEqualTo(Money.ofMajor("75.00"))
    }

    /**
     * « Quelles cartes n'ai-je pas utilisées depuis longtemps ? »
     *
     * Une carte jamais utilisée compte comme dormante depuis sa **création** :
     * c'est bien ce que la question veut dire. Les trois cartes du décor ont
     * été créées à l'instant courant, elles ne sont donc dormantes depuis
     * aucun jour ; seule celle ajoutée ici l'est.
     */
    @Test
    fun `filtrage des cartes dormantes`() = runTest {
        cards.put(
            TestFixtures.card(
                id = "oubliee",
                merchantName = "Cultura",
                remainingMinor = 4_000,
                createdAt = TestFixtures.NOW.minus(Duration.ofDays(200)),
            ),
        )

        assertThat(useCase.execute(AiCardQuery(unusedForAtLeastDays = 180)).cards.map { it.id })
            .containsExactly("oubliee")

        // Les cartes récentes ne sont jamais considérées comme dormantes.
        assertThat(useCase.execute(AiCardQuery(unusedForAtLeastDays = 365)).cards)
            .isEmpty()
    }

    /**
     * Le modèle ne reçoit **que la question**. Cette vérification est la
     * traduction en test de la garantie de confidentialité.
     */
    @Test
    fun `seule la question est transmise au modele`() = runTest {
        ai.queryResult = AiOutcome.Success(AiCardQuery(interpretation = "ok"))
        useCase("Combien me reste-t-il ?")

        assertThat(ai.receivedPrompts).containsExactly("Combien me reste-t-il ?")
        // Aucun identifiant, aucun solde, aucun nom de carte n'a transité.
        assertThat(ai.receivedPrompts.single()).doesNotContain("Carrefour")
        assertThat(ai.receivedPrompts.single()).doesNotContain("65")
    }

    @Test
    fun `une panne de l'assistant remonte telle quelle`() = runTest {
        ai.queryResult = AiOutcome.Failure(AiError.DailyQuotaExhausted)
        val result = useCase("peu importe")
        assertThat((result as AiOutcome.Failure).error).isEqualTo(AiError.DailyQuotaExhausted)
    }

    @Test
    fun `une question vide n'atteint jamais le modele`() = runTest {
        val result = useCase("   ")
        assertThat((result as AiOutcome.Failure).error).isEqualTo(AiError.Unsupported())
        assertThat(ai.receivedPrompts).isEmpty()
    }

    /** Les cartes archivées restent hors du champ sauf demande explicite. */
    @Test
    fun `les cartes archivees sont exclues par defaut`() = runTest {
        cards.put(
            TestFixtures.card(
                id = "vieille",
                status = com.thecorner.domain.model.CardStatus.ARCHIVED,
                remainingMinor = 9_900,
            ),
        )
        assertThat(useCase.execute(AiCardQuery()).cards.map { it.id })
            .doesNotContain("vieille")
        assertThat(useCase.execute(AiCardQuery(includeArchived = true)).cards.map { it.id })
            .contains("vieille")
    }

    @Test
    fun `le portefeuille reste consultable sans assistant`() = runTest {
        // L'assistant est en panne…
        ai.availability = AiAvailability.DISABLED
        ai.queryResult = AiOutcome.Failure(AiError.Disabled)
        assertThat(useCase("une question")).isInstanceOf(AiOutcome.Failure::class.java)

        // …mais les données restent intégralement accessibles.
        cards.observeCards(com.thecorner.domain.model.GiftCardQuery()).test {
            assertThat(awaitItem()).hasSize(3)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
