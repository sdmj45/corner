package com.thecorner.fake

import com.thecorner.domain.ai.AiAvailability
import com.thecorner.domain.ai.AiCardQuery
import com.thecorner.domain.ai.AiError
import com.thecorner.domain.ai.AiOutcome
import com.thecorner.domain.ai.AiProvider
import com.thecorner.domain.ai.AiValidityReading

/**
 * Assistant simulé.
 *
 * Permet d'exercer les deux situations qui comptent : l'assistant répond, et
 * l'assistant est indisponible — sans jamais ouvrir de connexion réseau.
 */
class FakeAiProvider(
    var availability: AiAvailability = AiAvailability.READY,
    var queryResult: AiOutcome<AiCardQuery> = AiOutcome.Failure(AiError.NotConfigured),
    var validityResult: AiOutcome<AiValidityReading> = AiOutcome.Failure(AiError.NotConfigured),
    var modelsResult: AiOutcome<List<String>> = AiOutcome.Failure(AiError.NotConfigured),
) : AiProvider {

    /** Tout ce que le fournisseur a reçu : sert à vérifier ce qui sort de l'appareil. */
    val receivedPrompts = mutableListOf<String>()

    override suspend fun availability(): AiAvailability = availability

    override suspend fun interpretQuestion(question: String): AiOutcome<AiCardQuery> {
        receivedPrompts += question
        return queryResult
    }

    override suspend fun interpretValidityPhrase(phrase: String): AiOutcome<AiValidityReading> {
        receivedPrompts += phrase
        return validityResult
    }

    override suspend fun listModels(): AiOutcome<List<String>> = modelsResult
}
