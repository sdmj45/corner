package com.thecorner.domain.ai

/**
 * Causes d'échec d'un appel à l'assistant, distinguées une par une.
 *
 * Le cahier des charges l'exige explicitement : un HTTP 429 ne signifie pas
 * « quota journalier épuisé ». Il peut tout aussi bien s'agir d'une limite par
 * minute, qui se résorbe en soixante secondes. Confondre les deux conduirait à
 * annoncer à l'utilisateur que son quota du jour est consommé alors qu'il lui
 * suffit d'attendre — et inversement à le faire réessayer en boucle quand c'est
 * réellement terminé pour la journée.
 */
sealed interface AiError {

    /** Trop de requêtes par minute. Se résorbe tout seul. */
    data class RateLimitPerMinute(val retryAfterSeconds: Long?) : AiError

    /** Trop de jetons par minute. Se résorbe tout seul. */
    data class TokenLimitPerMinute(val retryAfterSeconds: Long?) : AiError

    /** Quota journalier épuisé. Rien à tenter avant demain. */
    data object DailyQuotaExhausted : AiError

    /** Plafond local atteint : c'est l'application qui refuse, pas Google. */
    data class LocalLimitReached(val limit: Int, val period: UsagePeriod) : AiError

    /** Clé absente, invalide ou révoquée. */
    data object InvalidApiKey : AiError

    /** Pas de clé configurée : l'assistant est simplement inactif. */
    data object NotConfigured : AiError

    /** Assistant désactivé dans les réglages. */
    data object Disabled : AiError

    /** Réseau indisponible ou injoignable. */
    data object Network : AiError

    /**
     * Le nom d'hôte n'a pas pu être résolu.
     *
     * Distingué d'une panne réseau ordinaire : c'est le symptôme d'un DNS qui
     * ne répond pas ou d'un filtrage réseau, pas d'un téléphone hors couverture.
     */
    data object HostUnreachable : AiError

    /** La requête a bien été envoyée mais aucune réponse n'est arrivée à temps. */
    data object Timeout : AiError

    /** Panne temporaire côté Google (500, 503). */
    /**
     * The service answered 5xx.
     *
     * @property statusCode kept and shown to the user. "Gemini unavailable"
     *   on its own is undiagnosable: 503 means an overloaded model and is
     *   worth retrying, while 500 points at a malformed request and is not.
     */
    data class ServiceUnavailable(val statusCode: Int, val detail: String? = null) : AiError

    /**
     * Unknown or withdrawn model: the configured name no longer resolves.
     *
     * @property detail the service's own explanation, passed through verbatim
     *   and shown to the user. "Model unavailable" alone is undiagnosable when
     *   the very same name appears in the catalogue the service just returned;
     *   its message says which API version it looked in and which methods the
     *   model supports, which is the only thing that resolves that
     *   contradiction. It describes the request, never its content.
     */
    data class ModelUnavailable(val model: String, val detail: String? = null) : AiError

    /** Réponse reçue mais inexploitable (JSON invalide, champs manquants). */
    data object MalformedResponse : AiError

    /**
     * The request was understood but falls outside what the assistant does.
     *
     * @property detail the service's explanation when the refusal came from
     *   the service rather than from a local check.
     */
    data class Unsupported(val detail: String? = null) : AiError

    /** Erreur inattendue, conservée pour diagnostic sans donnée sensible. */
    data class Unexpected(val reason: String) : AiError
}

enum class UsagePeriod { MINUTE, DAY }
