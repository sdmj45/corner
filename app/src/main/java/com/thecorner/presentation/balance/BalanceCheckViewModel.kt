package com.thecorner.presentation.balance

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.Money
import com.thecorner.domain.balance.BalanceCheckDirectory
import com.thecorner.domain.balance.BalanceCheckSite
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import com.thecorner.domain.usecase.RevealCardSecretsUseCase
import com.thecorner.domain.usecase.UpdateBalanceUseCase
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.presentation.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BalanceCheckUiState(
    val card: GiftCard? = null,
    val site: BalanceCheckSite? = null,
    /** Plaintext card number, held only while the page is open. */
    val cardNumber: String? = null,
    val pin: String? = null,
    val recorded: Boolean = false,
    val error: String? = null,
) {
    val hasSite: Boolean get() = site != null
    val unlocked: Boolean get() = cardNumber != null || pin != null
}

/**
 * Reading a balance on the merchant's own page.
 *
 * ## What this does, and what it refuses to do
 *
 * It opens the official page and hands over the card number and PIN so they
 * do not have to be typed from memory. It does not solve human checks, does
 * not call undocumented endpoints, and does not read the balance off the
 * page.
 *
 * That last restriction is the important one. Scraping a figure out of a
 * third-party page is guesswork, and a misread here would not be a cosmetic
 * bug: a card wrongly shown as empty gets archived and stops being used while
 * it still holds money. So the person reads the figure and enters it, and
 * what is recorded is marked as confirmed by the merchant rather than
 * estimated.
 */
@HiltViewModel
class BalanceCheckViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val cards: GiftCardRepository,
    private val revealSecrets: RevealCardSecretsUseCase,
    private val updateBalance: UpdateBalanceUseCase,
) : ViewModel() {

    private val cardId: String = checkNotNull(savedStateHandle[Routes.ARG_CARD_ID])

    private val _uiState = MutableStateFlow(BalanceCheckUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val card = cards.getCard(cardId) ?: return@launch
            _uiState.update {
                it.copy(card = card, site = BalanceCheckDirectory.forMerchant(card.merchantName))
            }
        }
    }

    /**
     * Makes the credentials available for copying.
     *
     * @param authenticated result of the biometric prompt. False reveals
     *   nothing: the caller decides what to do, this never grants access on
     *   its own.
     */
    fun unlock(authenticated: Boolean) {
        if (!authenticated) return
        viewModelScope.launch {
            when (val result = revealSecrets(cardId)) {
                is DomainResult.Success -> _uiState.update {
                    it.copy(
                        cardNumber = result.value.cardNumber,
                        pin = result.value.pin,
                        error = null,
                    )
                }

                is DomainResult.Failure -> _uiState.update { it.copy(error = REVEAL_FAILED) }
            }
        }
    }

    /** Forgets the plaintext. Called when the screen goes away. */
    fun lock() = _uiState.update { it.copy(cardNumber = null, pin = null) }

    /**
     * Records a balance the merchant's page just showed.
     *
     * Typed by the person, never parsed from the page, and stored as
     * [TransactionType.MERCHANT_CONFIRMATION] so it stands apart in the
     * ledger from an amount the user merely estimated.
     */
    fun recordConfirmedBalance(input: String) {
        val card = _uiState.value.card ?: return
        val amount = Money.parseUserInput(input, card.currency)
        if (amount == null) {
            _uiState.update { it.copy(error = AMOUNT_UNREADABLE) }
            return
        }
        viewModelScope.launch {
            val result = updateBalance(
                giftCardId = cardId,
                newBalance = amount,
                type = TransactionType.MERCHANT_CONFIRMATION,
                source = TransactionSource.MERCHANT_CHECK,
                confirmed = true,
            )
            _uiState.update {
                when (result) {
                    is DomainResult.Success -> it.copy(recorded = true, error = null)
                    is DomainResult.Failure -> it.copy(error = RECORD_FAILED)
                }
            }
        }
    }

    fun dismissError() = _uiState.update { it.copy(error = null) }

    private companion object {
        const val REVEAL_FAILED = "reveal"
        const val AMOUNT_UNREADABLE = "amount"
        const val RECORD_FAILED = "record"
    }
}
