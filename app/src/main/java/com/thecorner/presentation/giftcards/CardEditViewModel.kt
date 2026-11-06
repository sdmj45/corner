package com.thecorner.presentation.giftcards

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.Money
import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.data.ocr.ScanResultHolder
import com.thecorner.domain.model.CardSecrets
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.SourceType
import com.thecorner.domain.model.ValidityRule
import com.thecorner.domain.model.ocr.ExtractableField
import com.thecorner.domain.model.ocr.ExtractionConfidence
import com.thecorner.domain.model.ocr.GiftCardExtraction
import com.thecorner.domain.model.ocr.ScannedCodeFormat
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.usecase.CreateGiftCardUseCase
import com.thecorner.domain.usecase.NewGiftCardInput
import com.thecorner.domain.usecase.UpdateGiftCardUseCase
import com.thecorner.presentation.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.inject.Inject

/** Choix de règle de validité proposé dans le formulaire. */
enum class ValidityChoice { FIXED_DATE, MONTHS_AFTER_ACTIVATION, PERMANENT, UNKNOWN }

data class CardEditUiState(
    val isLoading: Boolean = true,
    val isNewCard: Boolean = true,
    val merchantName: String = "",
    val cardName: String = "",
    val category: MerchantCategory = MerchantCategory.DEFAULT,
    val originalAmountText: String = "",
    val remainingBalanceText: String = "",
    val cardNumber: String = "",
    val pin: String = "",
    val notes: String = "",
    val validityChoice: ValidityChoice = ValidityChoice.UNKNOWN,
    val expirationDateText: String = "",
    val validityDescription: String? = null,
    val monthsText: String = "",
    val activationDateText: String = "",
    val hasExistingSecrets: Boolean = false,
    /** Vrai si le formulaire a été pré-rempli par la reconnaissance de texte. */
    val prefilledFromScan: Boolean = false,
    /** Champs que la reconnaissance n'a pas su renseigner. */
    val missingFields: List<ExtractableField> = emptyList(),
    /** Champs proposés avec une confiance faible : à vérifier en priorité. */
    val uncertainFields: Set<ExtractableField> = emptySet(),
    /** Un code a été lu et sera enregistré avec la carte. */
    val scannedCodeDetected: Boolean = false,
    val saving: Boolean = false,
    val error: DomainError? = null,
    val fieldError: FieldError? = null,
    val saved: Boolean = false,
) {
    /** Erreur localisée sur un champ précis du formulaire. */
    enum class FieldError { MERCHANT, ORIGINAL_AMOUNT, REMAINING_BALANCE, EXPIRATION_DATE, MONTHS, ACTIVATION_DATE }
}

typealias FieldError = CardEditUiState.FieldError

/**
 * Formulaire de création et de modification.
 *
 * La validation est faite ici, champ par champ, avant d'appeler le domaine : cela
 * permet de signaler précisément quel champ pose problème plutôt qu'un message
 * générique. Le domaine revalide néanmoins de son côté — la couche UI n'est jamais
 * la seule garante de la cohérence des données.
 */
