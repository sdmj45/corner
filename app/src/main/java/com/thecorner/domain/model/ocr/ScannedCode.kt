package com.thecorner.domain.model.ocr

/** Type de code détecté dans une image. */
enum class ScannedCodeFormat {
    QR_CODE,
    EAN_13,
    EAN_8,
    CODE_128,
    CODE_39,
    UPC_A,
    UPC_E,
    ITF,
    DATA_MATRIX,
    PDF417,
    AZTEC,
    OTHER,
    ;

    /** Vrai si le format se dessine en deux dimensions (QR, Data Matrix…). */
    val isTwoDimensional: Boolean
        get() = this == QR_CODE || this == DATA_MATRIX || this == PDF417 || this == AZTEC
}

/**
 * Code lu dans une image.
 *
 * Le contenu est potentiellement « redimable » : c'est lui que le terminal du
 * marchand lit pour débiter la carte. Il est donc traité comme un identifiant
 * confidentiel et stocké chiffré, jamais journalisé, jamais envoyé à une IA.
 */
data class ScannedCode(
    val format: ScannedCodeFormat,
    val value: String,
) {
    override fun toString(): String = "ScannedCode(format=$format, value=<redacted>)"
}
