package com.thecorner.data.ai

import com.google.common.truth.Truth.assertThat
import com.thecorner.domain.ai.AiError
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

/**
 * Classification des erreurs de l'API Gemini.
 *
 * Exigence explicite du cahier des charges : **ne pas conclure d'un 429 que le
 * quota journalier est épuisé**. Chaque cas ci-dessous correspond à une réaction
 * différente attendue de l'utilisateur.
 */
class GeminiErrorMapperTest {

    private fun body(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test
    fun `429 par minute n'est pas un quota journalier`() {
        val error = GeminiErrorMapper.fromHttp(
            429,
            body(
                """
                {"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"quota",
                 "details":[
                   {"@type":"type.googleapis.com/google.rpc.QuotaFailure",
                    "violations":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]},
                   {"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"39s"}
                 ]}}
                """.trimIndent(),
            ),
            model = "gemini-2.5-flash",
        )
        assertThat(error).isInstanceOf(AiError.RateLimitPerMinute::class.java)
        assertThat((error as AiError.RateLimitPerMinute).retryAfterSeconds).isEqualTo(39L)
    }

    @Test
    fun `429 journalier est bien identifie comme tel`() {
        val error = GeminiErrorMapper.fromHttp(
            429,
            body(
                """
                {"error":{"code":429,"status":"RESOURCE_EXHAUSTED",
                 "details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure",
                   "violations":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]}]}}
                """.trimIndent(),
            ),
            model = "gemini-2.5-flash",
        )
        assertThat(error).isEqualTo(AiError.DailyQuotaExhausted)
    }

    @Test
    fun `429 sur les jetons est distingue des requetes`() {
        val error = GeminiErrorMapper.fromHttp(
            429,
            body(
                """
                {"error":{"code":429,"status":"RESOURCE_EXHAUSTED",
                 "details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure",
                   "violations":[{"quotaId":"GenerateContentInputTokensPerModelPerMinute-FreeTier"}]}]}}
                """.trimIndent(),
            ),
            model = "gemini-2.5-flash",
        )
        assertThat(error).isInstanceOf(AiError.TokenLimitPerMinute::class.java)
    }

    /**
     * Sans détail exploitable, on retient l'hypothèse la moins décourageante :
     * une limite par minute se résorbe, alors qu'annoncer à tort la fin du quota
     * journalier ferait renoncer l'utilisateur pour rien.
     */
    @Test
    fun `429 sans detail retombe sur la limite par minute`() {
        val error = GeminiErrorMapper.fromHttp(
            429,
            body("""{"error":{"code":429,"status":"RESOURCE_EXHAUSTED"}}"""),
            model = "gemini-2.5-flash",
        )
        assertThat(error).isInstanceOf(AiError.RateLimitPerMinute::class.java)
    }

    @Test
    fun `cle invalide`() {
        assertThat(
            GeminiErrorMapper.fromHttp(
                400,
                body("""{"error":{"code":400,"message":"API key not valid. Please pass a valid API key."}}"""),
                model = "m",
            ),
        ).isEqualTo(AiError.InvalidApiKey)

        assertThat(GeminiErrorMapper.fromHttp(403, null, "m")).isEqualTo(AiError.InvalidApiKey)
    }

    @Test
    fun `modele inconnu`() {
        val error = GeminiErrorMapper.fromHttp(404, null, "gemini-inexistant")
        assertThat(error).isEqualTo(AiError.ModelUnavailable("gemini-inexistant"))
    }

    @Test
    fun `panne serveur`() {
        assertThat(GeminiErrorMapper.fromHttp(503, null, "m"))
            .isEqualTo(AiError.ServiceUnavailable)
        assertThat(GeminiErrorMapper.fromHttp(500, null, "m"))
            .isEqualTo(AiError.ServiceUnavailable)
    }

    @Test
    fun `requete refusee`() {
        assertThat(GeminiErrorMapper.fromHttp(400, body("""{"error":{"code":400}}"""), "m"))
            .isEqualTo(AiError.Unsupported)
    }
}
