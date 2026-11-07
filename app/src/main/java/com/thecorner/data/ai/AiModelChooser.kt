package com.thecorner.data.ai

/**
 * Picks a default model from the catalogue the service returns.
 *
 * Why this exists: a model identifier written into the app is eventually
 * withdrawn from the catalogue, leaving the user facing a 404 they cannot fix
 * without knowing the exact API identifiers. So we ask the service for the
 * list and choose a sensible entry from it.
 *
 * Criteria, in order:
 *  1. discard models that cannot answer a question at all;
 *  2. prefer the lightest family, not the most capable one;
 *  3. prefer a stable release over a preview;
 *  4. on a tie, prefer the highest version number.
 *
 * Criterion 2 is the one worth explaining, because the obvious ranking is the
 * wrong one. The job here is turning a sentence into a small structured query
 * — something every model in the catalogue can do. On a free tier the newest
 * flagship is the one everyone is queuing for, so choosing it buys no accuracy
 * and costs availability: in the field it answered 503 "high demand" while a
 * lite model answers at once. Capability is not the scarce resource here, a
 * free slot is.
 *
 * No network call: the function is pure, and therefore testable.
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
     * The higher the rank, the better suited the model.
     *
     * Lite first, then flash, then pro — the reverse of raw capability, and
     * deliberately so. The lighter the family, the shorter the queue on the
     * free tier, and nothing asked of the model here needs more than the
     * lightest can give.
     */
    private fun familyRank(model: String): Int {
        val name = model.lowercase()
        return when {
            name.contains("flash") && name.contains("lite") -> 3
            name.contains("flash") -> 2
            name.contains("pro") -> 1
            else -> 0
        }
    }

    /** Numéro de version, ou 0 si l'identifiant ne suit pas la convention. */
    private fun version(model: String): Double =
        VERSION.find(model.lowercase())?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
}
