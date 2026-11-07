package com.thecorner.data.ai

import com.thecorner.domain.ai.AiError
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Traduction des erreurs de l'API Gemini en causes exploitables.
 *
 * Le point délicat, explicitement demandé : **un 429 n'est pas forcément un
 * quota journalier épuisé**. Google renvoie le détail dans
 * `error.details[].violations[].quotaId`, et c'est cette chaîne qu'il faut lire :
 *
 * - `...RequestsPerMinute...`    → limite par minute, résorbée en une minute
 * - `...InputTokensPerMinute...` → limite de jetons, même remarque
 * - `...PerDay...`               → là seulement, c'est fini pour la journée
 *
 * Sans cette distinction, l'application annoncerait « quota du jour épuisé »
 * à quelqu'un qui n'a qu'à patienter une minute.
 */
object GeminiErrorMapper {

    fun fromHttp(statusCode: Int, body: JsonObject?, model: String): AiError {
        val error = body?.get("error")?.jsonObject
        val status = error?.get("status")?.jsonPrimitive?.contentOrNull()
        val message = error?.get("message")?.jsonPrimitive?.contentOrNull().orEmpty()

        return when {
            statusCode == 429 || status == "RESOURCE_EXHAUSTED" -> quotaError(error)

            statusCode == 400 && message.contains("API key not valid", ignoreCase = true) ->
                AiError.InvalidApiKey

            statusCode == 400 && message.contains("API_KEY_INVALID", ignoreCase = true) ->
                AiError.InvalidApiKey

            statusCode == 401 || statusCode == 403 -> AiError.InvalidApiKey

            statusCode == 404 -> AiError.ModelUnavailable(model, detail(message))

            statusCode == 400 -> AiError.Unsupported(detail(message))

            statusCode in 500..599 -> AiError.ServiceUnavailable(statusCode, detail(message))

            else -> AiError.Unexpected("HTTP $statusCode")
        }
    }

    private fun quotaError(error: JsonObject?): AiError {
        val details = error?.get("details")?.runCatching { jsonArray }?.getOrNull()
        val retryAfter = details
            ?.mapNotNull { it.jsonObject["retryDelay"]?.jsonPrimitive?.contentOrNull() }
            ?.firstOrNull()
            ?.let { parseRetryDelay(it) }

        val quotaIds = details
            ?.flatMap { detail ->
                detail.jsonObject["violations"]
                    ?.runCatching { jsonArray }?.getOrNull()
                    .orEmpty()
                    .mapNotNull { violation ->
                        val v = violation.jsonObject
                        (
                            v["quotaId"]?.jsonPrimitive?.contentOrNull()
                                ?: v["quotaMetric"]?.jsonPrimitive?.contentOrNull()
                            )
                    }
            }
            .orEmpty()

        val joined = quotaIds.joinToString(" ")
        return when {
            joined.contains("PerDay", ignoreCase = true) -> AiError.DailyQuotaExhausted
            joined.contains("Token", ignoreCase = true) -> AiError.TokenLimitPerMinute(retryAfter)
            joined.contains("PerMinute", ignoreCase = true) ->
                AiError.RateLimitPerMinute(retryAfter)

            // Détail absent : on reste sur l'hypothèse la moins décourageante,
            // car une limite par minute se résorbe alors qu'annoncer à tort la
            // fin du quota journalier ferait renoncer l'utilisateur.
            else -> AiError.RateLimitPerMinute(retryAfter)
        }
    }

    /**
     * The service's explanation, trimmed to what fits on screen.
     *
     * Passed through rather than rewritten: a message invented by this app
     * would hide the one piece of information that identifies the cause. The
     * text describes the request — model name, API version, supported methods
     * — and never its content, so nothing confidential travels with it.
     */
    private fun detail(message: String): String? =
        message.trim().takeIf { it.isNotEmpty() }?.take(DETAIL_MAX_LENGTH)

    private const val DETAIL_MAX_LENGTH = 300

    /** « 39s » → 39. */
    private fun parseRetryDelay(raw: String): Long? =
        raw.removeSuffix("s").trim().toDoubleOrNull()?.toLong()

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNull(): String? =
        runCatching { content }.getOrNull()
}