@HiltViewModel
class CardEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: GiftCardRepository,
    private val createGiftCard: CreateGiftCardUseCase,
    private val updateGiftCard: UpdateGiftCardUseCase,
    private val preferencesRepository: UserPreferencesRepository,
    private val scanResultHolder: ScanResultHolder,
) : ViewModel() {

    private val cardId: String? = savedStateHandle[Routes.ARG_CARD_ID]

    private val _uiState = MutableStateFlow(CardEditUiState(isNewCard = cardId == null))
    val uiState = _uiState.asStateFlow()

    private var existingCard: GiftCard? = null

    /**
     * Codes lus à la caméra : ils ne sont pas éditables dans le formulaire mais
     * doivent être enregistrés avec la carte.
     */
    private var scannedQrContent: String? = null
    private var scannedBarcodeContent: String? = null
    private var scannedBarcodeFormat: ScannedCodeFormat? = null
    private var scannedImageReference: String? = null
    private var scannedSourceType: SourceType? = null

    init {
        viewModelScope.launch {
            if (cardId == null) {
                // Une proposition issue d'une analyse d'image attend peut-être
                // d'être relue. Elle est consommée une seule fois.
                val extraction = scanResultHolder.consume()
                _uiState.update { state ->
                    if (extraction == null) {
                        state.copy(isLoading = false)
                    } else {
                        applyExtraction(state, extraction)
                    }
                }
            } else {
                val card = repository.getCard(cardId)
                existingCard = card
                _uiState.update { state ->
                    if (card == null) {
                        state.copy(isLoading = false, error = DomainError.CardNotFound)
                    } else {
                        state.copy(
                            isLoading = false,
                            isNewCard = false,
                            merchantName = card.merchantName,
                            cardName = card.cardName.orEmpty(),
                            category = card.merchantCategory,
                            originalAmountText = card.originalAmount.toBigDecimal().toPlainString(),
                            remainingBalanceText = card.remainingBalance.toBigDecimal()
                                .toPlainString(),
                            notes = card.notes.orEmpty(),
                            hasExistingSecrets = card.credentials.hasAny,
                            validityChoice = card.validityRule.toChoice(),
                            expirationDateText = (card.validityRule as? ValidityRule.FixedDate)
                                ?.date?.format(DATE_FORMAT).orEmpty(),
                            monthsText = (card.validityRule as? ValidityRule.MonthsAfterActivation)
                                ?.months?.toString().orEmpty(),
                            activationDateText = card.activationDate?.format(DATE_FORMAT).orEmpty(),
                        )
                    }
                }
            }
        }
    }

    /**
     * Reporte la proposition dans le formulaire.
     *
     * Un champ non reconnu reste volontairement vide : le laisser blanc et le
     * signaler est plus honnête que d'y mettre une valeur inventée que
     * l'utilisateur risquerait de valider sans la lire.
     */
    private fun applyExtraction(
        state: CardEditUiState,
        extraction: GiftCardExtraction,
    ): CardEditUiState {
        scannedQrContent = extraction.qrCodeContent
        scannedBarcodeContent = extraction.barcodeContent
        scannedBarcodeFormat = extraction.barcodeFormat
        scannedImageReference = extraction.imageReference
        scannedSourceType = extraction.sourceType

        val rule = extraction.validityRule?.value
        return state.copy(
            isLoading = false,
            prefilledFromScan = true,
            missingFields = extraction.missingFields,
            uncertainFields = buildSet {
                if (extraction.merchantName?.confidence == ExtractionConfidence.LOW) {
                    add(ExtractableField.MERCHANT)
                }
                if (extraction.originalAmount?.confidence == ExtractionConfidence.LOW) {
                    add(ExtractableField.AMOUNT)
                }
                if (extraction.validityRule?.confidence == ExtractionConfidence.LOW) {
                    add(ExtractableField.EXPIRATION)
                }
            },
            scannedCodeDetected = extraction.qrCodeContent != null ||
                extraction.barcodeContent != null,
            merchantName = extraction.merchantName?.value.orEmpty(),
            category = extraction.merchantCategory ?: state.category,
            originalAmountText = extraction.originalAmount?.value
                ?.toBigDecimal()?.toPlainString().orEmpty(),
            remainingBalanceText = extraction.remainingBalance?.value
                ?.toBigDecimal()?.toPlainString().orEmpty(),
            cardNumber = extraction.cardNumber?.value.orEmpty(),
            pin = extraction.pin?.value.orEmpty(),
            validityDescription = extraction.validityDescription,
            validityChoice = when (rule) {
                is ValidityRule.FixedDate -> ValidityChoice.FIXED_DATE
                is ValidityRule.MonthsAfterActivation -> ValidityChoice.MONTHS_AFTER_ACTIVATION
                ValidityRule.Permanent -> ValidityChoice.PERMANENT
                else -> ValidityChoice.UNKNOWN
            },
            expirationDateText = (rule as? ValidityRule.FixedDate)
                ?.date?.format(DATE_FORMAT).orEmpty(),
            monthsText = (rule as? ValidityRule.MonthsAfterActivation)
                ?.months?.toString().orEmpty(),
        )
    }

    fun onMerchantChange(value: String) = update { it.copy(merchantName = value) }
    fun onCardNameChange(value: String) = update { it.copy(cardName = value) }
    fun onCategoryChange(value: MerchantCategory) = update { it.copy(category = value) }
    fun onOriginalAmountChange(value: String) = update { it.copy(originalAmountText = value) }
    fun onRemainingBalanceChange(value: String) = update { it.copy(remainingBalanceText = value) }
    fun onCardNumberChange(value: String) = update { it.copy(cardNumber = value) }
    fun onPinChange(value: String) = update { it.copy(pin = value) }
    fun onNotesChange(value: String) = update { it.copy(notes = value) }
    fun onValidityChoiceChange(value: ValidityChoice) = update { it.copy(validityChoice = value) }
    fun onExpirationDateChange(value: String) = update { it.copy(expirationDateText = value) }
    fun onMonthsChange(value: String) = update { it.copy(monthsText = value) }
    fun onActivationDateChange(value: String) = update { it.copy(activationDateText = value) }

    private fun update(block: (CardEditUiState) -> CardEditUiState) =
        _uiState.update { block(it).copy(error = null, fieldError = null) }

    fun save() {
        val state = _uiState.value
        if (state.saving) return

        if (state.merchantName.isBlank()) {
            _uiState.update { it.copy(fieldError = FieldError.MERCHANT) }
            return
        }
        val original = Money.parseUserInput(state.originalAmountText)
        if (original == null || original.isNegative) {
            _uiState.update { it.copy(fieldError = FieldError.ORIGINAL_AMOUNT) }
            return
        }
        val remaining = if (state.remainingBalanceText.isBlank()) {
            original
        } else {
            Money.parseUserInput(state.remainingBalanceText)
        }
        if (remaining == null || remaining.isNegative || remaining > original) {
            _uiState.update { it.copy(fieldError = FieldError.REMAINING_BALANCE) }
            return
        }

        val activationDate = state.activationDateText.takeIf { it.isNotBlank() }?.let {
            parseDate(it) ?: run {
                _uiState.update { s -> s.copy(fieldError = FieldError.ACTIVATION_DATE) }
                return
            }
        }

        val validityRule = when (state.validityChoice) {
            ValidityChoice.PERMANENT -> ValidityRule.Permanent
            ValidityChoice.UNKNOWN -> ValidityRule.Unknown

            ValidityChoice.FIXED_DATE -> {
                val date = parseDate(state.expirationDateText) ?: run {
                    _uiState.update { it.copy(fieldError = FieldError.EXPIRATION_DATE) }
                    return
                }
                ValidityRule.FixedDate(date)
            }

            ValidityChoice.MONTHS_AFTER_ACTIVATION -> {
                val months = state.monthsText.toIntOrNull()?.takeIf { it > 0 } ?: run {
                    _uiState.update { it.copy(fieldError = FieldError.MONTHS) }
                    return
                }
                ValidityRule.MonthsAfterActivation(months)
            }
        }

        _uiState.update { it.copy(saving = true) }

        viewModelScope.launch {
            val prefs = preferencesRepository.current()
            val secrets = CardSecrets(
                giftCardId = cardId.orEmpty(),
                cardNumber = state.cardNumber.takeIf { it.isNotBlank() },
                pin = state.pin.takeIf { it.isNotBlank() },
            )

            val result = if (existingCard == null) {
                createGiftCard(
                    input = NewGiftCardInput(
                        merchantName = state.merchantName,
                        merchantCategory = state.category,
                        cardName = state.cardName.takeIf { it.isNotBlank() },
                        originalAmount = original,
                        remainingBalance = remaining,
                        cardNumber = secrets.cardNumber,
                        pin = secrets.pin,
                        qrCodeContent = scannedQrContent,
                        barcodeContent = scannedBarcodeContent,
                        barcodeFormat = scannedBarcodeFormat,
                        validityRule = validityRule,
                        activationDate = activationDate,
                        validityDescription = state.validityDescription,
                        notes = state.notes.takeIf { it.isNotBlank() },
                        imageReference = scannedImageReference,
                        sourceType = scannedSourceType ?: SourceType.MANUAL,
                        ownerMemberId = prefs.memberId,
                    ),
                    familyId = prefs.familyId,
                )
            } else {
                updateGiftCard(
                    card = existingCard!!.copy(
                        merchantName = state.merchantName,
                        merchantCategory = state.category,
                        cardName = state.cardName.takeIf { it.isNotBlank() },
                        originalAmount = original,
                        validityRule = validityRule,
                        activationDate = activationDate,
                        notes = state.notes.takeIf { it.isNotBlank() },
                    ),
                    // Champs laissés vides = identifiants existants conservés.
                    secrets = if (secrets.isEmpty) null else secrets,
                )
            }

            when (result) {
                is DomainResult.Success -> _uiState.update { it.copy(saving = false, saved = true) }
                is DomainResult.Failure ->
                    _uiState.update { it.copy(saving = false, error = result.error) }
            }
        }
    }

    private fun parseDate(text: String): LocalDate? = try {
        LocalDate.parse(text.trim(), DATE_FORMAT)
    } catch (_: DateTimeParseException) {
        null
    }

    private fun ValidityRule.toChoice(): ValidityChoice = when (this) {
        is ValidityRule.FixedDate -> ValidityChoice.FIXED_DATE
        is ValidityRule.MonthsAfterActivation -> ValidityChoice.MONTHS_AFTER_ACTIVATION
        ValidityRule.Permanent -> ValidityChoice.PERMANENT
        ValidityRule.Unknown -> ValidityChoice.UNKNOWN
    }

    companion object {
        /** Format de saisie des dates : celui utilisé en France. */
        val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    }
}
