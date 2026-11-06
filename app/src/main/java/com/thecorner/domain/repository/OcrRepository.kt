package com.thecorner.domain.repository

import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.ocr.OcrDocument
import com.thecorner.domain.model.ocr.ScannedCode

/** Analyse d'une image, exécutée intégralement sur l'appareil. */
interface OcrRepository {

    /** Reconnaissance de texte. */
    suspend fun recognizeText(imageUri: String): DomainResult<OcrDocument>

    /** Lecture des QR codes et codes-barres présents dans l'image. */
    suspend fun scanCodes(imageUri: String): DomainResult<List<ScannedCode>>

    /** Les deux analyses sur une seule lecture de l'image. */
    suspend fun analyze(imageUri: String): DomainResult<ImageAnalysis>
}

/** Résultat combiné d'une analyse d'image. */
data class ImageAnalysis(
    val document: OcrDocument,
    val codes: List<ScannedCode>,
)
