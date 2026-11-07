package com.thecorner.domain.usecase

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.CurrencyCode
import com.thecorner.core.utils.Money
import com.thecorner.core.utils.TextNormalizer
import com.thecorner.domain.ai.AiCardQuery
import com.thecorner.domain.ai.AiError
import com.thecorner.domain.ai.AiOutcome
import com.thecorner.domain.ai.AiProvider
import com.thecorner.domain.ai.AiQueryIntent
import com.thecorner.domain.ai.AiSortOrder
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.ExpirationStatus
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.repository.GiftCardRepository
import kotlinx.coroutines.flow.first
import java.time.Duration
import javax.inject.Inject

/**
 * Réponse à une question, **intégralement calculée en local**.
 *
 * Aucun des chiffres ci-dessous ne vient du modèle de langage : les cartes
 * proviennent de la base, les montants sont additionnés par l'application.
 */
data class CardQuestionAnswer(
    /** Reformulation de la question par le modèle, à relire par l'utilisateur. */
    val interpretation: String,
    val intent: AiQueryIntent,
    val cards: List<GiftCard>,
    val totalBalance: Money,
    /** Pour [AiQueryIntent.COMBINE_FOR_AMOUNT] : montant visé. */
    val targetAmount: Money? = null,
    /** Vrai si les cartes retenues suffisent à couvrir [targetAmount]. */
    val targetReached: Boolean = false,
    /** Ce qu'il manquerait pour atteindre [targetAmount]. */
    val shortfall: Money? = null,
) {
    val count: Int get() = cards.size
    val isEmpty: Boolean get() = cards.isEmpty()
}

/**
 * Répond à une question en langage naturel sur le portefeuille.
 *
 * Partage des rôles, strict :
 *
 * | Étape | Qui | Voit quoi |
 * |---|---|---|
 * | Comprendre la question | Gemini | **La question seule** |
 * | Sélectionner les cartes | l'application | la base locale |
 * | Calculer les montants | l'application | la base locale |
 *
 * Le modèle ne reçoit jamais le portefeuille et ne renvoie jamais de chiffre.
 * Il ne peut donc ni divulguer ni inventer un solde, une date ou un total —
 * ce n'est pas une consigne qu'on lui donne, c'est une impossibilité de
 * construction.
 */
class AnswerCardQuestionUseCase @Inject constructor(
    private val aiProvider: AiProvider,
    private val giftCardRepository: GiftCardRepository,
    private val clock: AppClock,
) {

    suspend operator fun invoke(question: String): AiOutcome<CardQuestionAnswer> {
        if (question.isBlank()) return AiOutcome.Failure(AiError.Unsupported())

        return when (val interpreted = aiProvider.interpretQuestion(question)) {
            is AiOutcome.Failure -> interpreted
            is AiOutcome.Success -> AiOutcome.Success(execute(interpreted.value))
        }
    }

    /** Exécution locale de la requête. Testable sans aucun accès réseau. */
    suspend fun execute(query: AiCardQuery): CardQuestionAnswer {
        val today = clock.today()
        val now = clock.now()

        val scope = if (query.includeArchived) CardScope.ALL else CardScope.LIVE
        val all = giftCardRepository.observeCards(GiftCardQuery(scope = scope)).first()

        val needle = query.merchantContains
            ?.takeIf { it.isNotBlank() }
            ?.let(TextNormalizer::normalizeCollapsed)

        var matching = all.filter { card ->
            val expiration = card.expirationStatus(today)

            val merchantOk = needle == null ||
                TextNormalizer.normalizeCollapsed(card.merchantName).contains(needle)

            val categoryOk = query.categories.isEmpty() ||
                card.merchantCategory in query.categories

            val minOk = query.minBalanceMinor?.let {
                card.remainingBalance.minorUnits >= it
            } ?: true

            val maxOk = query.maxBalanceMinor?.let {
                card.remainingBalance.minorUnits <= it
            } ?: true

            val expiringOk = query.expiringWithinDays?.let { days ->
                expiration is ExpirationStatus.ExpiresOn && expiration.isWithin(days.toLong())
            } ?: true

            val unusedOk = query.unusedForAtLeastDays?.let { days ->
                // Une carte jamais utilisée compte comme inutilisée depuis sa
                // création : c'est bien ce que l'utilisateur veut dire.
                val reference = card.lastUsedAt ?: card.createdAt
                Duration.between(reference, now).toDays() >= days
            } ?: true

            merchantOk && categoryOk && minOk && maxOk && expiringOk && unusedOk
        }

        matching = matching.sortedWith(comparatorFor(query.sort, today))

        val currency = matching.firstOrNull()?.currency ?: CurrencyCode.DEFAULT
        val target = query.targetAmountMinor?.let { Money.ofMinor(it, currency) }

        if (query.intent == AiQueryIntent.COMBINE_FOR_AMOUNT && target != null) {
            return combineForAmount(query, matching, target, currency, today)
        }

        return CardQuestionAnswer(
            interpretation = query.interpretation,
            intent = query.intent,
            cards = matching,
            totalBalance = sum(matching, currency),
        )
    }

    /**
     * Sélectionne les cartes à présenter pour couvrir un montant.
     *
     * Priorité aux **échéances les plus proches** plutôt qu'aux soldes les plus
     * élevés : cela utilise en premier l'argent qui risque d'être perdu. Vider
     * d'abord les grosses cartes ferait certes moins de cartes à sortir en
     * caisse, mais laisserait expirer les petites.
     */
    private fun combineForAmount(
        query: AiCardQuery,
        candidates: List<GiftCard>,
        target: Money,
        currency: CurrencyCode,
        today: java.time.LocalDate,
    ): CardQuestionAnswer {
        val usable = candidates
            .filter { it.isSpendable(today) }
            .sortedWith(comparatorFor(AiSortOrder.EXPIRATION_SOONEST, today))

        val selected = mutableListOf<GiftCard>()
        var accumulated = Money.zero(currency)
        for (card in usable) {
            if (accumulated >= target) break
            if (card.remainingBalance.currency != currency) continue
            selected += card
            accumulated += card.remainingBalance
        }

        val reached = accumulated >= target
        return CardQuestionAnswer(
            interpretation = query.interpretation,
            intent = AiQueryIntent.COMBINE_FOR_AMOUNT,
            cards = selected,
            totalBalance = accumulated,
            targetAmount = target,
            targetReached = reached,
            shortfall = if (reached) null else (target - accumulated),
        )
    }

    private fun sum(cards: List<GiftCard>, currency: CurrencyCode): Money =
        cards.filter { it.currency == currency }
            .fold(Money.zero(currency)) { acc, card -> acc + card.remainingBalance }

    private fun comparatorFor(
        sort: AiSortOrder,
        today: java.time.LocalDate,
    ): Comparator<GiftCard> = when (sort) {
        AiSortOrder.EXPIRATION_SOONEST -> compareBy(
            // Les cartes sans échéance connue passent en dernier.
            { it.expirationStatus(today).resolvedDate == null },
            { it.expirationStatus(today).resolvedDate },
            { it.merchantName.lowercase() },
        )

        AiSortOrder.BALANCE_DESC -> compareByDescending { it.remainingBalance.minorUnits }
        AiSortOrder.BALANCE_ASC -> compareBy { it.remainingBalance.minorUnits }
        AiSortOrder.LAST_USED_OLDEST -> compareBy { it.lastUsedAt ?: it.createdAt }
        AiSortOrder.MERCHANT -> compareBy { it.merchantName.lowercase() }
    }
}
