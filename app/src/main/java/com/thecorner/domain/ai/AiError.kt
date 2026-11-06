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
    data object ServiceUnavailable : AiError

    /** Modèle inconnu ou retiré : le nom configuré n'existe plus. */
    data class ModelUnavailable(val model: String) : AiError

    /** Réponse reçue mais inexploitable (JSON invalide, champs manquants). */
    data object MalformedResponse : AiError

    /** La demande a été comprise mais n'entre pas dans ce que l'assistant sait faire. */
    data object Unsupported : AiError

    /** Erreur inattendue, conservée pour diagnostic sans donnée sensible. */
    data class Unexpected(val reason: String) : AiError
}

enum class UsagePeriod { MINUTE, DAY }
