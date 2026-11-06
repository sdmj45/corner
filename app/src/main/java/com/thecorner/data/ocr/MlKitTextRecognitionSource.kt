package com.thecorner.data.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.thecorner.core.utils.TextNormalizer
import com.thecorner.domain.model.ocr.OcrDocument
import com.thecorner.domain.model.ocr.OcrLine
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reconnaissance de texte, **entièrement sur l'appareil**.
 *
 * Le modèle latin est embarqué dans l'APK (`com.google.mlkit:text-recognition`,
 * variante groupée) : aucun téléchargement, aucun quota, aucun appel réseau, et
 * surtout l'image d'une carte cadeau ne quitte jamais le téléphone. C'est ce
 * qui permet à l'application de ne déclarer aucune permission Internet.
 */
@Singleton
class MlKitTextRecognitionSource @Inject constructor() {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognize(bitmap: Bitmap): OcrDocument {
        val image = InputImage.fromBitmap(bitmap, 0)
        val visionText = suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
                .addOnFailureListener {
                    if (continuation.isActive) continuation.resumeWithException(it)
                }
        }

        val lines = visionText.textBlocks
            .flatMap { it.lines }
            .map { line ->
                val box = line.boundingBox
                OcrLine(
                    text = line.text,
                    normalizedText = TextNormalizer.normalizeCollapsed(line.text),
                    top = box?.top ?: 0,
                    left = box?.left ?: 0,
                    width = box?.width() ?: 0,
                    height = box?.height() ?: 0,
                )
            }
            // L'ordre de lecture naturel : de haut en bas, puis de gauche à droite.
            .sortedWith(compareBy({ it.top }, { it.left }))

        return OcrDocument(
            lines = lines,
            imageHeight = bitmap.height,
            imageWidth = bitmap.width,
        )
    }
}
