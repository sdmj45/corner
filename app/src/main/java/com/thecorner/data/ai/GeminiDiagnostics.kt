package com.thecorner.data.ai

import com.thecorner.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import javax.inject.Inject

/** One probe: what was tried, how long it took, how it ended. */
data class ProbeResult(
    val label: String,
    val millis: Long,
    val outcome: String,
)

/**
 * Isolates where a failing assistant request actually fails.
 *
 * The symptom that prompted this is specific: listing models succeeds while
 * asking a question times out. Both calls go to the same host with the same
 * key, so the difference lies in the method, the body, or the time the model
 * takes — and guessing between those costs a build and a round trip each
 * time.
 *
 * Three probes separate them:
 *
 *  1. a plain GET, which is known to work and acts as the control;
 *  2. the smallest possible POST — no schema, no system instruction, a
 *     handful of tokens — which fails only if POST itself cannot get through;
 *  3. the real POST, which fails only if our own request is what the model
 *     chokes on.
 *
 * Nothing confidential is sent: the probe prompt is the word "ping".
 */
class GeminiDiagnostics @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun run(apiKey: String, model: String): List<ProbeResult> =
        withContext(ioDispatcher) {
            listOf(
                probe("1. GET /models") { listModelsProbe(apiKey) },
                probe("2. POST minimal") { generateProbe(apiKey, model, minimal = true) },
                probe("3. POST reel") { generateProbe(apiKey, model, minimal = false) },
            )
        }

    private inline fun probe(label: String, block: () -> String): ProbeResult {
        val started = System.currentTimeMillis()
        val outcome = try {
            block()
        } catch (_: SocketTimeoutException) {
            "TIMEOUT"
        } catch (_: UnknownHostException) {
            "DNS introuvable"
        } catch (e: IOException) {
            "IO: ${e::class.simpleName}"
        } catch (e: Exception) {
            "${e::class.simpleName}"
        }
        return ProbeResult(label, System.currentTimeMillis() - started, outcome)
    }

    private fun listModelsProbe(apiKey: String): String {
        val connection = (URL("${GeminiClient.BASE_URL}/models").openConnection()
            as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = PROBE_TIMEOUT_MS
            readTimeout = PROBE_TIMEOUT_MS
            setRequestProperty("x-goog-api-key", apiKey)
        }
        return try {
            val status = connection.responseCode
            if (status !in 200..299) return "HTTP $status"
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val count = runCatching {
                json.parseToJsonElement(body).jsonObject["models"]?.jsonArray?.size ?: 0
            }.getOrDefault(0)
            "HTTP 200, $count modeles"
        } finally {
            connection.disconnect()
        }
    }

    private fun generateProbe(apiKey: String, model: String, minimal: Boolean): String {
        val payload = buildJsonObject {
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            add(buildJsonObject { put("text", if (minimal) "ping" else PROMPT) })
                        }
                    },
                )
            }
            putJsonObject("generationConfig") {
                put("maxOutputTokens", if (minimal) 16 else 256)
                if (!minimal) {
                    put("temperature", 0)
                    put("responseMimeType", "application/json")
                }
                if (GeminiClient.supportsDisablingThinking(model)) {
                    putJsonObject("thinkingConfig") { put("thinkingBudget", 0) }
                }
            }
        }

        val encoded = URLEncoder.encode(model, "UTF-8").replace("+", "%20")
        val connection = (URL("${GeminiClient.BASE_URL}/models/$encoded:generateContent")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = PROBE_TIMEOUT_MS
            readTimeout = PROBE_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        return try {
            connection.outputStream.use { it.write(payload.toString().toByteArray()) }
            val status = connection.responseCode
            if (status in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
                "HTTP 200"
            } else {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val message = runCatching {
                    json.parseToJsonElement(body).jsonObject["error"]
                        ?.jsonObject?.get("message")?.toString()
                }.getOrNull().orEmpty().take(120)
                "HTTP $status $message"
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        /** Shorter than the real one: a probe is meant to report, not to wait. */
        const val PROBE_TIMEOUT_MS = 30_000
        const val PROMPT = "Quelles cartes expirent bientot ?"
    }
}
