package com.thecorner.presentation.scanner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.data.ocr.ScanResultHolder
import com.thecorner.domain.model.SourceType
import com.thecorner.domain.model.ocr.ExtractedField
import com.thecorner.domain.model.ocr.GiftCardExtraction
import com.thecorner.domain.ocr.CardNumberDetector
import com.thecorner.domain.model.ocr.ScannedCode
import com.thecorner.domain.usecase.ExtractGiftCardFromImageUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** État de l'écran d'analyse. */
sealed interface ScanUiState {
    data object Idle : ScanUiState
    data object Analyzing : ScanUiState

    /** L'analyse a abouti ; la proposition attend dans [ScanResultHolder]. */
    data object ReadyForReview : ScanUiState

    data class Failed(val error: DomainError) : ScanUiState
}

/**
 * Pilote l'analyse d'une image.
 *
 * La proposition n'est jamais exposée dans l'état de l'interface : elle contient
 * un numéro de carte et un PIN, et un état d'interface peut être sauvegardé sur
 * disque par le système. Elle transite par [ScanResultHolder], qui reste en
 * mémoire et se vide à la lecture.
 */
@HiltViewModel
class ScanViewModel @Inject constructor(
    private val extractGiftCard: ExtractGiftCardFromImageUseCase,
    private val scanResultHolder: ScanResultHolder,
) : ViewModel() {

    private val _uiState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val uiState = _uiState.asStateFlow()

    fun analyzeImage(imageUri: String, sourceType: SourceType) {
        if (_uiState.value is ScanUiState.Analyzing) return
        _uiState.value = ScanUiState.Analyzing

        viewModelScope.launch {
            when (val result = extractGiftCard(imageUri, sourceType)) {
                is DomainResult.Success -> {
                    scanResultHolder.put(result.value)
                    _uiState.value = ScanUiState.ReadyForReview
                }

                is DomainResult.Failure -> {
                    _uiState.value = ScanUiState.Failed(result.error)
                }
            }
        }
    }

    /**
     * A code read live by the camera.
     *
     * Only the code is known at this point: merchant, amount and PIN are not
     * printed inside a barcode, so the user fills those in on the form.
     *
     * The number itself IS proposed when the payload plausibly is one. Without
     * that, a live scan left every visible field empty and looked to the user
     * as though nothing had been recognised, even though the code had in fact
     * been captured and stored.
     */
    fun acceptScannedCode(code: ScannedCode) {
        val isQr = code.format.isTwoDimensional
        val cardNumber = CardNumberDetector.fromScannedCode(code)
        scanResultHolder.put(
            GiftCardExtraction(
                cardNumber = cardNumber?.let {
                    ExtractedField(it.value, it.confidence, it.sourceText)
                },
                qrCodeContent = code.value.takeIf { isQr },
                barcodeContent = code.value.takeUnless { isQr },
                barcodeFormat = code.format.takeUnless { isQr },
                sourceType = SourceType.SCANNED_CODE,
            ),
        )
        _uiState.value = ScanUiState.ReadyForReview
    }

    /**
     * Remet l'écran au repos après avoir navigué vers le formulaire.
     *
     * Ne vide surtout pas [ScanResultHolder] : la proposition vient d'y être
     * déposée et c'est le formulaire qui la consommera.
     */
    fun onReviewNavigated() {
        _uiState.update { ScanUiState.Idle }
    }

    /** Abandon explicite : la proposition en attente est détruite. */
    fun discardPending() {
        scanResultHolder.clear()
        _uiState.update { ScanUiState.Idle }
    }

    fun dismissError() {
        _uiState.update { ScanUiState.Idle }
    }
}
