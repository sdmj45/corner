package com.thecorner.domain.model

/** Origine de la fiche carte, utile pour juger la fiabilité des données. */
enum class SourceType {
    /** Saisie manuelle complète par l'utilisateur. */
    MANUAL,

    /** Extraction OCR locale d'une capture d'écran, confirmée par l'utilisateur. */
    OCR_SCREENSHOT,

    /** Extraction OCR locale d'une photo prise avec l'appareil. */
    OCR_PHOTO,

    /** Lecture d'un QR code ou code-barres. */
    SCANNED_CODE,

    /** Fiche reçue via la synchronisation familiale. */
    FAMILY_SYNC,

    /** Import d'une sauvegarde chiffrée. */
    IMPORT,
}
