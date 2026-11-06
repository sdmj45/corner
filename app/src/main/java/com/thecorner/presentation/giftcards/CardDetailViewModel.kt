package com.thecorner.presentation.giftcards

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.Money
import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.domain.model.CardSecrets
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.repository.TransactionRepository
import com.thecorner.domain.usecase.ArchiveCardUseCase
import com.thecorner.domain.usecase.DeleteGiftCardUseCase
import com.thecorner.domain.usecase.RestoreCardUseCase
import com.thecorner.domain.usecase.RevealCardSecretsUseCase
import com.thecorner.domain.usecase.UpdateBalanceUseCase
import com.thecorner.presentation.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Évènement ponctuel à présenter une seule fois (message, navigation). */
sealed interface CardDetailEvent {
    data class Error(val error: DomainError) : CardDetailEvent
    data object BalanceUpdated : CardDetailEvent
    data object CardArchived : CardDetailEvent
    data object CardRestored : CardDetailEvent
    data object CardDeleted : CardDetailEvent
    data object AuthRequired : CardDetailEvent
    data object AuthUnavailable : CardDetailEvent
}

data class CardDetailUiState(
    val isLoading: Boolean = true,
    val card: GiftCard? = null,
    val transactions: List<GiftCardTransaction> = emptyList(),
    val today: LocalDate = LocalDate.now(),
    /** Identifiants en clair, présents uniquement après authentification réussie. */
    val revealedSecrets: CardSecrets? = null,
    val requireAuthForSecrets: Boolean = true,
    val events: List<CardDetailEvent> = emptyList(),
)

@HiltViewModel
class CardDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val giftCardRepository: GiftCardRepository,
    private val transactionRepository: TransactionRepository,
    private val updateBalance: UpdateBalanceUseCase,
    private val archiveCard: ArchiveCardUseCase,
    private val restoreCard: RestoreCardUseCase,
    private val deleteCard: DeleteGiftCardUseCase,
    private val revealCardSecrets: RevealCardSecretsUseCase,
    private val preferencesRepository: UserPreferencesRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val cardId: String = checkNotNull(savedStateHandle[Routes.ARG_CARD_ID])

    private val _transient = MutableStateFlow(TransientState())
    private data class TransientState(
        val revealedSecrets: CardSecrets? = null,
        val events: List<CardDetailEvent> = emptyList(),
    )

    val uiState = combine(
        giftCardRepository.observeCard(cardId),
        transactionRepository.observeTransactions(cardId),
        preferencesRepository.preferences,
        _transient.asStateFlow(),
    ) { card, transactions, prefs, transient ->
        CardDetailUiState(
            isLoading = false,
            card = card,
            transactions = transactions,
            today = clock.today(),
            revealedSecrets = transient.revealedSecrets,
            requireAuthForSecrets = prefs.requireAuthForSecrets,
            events = transient.events,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CardDetailUiState(),
    )

    /**
     * Enregistre un nouveau solde.
     *
     * Le type est déduit du sens de la variation : l'utilisateur saisit simplement
     * le solde qu'il constate, sans avoir à choisir une catégorie technique.
     */
    fun submitNewBalance(newBalance: Money, description: String?) {
        val card = uiState.value.card ?: return
        val type = when {
            newBalance < card.remainingBalance -> TransactionType.USAGE
            newBalance > card.originalAmount -> TransactionType.CORRECTION
            else -> TransactionType.RELOAD
        }
        viewModelScope.launch {
            when (
                val result = updateBalance(
                    giftCardId = card.id,
                    newBalance = newBalance,
                    type = type,
                    source = TransactionSource.MANUAL,
                    description = description?.takeIf { it.isNotBlank() },
                    confirmed = true,
                )
            ) {
                is DomainResult.Success -> emit(CardDetailEvent.BalanceUpdated)
                is DomainResult.Failure -> emit(CardDetailEvent.Error(result.error))
            }
        }
    }

    /**
     * Révèle les identifiants.
     *
     * [authenticated] est fourni par l'écran après le passage de BiometricPrompt.
     * Le ViewModel refuse de déchiffrer quoi que ce soit sans cette confirmation
     * quand la préférence de sécurité est active.
     */
    fun revealSecrets(authenticated: Boolean) {
        val requireAuth = uiState.value.requireAuthForSecrets
        if (requireAuth && !authenticated) {
            emit(CardDetailEvent.AuthRequired)
            return
        }
        viewModelScope.launch {
            when (val result = revealCardSecrets(cardId)) {
                is DomainResult.Success ->
                    _transient.update { it.copy(revealedSecrets = result.value) }

                is DomainResult.Failure -> emit(CardDetailEvent.Error(result.error))
            }
        }
    }

    /** Efface les identifiants de la mémoire dès que l'écran n'en a plus besoin. */
    fun hideSecrets() = _transient.update { it.copy(revealedSecrets = null) }

    fun archive() = viewModelScope.launch {
        when (val result = archiveCard(cardId)) {
            is DomainResult.Success -> emit(CardDetailEvent.CardArchived)
            is DomainResult.Failure -> emit(CardDetailEvent.Error(result.error))
        }
    }

    fun restore() = viewModelScope.launch {
        when (val result = restoreCard(cardId)) {
            is DomainResult.Success -> emit(CardDetailEvent.CardRestored)
            is DomainResult.Failure -> emit(CardDetailEvent.Error(result.error))
        }
    }

    fun delete() = viewModelScope.launch {
        when (val result = deleteCard(cardId)) {
            is DomainResult.Success -> emit(CardDetailEvent.CardDeleted)
            is DomainResult.Failure -> emit(CardDetailEvent.Error(result.error))
        }
    }

    fun consumeEvent(event: CardDetailEvent) =
        _transient.update { it.copy(events = it.events - event) }

    private fun emit(event: CardDetailEvent) =
        _transient.update { it.copy(events = it.events + event) }

    override fun onCleared() {
        // Les identifiants déchiffrés ne doivent pas survivre au ViewModel.
        _transient.update { it.copy(revealedSecrets = null) }
    }
}
