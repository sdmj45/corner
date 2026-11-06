package com.thecorner.presentation.giftcards

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.core.barcode.CodeImageGenerator
import com.thecorner.core.utils.DomainResult
import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.domain.model.ocr.ScannedCodeFormat
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.usecase.RevealCardSecretsUseCase
import com.thecorner.presentation.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Un code prêt à être dessiné à l'écran. */
data class DisplayableCode(
    val content: String,
    val format: ScannedCodeFormat,
) {
    override fun toString(): String = "DisplayableCode(format=$format, content=<redacted>)"
}

data class CodeDisplayUiState(
    val isLoading: Boolean = true,
    val merchantName: String = "",
    val requiresAuth: Boolean = true,
    val authenticated: Boolean = false,
    val qrCode: DisplayableCode? = null,
    val barcode: DisplayableCode? = null,
    val hasNoCode: Boolean = false,
)

/**
 * Prépare les codes à présenter en caisse.
 *
 * Le contenu d'un QR code de carte cadeau est directement « redimable » : c'est
 * lui que le terminal lit pour débiter la carte. Il est donc traité exactement
 * comme un numéro de carte — déchiffré à la demande seulement, après
 * authentification, et jamais conservé dans un état persistable.
 */
@HiltViewModel
class CodeDisplayViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val giftCardRepository: GiftCardRepository,
    private val revealCardSecrets: RevealCardSecretsUseCase,
    private val preferencesRepository: UserPreferencesRepository,
    private val codeImageGenerator: CodeImageGenerator,
) : ViewModel() {

    private val cardId: String = checkNotNull(savedStateHandle[Routes.ARG_CARD_ID])

    private val _uiState = MutableStateFlow(CodeDisplayUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val card = giftCardRepository.getCard(cardId)
            val prefs = preferencesRepository.preferences.first()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    merchantName = card?.merchantName.orEmpty(),
                    requiresAuth = prefs.requireAuthForSecrets,
                    hasNoCode = card?.credentials?.hasScannableCode != true,
                )
            }
        }
    }

    /** Déchiffre et prépare les codes. À n'appeler qu'après authentification. */
    fun reveal() {
        viewModelScope.launch {
            val card = giftCardRepository.getCard(cardId) ?: return@launch
            when (val result = revealCardSecrets(cardId)) {
                is DomainResult.Failure -> Unit
                is DomainResult.Success -> {
                    val secrets = result.value
                    _uiState.update { state ->
                        state.copy(
                            authenticated = true,
                            qrCode = secrets.qrCodeContent?.takeIf { it.isNotBlank() }?.let {
                                DisplayableCode(it, ScannedCodeFormat.QR_CODE)
                            },
                            barcode = secrets.barcodeContent?.takeIf { it.isNotBlank() }?.let {
                                DisplayableCode(
                                    content = it,
                                    // Le format est enregistré depuis la phase 2 ;
                                    // pour les fiches plus anciennes, on le déduit
                                    // de la forme du contenu.
                                    format = card.barcodeFormat
                                        ?: codeImageGenerator.inferFormat(it),
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    /** Efface les codes de la mémoire dès que l'écran disparaît. */
    fun hide() {
        _uiState.update { it.copy(authenticated = false, qrCode = null, barcode = null) }
    }
}
