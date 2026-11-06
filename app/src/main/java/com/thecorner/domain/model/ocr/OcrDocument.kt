package com.thecorner.domain.model.ocr

/**
 * Une ligne de texte reconnue, avec sa position dans l'image.
 *
 * La position est conservée car elle porte de l'information : sur une carte
 * cadeau, le nom du marchand est presque toujours en haut, et une étiquette
 * (« Solde : ») précède la valeur qu'elle qualifie.
 */
data class OcrLine(
    val text: String,
    /** Minuscules, sans accents : utilisé par toutes les recherches de mots-clés. */
    val normalizedText: String,
    val top: Int = 0,
    val left: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
) {
    val isBlank: Boolean get() = text.isBlank()
}

/** Résultat brut de la reconnaissance de texte, avant toute interprétation. */
data class OcrDocument(
    val lines: List<OcrLine>,
    /** Hauteur de l'image analysée, pour raisonner en proportions. */
    val imageHeight: Int = 0,
    val imageWidth: Int = 0,
) {
    val fullText: String by lazy { lines.joinToString("\n") { it.text } }

    val normalizedText: String by lazy { lines.joinToString("\n") { it.normalizedText } }

    val isEmpty: Boolean get() = lines.none { !it.isBlank }

    companion object {
        val EMPTY = OcrDocument(emptyList())
    }
}
