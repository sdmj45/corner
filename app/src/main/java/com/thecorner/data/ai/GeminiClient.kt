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
     * @param responseSchema schéma imposé à la réponse. Combiné à
     *   `responseMimeType = application/json`, il contraint le modèle à
     *   produire une structure exploitable au lieu d'une prose à analyser.
     */
    suspend fun generateJson(
        apiKey: String,
        model: String,
        systemInstruction: String,
        userPrompt: String,
        responseSchema: JsonObject,
    ): AiOutcome<String> = withContext(ioDispatcher) {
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
                // Température nulle : on veut une traduction déterministe de la
                // question, pas de la créativité.
                put("temperature", 0)
                put("responseMimeType", "application/json")
                put("responseSchema", responseSchema)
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
        private const val READ_TIMEOUT_MS = 30_000
    }
}
