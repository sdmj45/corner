package com.thecorner.data.ocr

import com.thecorner.core.debug.OcrDebugDump
import com.thecorner.domain.model.ocr.GiftCardExtraction
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Passe-plat en mémoire entre l'écran d'analyse et le formulaire.
 *
 * Pourquoi pas un argument de navigation : la proposition contient un numéro de
 * carte et un code PIN. Les arguments de navigation finissent dans le
 * `SavedStateHandle`, donc sur le disque lors d'une sauvegarde d'état, en clair.
 * Ce porteur vit uniquement en mémoire et se vide à la première lecture.
 */
@Singleton
class ScanResultHolder @Inject constructor() {

    @Volatile
    private var pending: GiftCardExtraction? = null

    fun put(extraction: GiftCardExtraction) {
        pending = extraction
    }

    /** Lecture unique : la proposition est retirée au premier appel. */
    fun consume(): GiftCardExtraction? {
        val value = pending
        pending = null
        return value
    }

    fun clear() {
        pending = null
    }

    /**
     * The redacted text of the last analysis, kept for diagnosis.
     *
     * Survives [consume] on purpose: it is read long after the card has been
     * saved, when the user notices the merchant or the amount came out wrong.
     * Memory only, never written to disk, and already stripped of card
     * numbers and PINs by [OcrDebugDump].
     */
    @Volatile
    var lastRecognisedText: String? = null
        private set

    fun recordRecognisedText(lines: List<String>) {
        lastRecognisedText = OcrDebugDump.render(lines)
    }
}
