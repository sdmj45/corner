package com.thecorner.data.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.thecorner.domain.model.ocr.ScannedCode
import com.thecorner.domain.model.ocr.ScannedCodeFormat
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Lecture des codes-barres et QR codes, **sur l'appareil**.
 *
 * Même garantie que pour le texte : modèle embarqué, aucun réseau. Le contenu
 * lu est traité comme un identifiant confidentiel dès sa sortie d'ici.
 */
@Singleton
class MlKitBarcodeSource @Inject constructor() {

    private val scanner by lazy { BarcodeScanning.getClient() }

    suspend fun scan(bitmap: Bitmap): List<ScannedCode> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val barcodes = suspendCancellableCoroutine { continuation ->
            scanner.process(image)
                .addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
                .addOnFailureListener {
                    if (continuation.isActive) continuation.resumeWithException(it)
                }
        }
        return barcodes.mapNotNull { barcode ->
            barcode.rawValue?.takeIf { it.isNotBlank() }?.let { value ->
                ScannedCode(format = barcode.format.toDomain(), value = value)
            }
        }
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
