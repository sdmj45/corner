package com.thecorner.data.ai

import com.thecorner.di.IoDispatcher
import com.thecorner.domain.ai.AiError
import com.thecorner.domain.ai.AiOutcome
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.HttpURLConnection
import kotlinx.coroutines.delay
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Accès minimal à l'API Gemini.
 *
 * Volontairement écrit sur `HttpURLConnection` plutôt que sur une pile HTTP
 * complète : un unique point de terminaison, appelé au plus quelques fois par
 * jour, ne justifie pas d'embarquer une bibliothèque supplémentaire — ni la
 * surface d'attaque qui va avec. C'est aussi la seule classe de l'application
 * qui ouvre une connexion réseau, ce qui rend cette propriété vérifiable d'un
 * coup d'œil.
 *
 * La clé voyage dans l'en-tête `x-goog-api-key`, **jamais dans l'URL** : les URL
 * se retrouvent dans les journaux, les en-têtes beaucoup moins.
 */
@Singleton
class GeminiClient @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Envoie une requête et retourne le texte JSON produit par le modèle.
     *
     * @param responseSchema schema imposed on the answer. Combined with
     *   `responseMimeType = application/json`, it constrains the model to
     *   produce a usable structure instead of prose to be parsed.
     * @param allowDisablingThinking internal; set to false by the single retry
     *   that follows a model refusing a zero thinking budget.
     */
    suspend fun generateJson(
        apiKey: String,
        model: String,
        systemInstruction: String,
        userPrompt: String,
        responseSchema: JsonObject,
        allowDisablingThinking: Boolean = true,
        allowCongestionRetry: Boolean = true,
    ): AiOutcome<String> = withContext(ioDispatcher) {
        val thinkingDisabled = allowDisablingThinking && supportsDisablingThinking(model)
        val payload = buildJsonObject {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") { add(buildJsonObject { put("text", systemInstruction) }) }
            }
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") { add(buildJsonObject { put("text", userPrompt) }) }
                    },
                )
            }
            putJsonObject("generationConfig") {
                // Zero temperature: we want a deterministic translation of the
                // question, not creativity.
                put("temperature", 0)
                put("responseMimeType", "application/json")
                put("responseSchema", responseSchema)
                // The answer is a small structured query. Bounding the output
                // keeps latency low and the free quota from being burnt on a
                // runaway response.
                put("maxOutputTokens", MAX_OUTPUT_TOKENS)
                if (thinkingDisabled) {
                    // Gemini 2.5 models think before answering unless told not
                    // to, which routinely pushes a request past thirty seconds
                    // on the free tier. Translating a question into a
                    // structured query needs no deliberation, so thinking is
                    // pure latency and pure quota here.
                    putJsonObject("thinkingConfig") { put("thinkingBudget", 0) }
                }
            }
        }

        var connection: HttpURLConnection? = null
        try {
            // Le nom du modèle vient des réglages : il est encodé pour qu'une
            // saisie inattendue produise un 404 explicite plutôt qu'une URL
            // malformée et une erreur réseau trompeuse.
            val encodedModel = URLEncoder.encode(model, "UTF-8").replace("+", "%20")
            val url = URL("$BASE_URL/models/$encodedModel:generateContent")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }

            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

            val status = connection.responseCode
            val body = if (status in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            }

            if (status !in 200..299) {
                val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                // A single retry, and only for this one cause: some models
                // reject a zero thinking budget outright. Retrying without it
                // is better than leaving the assistant permanently broken on
                // such a model. Never a loop, and never a paid fallback.
                if (status == 400 && thinkingDisabled && body.contains("thinking", ignoreCase = true)) {
                    return@withContext generateJson(
                        apiKey = apiKey,
                        model = model,
                        systemInstruction = systemInstruction,
                        userPrompt = userPrompt,
                        responseSchema = responseSchema,
                        allowDisablingThinking = false,
                    )
                }
                // Congestion on the free tier is transient, and the service
                // says so itself. One retry, after a short pause, catches
                // most of it. Once only: a loop would keep a user waiting on
                // something that is not going to clear in seconds, and this
                // never falls back to a paid model.
                if (status in 500..599 && allowCongestionRetry) {
                    delay(CONGESTION_RETRY_DELAY_MS)
                    return@withContext generateJson(
                        apiKey = apiKey,
                        model = model,
                        systemInstruction = systemInstruction,
                        userPrompt = userPrompt,
                        responseSchema = responseSchema,
                        allowDisablingThinking = allowDisablingThinking,
                        allowCongestionRetry = false,
                    )
                }
                return@withContext AiOutcome.Failure(
                    GeminiErrorMapper.fromHttp(status, parsed, model),
                )
            }

            extractText(body)
                ?.let { AiOutcome.Success(it) }
                ?: AiOutcome.Failure(AiError.MalformedResponse)
        } catch (_: SocketTimeoutException) {
            AiOutcome.Failure(AiError.Timeout)
        } catch (_: UnknownHostException) {
            AiOutcome.Failure(AiError.HostUnreachable)
        } catch (_: IOException) {
            AiOutcome.Failure(AiError.Network)
        } catch (e: Exception) {
            // Le message d'erreur ne doit jamais contenir la requête ni la clé.
            AiOutcome.Failure(AiError.Unexpected(e::class.simpleName.orEmpty()))
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Demande à Google la liste des modèles accessibles avec cette clé.
     *
     * Évite de faire deviner un identifiant à l'utilisateur. Le catalogue
     * évolue, les noms affichés sur le site (« Gemini 2.0 Flash ») ne sont pas
     * les identifiants d'API (« gemini-2.0-flash ») : autant lire la source.
     *
     * Seuls les modèles sachant répondre à `generateContent` sont retenus —
     * les modèles d'embedding ou d'image ne nous servent à rien ici.
     */
    suspend fun listModels(apiKey: String): AiOutcome<List<String>> = withContext(ioDispatcher) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$BASE_URL/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("x-goog-api-key", apiKey)
            }

            val status = connection.responseCode
            if (status !in 200..299) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                return@withContext AiOutcome.Failure(
                    GeminiErrorMapper.fromHttp(status, parsed, ""),
                )
            }

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val models = json.parseToJsonElement(body)
                .jsonObject["models"]?.jsonArray
                ?.mapNotNull { element ->
                    val model = element.jsonObject
                    val supportsGeneration = model["supportedGenerationMethods"]
                        ?.runCatching { jsonArray }?.getOrNull()
                        ?.any { it.jsonPrimitive.content == "generateContent" } == true
                    model["name"]?.jsonPrimitive?.content
                        ?.removePrefix("models/")
                        ?.takeIf { supportsGeneration }
                }
                .orEmpty()
                .sorted()

            AiOutcome.Success(models)
        } catch (_: SocketTimeoutException) {
            AiOutcome.Failure(AiError.Timeout)
        } catch (_: UnknownHostException) {
            AiOutcome.Failure(AiError.HostUnreachable)
        } catch (_: IOException) {
            AiOutcome.Failure(AiError.Network)
        } catch (e: Exception) {
            AiOutcome.Failure(AiError.Unexpected(e::class.simpleName.orEmpty()))
        } finally {
            connection?.disconnect()
        }
    }

    /** Extrait `candidates[0].content.parts[0].text`. */
    private fun extractText(body: String): String? = runCatching {
        json.parseToJsonElement(body)
            .jsonObject["candidates"]?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.content
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    companion object {
        const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"

        /**
         * Modèle par défaut, modifiable dans les réglages.
         *
         * Le catalogue des modèles gratuits évolue ; si celui-ci disparaît,
         * l'API répond 404 et l'application affiche « modèle indisponible »
         * plutôt qu'une erreur opaque.
         */
        const val DEFAULT_MODEL = "gemini-2.5-flash"

        private const val CONNECT_TIMEOUT_MS = 15_000

        /**
         * Generous read timeout.
         *
         * Thirty seconds was not enough: on the free tier a request routinely
         * sits in a queue before the model even starts, and reporting a
         * timeout for a request that would have succeeded is the worst
         * possible outcome — the user retries, burns another slice of quota,
         * and sees the same message.
         */
        private const val READ_TIMEOUT_MS = 60_000

        private const val MAX_OUTPUT_TOKENS = 1024

        /** Short enough not to feel like a hang, long enough for a spike to pass. */
        private const val CONGESTION_RETRY_DELAY_MS = 2_000L

        /**
         * Whether a zero thinking budget may be requested for this model.
         *
         * Only the Flash family accepts being told not to think at all; Pro
         * enforces a minimum budget and answers 400 if asked for zero. The
         * check is by name because the API exposes no capability descriptor,
         * and a wrong guess is caught by the single retry at the call site.
         */
        fun supportsDisablingThinking(model: String): Boolean =
            model.contains("flash", ignoreCase = true)
    }
}
