package com.thecorner.data.ocr

import androidx.core.net.toUri
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.domainCatching
import com.thecorner.di.DefaultDispatcher
import com.thecorner.domain.model.ocr.OcrDocument
import com.thecorner.domain.model.ocr.ScannedCode
import com.thecorner.domain.repository.ImageAnalysis
import com.thecorner.domain.repository.OcrRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OcrRepositoryImpl @Inject constructor(
    private val scanResultHolder: ScanResultHolder,
    private val imageLoader: ImageLoader,
    private val textSource: MlKitTextRecognitionSource,
    private val barcodeSource: MlKitBarcodeSource,
    @DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) : OcrRepository {

    override suspend fun recognizeText(imageUri: String): DomainResult<OcrDocument> =
        withContext(dispatcher) {
            val bitmap = imageLoader.load(imageUri.toUri())
                ?: return@withContext DomainResult.Failure(DomainError.ImageUnreadable)
            domainCatching { textSource.recognize(bitmap) }
        }

    override suspend fun scanCodes(imageUri: String): DomainResult<List<ScannedCode>> =
        withContext(dispatcher) {
            val bitmap = imageLoader.load(imageUri.toUri())
                ?: return@withContext DomainResult.Failure(DomainError.ImageUnreadable)
            domainCatching { barcodeSource.scan(bitmap) }
        }

    /**
     * Les deux analyses partagent un seul décodage de l'image : c'est la partie
     * la plus coûteuse, la refaire doublerait inutilement le temps d'attente.
     */
    override suspend fun analyze(imageUri: String): DomainResult<ImageAnalysis> =
        withContext(dispatcher) {
            val bitmap = imageLoader.load(imageUri.toUri())
                ?: return@withContext DomainResult.Failure(DomainError.ImageUnreadable)
            domainCatching {
                val document = textSource.recognize(bitmap)
                // Kept, redacted, so a misread card can be diagnosed from
                // what was actually recognised rather than from what the
                // line breaks were assumed to be.
                scanResultHolder.recordRecognisedText(document.lines.map { it.text })
                ImageAnalysis(
                    document = document,
                    // An image with no code is not an error: plenty of cards
                    // do not carry one.
                    codes = runCatching { barcodeSource.scan(bitmap) }.getOrDefault(emptyList()),
                )
            }
        }
}
