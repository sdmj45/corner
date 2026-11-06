package com.thecorner.core.utils

import java.text.Normalizer
import java.util.Locale

/**
 * Normalisation de texte, partagée par la recherche en base et l'analyse OCR.
 *
 * Indispensable en français : « Décathlon », « decathlon » et « DÉCATHLON »
 * doivent se comporter identiquement. Les diacritiques sont retirés par une
 * décomposition Unicode NFD suivie de la suppression des marques combinantes.
 *
 * Les apostrophes typographiques (’) sont ramenées à l'apostrophe simple : l'OCR
 * les produit de façon imprévisible selon la police, et « L’Occitane » doit
 * correspondre à « L'Occitane ».
 */
object TextNormalizer {

    private val combiningMarks = Regex("\\p{Mn}+")
    private val collapsibleSpaces = Regex("\\s+")

    fun normalize(value: String): String =
        Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
            .replace(combiningMarks, "")
            .replace('’', '\'')
            .replace('ʼ', '\'')
            .lowercase(Locale.ROOT)

    /** Comme [normalize], mais ramène aussi les espaces multiples à un seul. */
    fun normalizeCollapsed(value: String): String =
        normalize(value).replace(collapsibleSpaces, " ").trim()

    /** Ne conserve que les chiffres. Utile pour comparer des numéros de carte. */
    fun digitsOnly(value: String): String = value.filter { it.isDigit() }
}
