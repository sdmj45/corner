package com.thecorner.data.ai

/**
 * Choisit un modèle par défaut dans le catalogue renvoyé par le service.
 *
 * Pourquoi ce composant existe : un identifiant de modèle écrit en dur dans
 * l'application finit toujours par être retiré du catalogue, et l'utilisateur
 * se retrouve alors devant une erreur 404 qu'il ne peut pas corriger sans
 * connaître les identifiants exacts de l'API. On demande donc la liste au
 * service, puis on y choisit une entrée raisonnable.
 *
 * Critères, dans l'ordre :
 *  1. écarter les modèles qui ne servent pas à répondre à une question ;
 *  2. préférer la famille la plus économe en quota gratuit ;
 *  3. préférer une version stable à une préversion ;
 *  4. à égalité, préférer le numéro de version le plus élevé.
 *
 * Aucun appel réseau ici : la fonction est pure, donc testable.
 */
object AiModelChooser {

    /** Modèles sans rapport avec une réponse textuelle courte. */
    private val EXCLUDED = listOf(
        "embedding", "embed", "aqa", "imagen", "image", "tts", "audio",
        "live", "veo", "robotics", "computer-use", "guard",
    )

    /** Préversions : utilisables, mais retirées sans préavis. */
    private val UNSTABLE = listOf("preview", "exp", "experimental")

    private val VERSION = Regex("""gemini-(\d+(?:\.\d+)?)""")

    /**
     * @param models identifiants d'API, par exemple `gemini-2.5-flash`.
     * @return l'identifiant retenu, ou null si aucun candidat n'est utilisable.
     */
    fun pickDefault(models: List<String>): String? {
        val candidates = models
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { candidate -> EXCLUDED.none { candidate.contains(it, ignoreCase = true) } }
        if (candidates.isEmpty()) return null
        return candidates.maxWithOrNull(
            compareBy<String> { familyRank(it) }
                .thenBy { if (isUnstable(it)) 0 else 1 }
                .thenBy { version(it) }
                .thenByDescending { it.length }
        )
    }

    private fun isUnstable(model: String) =
        UNSTABLE.any { model.contains(it, ignoreCase = true) }

    /**
     * Plus le rang est élevé, plus le modèle est adapté : « flash » offre le
     * quota gratuit le plus large, « pro » le plus étroit.
     */
    private fun familyRank(model: String): Int {
        val name = model.lowercase()
        return when {
            name.contains("flash") && !name.contains("lite") -> 3
            name.contains("flash") -> 2
            name.contains("pro") -> 1
            else -> 0
        }
    }

    /** Numéro de version, ou 0 si l'identifiant ne suit pas la convention. */
    private fun version(model: String): Double =
        VERSION.find(model.lowercase())?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
}
