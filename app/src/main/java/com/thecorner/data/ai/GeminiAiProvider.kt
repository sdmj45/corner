package com.thecorner.data.ai

import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.domain.ai.AiAvailability
import com.thecorner.domain.ai.AiCardQuery
import com.thecorner.domain.ai.AiError
import com.thecorner.domain.ai.AiOutcome
import com.thecorner.domain.ai.AiProvider
import com.thecorner.domain.ai.AiValidityReading
import com.thecorner.domain.ai.UsagePeriod
import com.thecorner.domain.model.MerchantCategory
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implémentation Gemini de l'assistant.
 *
 * Trois garde-fous, dans cet ordre, **avant** toute connexion :
 *
 * 1. l'assistant est-il activé dans les réglages ?
 * 2. une clé est-elle configurée ?
 * 3. les plafonds locaux sont-ils respectés ?
 *
 * Tant que ces trois conditions ne sont pas réunies, aucune socket n'est
 * ouverte. C'est ce qui permet d'affirmer — et de tester — que l'application ne
 * contacte rien tant que l'utilisateur n'a pas explicitement fourni une clé.
 */
@Singleton
class GeminiAiProvider @Inject constructor(
    private val client: GeminiClient,
    private val keyStore: AiKeyStore,
    private val usageTracker: AiUsageTracker,
    private val preferencesRepository: UserPreferencesRepository,
) : AiProvider {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun availability(): AiAvailability {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.aiEnabled) return AiAvailability.DISABLED
        if (!keyStore.hasKey()) return AiAvailability.MISSING_KEY
        if (usageTracker.current().anyLimitReached) return AiAvailability.QUOTA_REACHED
        return AiAvailability.READY
    }

    override suspend fun interpretQuestion(question: String): AiOutcome<AiCardQuery> =
        call(
            systemInstruction = QUESTION_INSTRUCTION,
            // Le filtre est appliqué même si la source est la zone de saisie de
            // l'utilisateur : rien n'empêche d'y coller un numéro de carte.
            userPrompt = AiSanitizer.sanitize(question),
            schema = questionSchema(),
        ) { text -> json.decodeFromString<AiCardQuery>(text) }

    override suspend fun interpretValidityPhrase(phrase: String): AiOutcome<AiValidityReading> =
        call(
            systemInstruction = VALIDITY_INSTRUCTION,
            userPrompt = AiSanitizer.sanitize(phrase),
            schema = validitySchema(),
        ) { text -> json.decodeFromString<AiValidityReading>(text) }

    override suspend fun listModels(): AiOutcome<List<String>> {
        val apiKey = keyStore.read() ?: return AiOutcome.Failure(AiError.NotConfigured)
        return client.listModels(apiKey)
    }

    private suspend fun <T> call(
        systemInstruction: String,
        userPrompt: String,
        schema: JsonObject,
        parse: (String) -> T,
    ): AiOutcome<T> {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.aiEnabled) return AiOutcome.Failure(AiError.Disabled)

        val apiKey = keyStore.read() ?: return AiOutcome.Failure(AiError.NotConfigured)

        val usage = usageTracker.current()
        if (usage.dailyLimitReached) {
            return AiOutcome.Failure(
                AiError.LocalLimitReached(usage.dailyLimit, UsagePeriod.DAY),
            )
        }
        if (usage.minuteLimitReached) {
            return AiOutcome.Failure(
                AiError.LocalLimitReached(usage.minuteLimit, UsagePeriod.MINUTE),
            )
        }

        // Comptabilisé avant l'envoi : un appel qui échoue a malgré tout
        // consommé du quota chez Google, et c'est précisément en situation
        // d'échec répété qu'un compteur doit freiner.
        usageTracker.recordRequest()

        val model = prefs.aiModel.ifBlank { GeminiClient.DEFAULT_MODEL }
        return when (
            val response = client.generateJson(
                apiKey = apiKey,
                model = model,
                systemInstruction = systemInstruction,
                userPrompt = userPrompt,
                responseSchema = schema,
            )
        ) {
            is AiOutcome.Failure -> response
            is AiOutcome.Success -> try {
                AiOutcome.Success(parse(response.value))
            } catch (_: Exception) {
                // Le modèle a répondu, mais pas dans la forme attendue.
                // On ne tente pas de rattraper : une structure approximative
                // produirait une sélection de cartes silencieusement fausse.
                AiOutcome.Failure(AiError.MalformedResponse)
            }
        }
    }

    // ------------------------------------------------------------- instructions

    private companion object {

        /**
         * Le modèle est cantonné à un rôle de traducteur.
         *
         * L'interdiction d'inventer des chiffres n'est pas qu'une consigne : le
         * schéma de réponse ne comporte **aucun champ** où loger un solde ou un
         * nom de carte. Même en ignorant l'instruction, il n'aurait nulle part
         * où écrire une donnée inventée.
         */
        val QUESTION_INSTRUCTION = """
            Tu traduis une question en français (ou en anglais, ou en chinois) sur un
            portefeuille de cartes cadeaux en une requête structurée.

            Tu ne connais PAS le contenu du portefeuille. Tu ne dois donc jamais
            produire de montant constaté, de nom de carte, de solde ni de total :
            c'est l'application qui les calcule à partir de sa base locale.

            Tu ne produis QUE des critères de recherche.

            Les montants cités dans la question sont exprimés en centimes dans ta
            réponse : « 20 € » devient 2000.

            Le champ `interpretation` reformule brièvement, en une phrase et dans la
            langue de la question, ce que tu as compris. Il sera montré à
            l'utilisateur pour qu'il repère un éventuel malentendu.

            Si la question ne porte pas sur des cartes cadeaux, renvoie une requête
            sans aucun critère.
        """.trimIndent()

        val VALIDITY_INSTRUCTION = """
            On te donne une mention de validité lue sur une carte cadeau, que
            l'analyseur local n'a pas su interpréter.

            Réponds par :
            - kind = FIXED_DATE et date = AAAA-MM-JJ si une date d'expiration précise
              est exprimée ;
            - kind = MONTHS_AFTER_ACTIVATION et months = N si la validité est une
              durée relative à l'activation, à l'achat ou à l'émission ;
            - kind = PERMANENT si la carte n'expire pas ;
            - kind = UNKNOWN si le texte ne permet pas de conclure.

            N'invente jamais une date. Dans le doute, réponds UNKNOWN : un champ vide
            que l'utilisateur complète vaut mieux qu'une date fausse qu'il validera
            sans la relire.
        """.trimIndent()

        fun questionSchema(): JsonObject = buildJsonObject {
            put("type", "OBJECT")
            putJsonObject("properties") {
                putJsonObject("intent") {
                    put("type", "STRING")
                    putJsonArray("enum") {
                        listOf("LIST", "TOTAL_BALANCE", "COUNT", "COMBINE_FOR_AMOUNT")
                            .forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    }
                }
                putJsonObject("merchantContains") { put("type", "STRING") }
                putJsonObject("categories") {
                    put("type", "ARRAY")
                    putJsonObject("items") {
                        put("type", "STRING")
                        putJsonArray("enum") {
                            MerchantCategory.entries.forEach {
                                add(kotlinx.serialization.json.JsonPrimitive(it.name))
                            }
                        }
                    }
                }
                putJsonObject("minBalanceMinor") { put("type", "INTEGER") }
                putJsonObject("maxBalanceMinor") { put("type", "INTEGER") }
                putJsonObject("expiringWithinDays") { put("type", "INTEGER") }
                putJsonObject("unusedForAtLeastDays") { put("type", "INTEGER") }
                putJsonObject("includeArchived") { put("type", "BOOLEAN") }
                putJsonObject("targetAmountMinor") { put("type", "INTEGER") }
                putJsonObject("sort") {
                    put("type", "STRING")
                    putJsonArray("enum") {
                        listOf(
                            "EXPIRATION_SOONEST",
                            "BALANCE_DESC",
                            "BALANCE_ASC",
                            "LAST_USED_OLDEST",
                            "MERCHANT",
                        ).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    }
                }
                putJsonObject("interpretation") { put("type", "STRING") }
            }
            putJsonArray("required") {
                listOf("intent", "interpretation")
                    .forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            }
        }

        fun validitySchema(): JsonObject = buildJsonObject {
            put("type", "OBJECT")
            putJsonObject("properties") {
                putJsonObject("kind") {
                    put("type", "STRING")
                    putJsonArray("enum") {
                        listOf("FIXED_DATE", "MONTHS_AFTER_ACTIVATION", "PERMANENT", "UNKNOWN")
                            .forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    }
                }
                putJsonObject("date") { put("type", "STRING") }
                putJsonObject("months") { put("type", "INTEGER") }
                putJsonObject("explanation") { put("type", "STRING") }
            }
            putJsonArray("required") {
                listOf("kind", "explanation")
                    .forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            }
        }
    }
}
