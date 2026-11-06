package com.thecorner.data.ai

/**
 * Dernier filtre avant qu'un texte ne parte vers un service distant.
 *
 * Par construction, aucun identifiant confidentiel ne devrait atteindre
 * l'assistant : il ne reçoit que la question tapée par l'utilisateur, jamais le
 * contenu du portefeuille. Mais rien n'empêche quelqu'un de coller un numéro de
 * carte dans la zone de saisie, par habitude ou par erreur.
 *
 * Ce filtre masque donc tout ce qui ressemble à un identifiant **avant** l'envoi.
 * Il est appliqué sans condition, y compris quand on croit la source sûre : une
 * protection qu'on peut contourner en oubliant de l'appeler n'en est pas une.
 */
object AiSanitizer {

    private const val MASK = "[masqué]"

    /** Suite d'au moins 9 chiffres : numéro de carte, de bon, de commande. */
    private val longDigitRun = Regex("(?<!\\d)\\d(?:[ \\u00A0\\u202F\\-.]?\\d){8,}(?!\\d)")

    /** Valeur introduite par une étiquette de secret. */
    private val labelledSecret = Regex(
        "(?i)\\b(pin|code\\s*secret|code\\s*confidentiel|cryptogramme|mot\\s*de\\s*passe|" +
            "password|cvv|cvc)\\b\\s*[:=]?\\s*\\S+",
    )

    /** Clé d'API Google : préfixe fixe suivi d'une longue chaîne. */
    private val apiKey = Regex("AIza[0-9A-Za-z_\\-]{10,}")

    /** URL : un QR code de carte cadeau en est souvent une, et elle est redimable. */
    private val url = Regex("(?i)\\b(?:https?://|www\\.)\\S+")

    fun sanitize(text: String): String = text
        .replace(apiKey, MASK)
        .replace(labelledSecret) { match ->
            // On conserve l'étiquette : « PIN : [masqué] » reste compréhensible
            // pour le modèle, alors qu'un trou nu ne lui apprend rien.
            val label = match.value.takeWhile { it.isLetter() || it.isWhitespace() }.trim()
            "$label $MASK"
        }
        .replace(url, MASK)
        .replace(longDigitRun, MASK)
        .trim()

    /** Vrai si le filtre a effectivement masqué quelque chose. */
    fun wasRedacted(original: String, sanitized: String): Boolean = original.trim() != sanitized
}
