package com.thecorner.domain.usecase

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.model.SourceType
import com.thecorner.domain.model.ocr.GiftCardExtraction
import com.thecorner.domain.ocr.GiftCardTextParser
import com.thecorner.domain.repository.CardImageRepository
import com.thecorner.domain.repository.OcrRepository
import javax.inject.Inject

/**
 * Analyse une image et en tire une **proposition** de fiche.
 *
 * Enchaînement :
 * 1. l'image est copiée dans le stockage interne (l'originale peut être
 *    supprimée de la galerie sans que la fiche perde sa pièce jointe) ;
 * 2. texte et codes sont reconnus sur l'appareil, en une seule lecture ;
 * 3. le texte est interprété par [GiftCardTextParser].
 *
 * Rien n'est enregistré ici. Le résultat part vers un formulaire pré-rempli que
 * l'utilisateur relit et valide — c'est l'exigence explicite du cahier des
 * charges, et c'est aussi la seule façon raisonnable de traiter une
 * reconnaissance qui se trompe parfois.
 *
 * Si la copie de l'image échoue, l'analyse continue quand même : perdre la
 * pièce jointe est gênant, perdre l'extraction le serait davantage.
 */
class ExtractGiftCardFromImageUseCase @Inject constructor(
    private val ocrRepository: OcrRepository,
    private val imageRepository: CardImageRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(
        imageUri: String,
        sourceType: SourceType = SourceType.OCR_SCREENSHOT,
    ): DomainResult<GiftCardExtraction> {
        val storedReference = (imageRepository.store(imageUri) as? DomainResult.Success)?.value

        return when (val analysis = ocrRepository.analyze(imageUri)) {
            is DomainResult.Failure -> analysis
            is DomainResult.Success -> {
                val extraction = GiftCardTextParser.parse(
                    document = analysis.value.document,
                    today = clock.today(),
                    scannedCodes = analysis.value.codes,
                    sourceType = sourceType,
                    imageReference = storedReference,
                )
                if (!extraction.hasAnything) {
                    DomainResult.Failure(DomainError.NothingRecognized)
                } else {
                    DomainResult.Success(extraction)
                }
            }
        }
    }
}
