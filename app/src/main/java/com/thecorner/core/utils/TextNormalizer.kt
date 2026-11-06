package com.thecorner.core.utils

import java.text.Normalizer
import java.util.Locale

/**
 * Text normalisation, shared by database search and OCR analysis.
 *
 * Essential in French: "Décathlon", "decathlon" and "DÉCATHLON" must behave
 * identically. Diacritics are stripped by an NFD Unicode decomposition followed
 * by removal of the combining marks.
 *
 * Typographic apostrophes are folded to the plain apostrophe: OCR produces them
 * unpredictably depending on the font, and "L'Occitane" written either way must
 * match.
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

    /** Like [normalize], but also collapses runs of whitespace into one space. */
    fun normalizeCollapsed(value: String): String =
        normalize(value).replace(collapsibleSpaces, " ").trim()

    /** Keeps digits only. Useful for comparing card numbers. */
    fun digitsOnly(value: String): String = value.filter { it.isDigit() }
}
