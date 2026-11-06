package com.thecorner.core.security

/**
 * Masquage des données sensibles avant toute journalisation.
 *
 * Règle du projet : aucun numéro de carte, PIN ou contenu de code redimable ne doit
 * apparaître dans les logs, les rapports de crash ou les messages d'erreur.
 * Les quelques caractères conservés servent uniquement au diagnostic par
 * l'utilisateur lui-même dans l'interface (« •••• 1234 »).
 */
object LogRedactor {

    const val MASK = "••••"

    /** Masque intégralement une valeur, en ne révélant que sa longueur approximative. */
    fun redact(value: String?): String = when {
        value == null -> "null"
        value.isEmpty() -> "<empty>"
        else -> "<redacted:${value.length}>"
    }

    /**
     * Affichage partiel destiné à l'interface : seuls les [visibleSuffix] derniers
     * caractères sont montrés. Si la valeur est trop courte, rien n'est révélé.
     */
    fun maskKeepingSuffix(value: String?, visibleSuffix: Int = 4): String {
        if (value.isNullOrBlank()) return MASK
        val compact = value.filterNot { it.isWhitespace() }
        if (compact.length <= visibleSuffix + 2) return MASK
        return "$MASK ${compact.takeLast(visibleSuffix)}"
    }

    /** Un PIN n'est jamais partiellement révélé. */
    fun maskPin(pin: String?): String = if (pin.isNullOrEmpty()) MASK else MASK
}
