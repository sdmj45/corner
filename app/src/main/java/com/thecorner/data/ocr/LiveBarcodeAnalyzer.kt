package com.thecorner.data.ocr

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.thecorner.domain.model.ocr.ScannedCode
import com.thecorner.domain.model.ocr.ScannedCodeFormat

/**
 * Analyse du flux de la caméra à la recherche d'un code.
 *
 * L'analyseur s'arrête de lui-même après la première lecture réussie : continuer
 * à scanner ne sert à rien et consomme de la batterie. Les images qui arrivent
 * pendant qu'une analyse est déjà en cours sont ignorées (stratégie
 * `KEEP_ONLY_LATEST` côté CameraX), ce qui évite d'accumuler du retard.
 *
 * Aucune image du flux n'est enregistrée ni transmise : seul le contenu textuel
 * du code sort de cette classe.
 */
class LiveBarcodeAnalyzer(
    private val onCodeDetected: (ScannedCode) -> Unit,
) : ImageAnalysis.Analyzer {

    private val scanner = BarcodeScanning.getClient()

    @Volatile
    private var finished = false

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        if (finished) {
            imageProxy.close()
            return
        }
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val input = InputImage.fromMediaImage(
            mediaImage,
            imageProxy.imageInfo.rotationDegrees,
        )
        scanner.process(input)
            .addOnSuccessListener { barcodes ->
                barcodes.firstNotNullOfOrNull { barcode ->
                    barcode.rawValue
                        ?.takeIf { it.isNotBlank() }
                        ?.let { ScannedCode(barcode.format.toDomain(), it) }
                }?.let { code ->
                    if (!finished) {
                        finished = true
                        onCodeDetected(code)
                    }
                }
            }
            .addOnCompleteListener { imageProxy.close() }
    }

    private fun Int.toDomain(): ScannedCodeFormat = when (this) {
        Barcode.FORMAT_QR_CODE -> ScannedCodeFormat.QR_CODE
        Barcode.FORMAT_EAN_13 -> ScannedCodeFormat.EAN_13
        Barcode.FORMAT_EAN_8 -> ScannedCodeFormat.EAN_8
        Barcode.FORMAT_CODE_128 -> ScannedCodeFormat.CODE_128
        Barcode.FORMAT_CODE_39 -> ScannedCodeFormat.CODE_39
        Barcode.FORMAT_UPC_A -> ScannedCodeFormat.UPC_A
        Barcode.FORMAT_UPC_E -> ScannedCodeFormat.UPC_E
        Barcode.FORMAT_ITF -> ScannedCodeFormat.ITF
        Barcode.FORMAT_DATA_MATRIX -> ScannedCodeFormat.DATA_MATRIX
        Barcode.FORMAT_PDF417 -> ScannedCodeFormat.PDF417
        Barcode.FORMAT_AZTEC -> ScannedCodeFormat.AZTEC
        else -> ScannedCodeFormat.OTHER
    }
}
