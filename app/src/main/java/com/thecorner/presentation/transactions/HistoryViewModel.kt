package com.thecorner.presentation.transactions

import com.thecorner.core.utils.DomainResult
import com.thecorner.domain.usecase.RemoveTransactionUseCase
import com.thecorner.domain.usecase.RemovalOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Une transaction accompagnée du nom du marchand, pour un affichage autonome. */
data class TransactionWithCard(
    val transaction: GiftCardTransaction,
    val merchantName: String,
)

data class HistoryUiState(
    val isLoading: Boolean = true,
    val entries: List<TransactionWithCard> = emptyList(),
)

/**
 * Historique global de tous les mouvements.
 *
 * Les transactions des cartes archivées restent visibles : l'archivage masque la
 * carte de la liste active, il n'efface jamais son passé.
 */
@HiltViewModel
class HistoryViewModel @Inject constructor(
    transactionRepository: TransactionRepository,
    giftCardRepository: GiftCardRepository,
    private val removeTransaction: RemoveTransactionUseCase,
) : ViewModel() {

    private val _lastOutcome = MutableStateFlow<RemovalOutcome?>(null)

    /** What the last removal actually did, so the user is told which. */
    val lastOutcome: StateFlow<RemovalOutcome?> = _lastOutcome.asStateFlow()

    fun remove(transactionId: String) = viewModelScope.launch {
        val result = removeTransaction(transactionId)
        _lastOutcome.value = (result as? DomainResult.Success)?.value
    }

    fun acknowledgeOutcome() {
        _lastOutcome.value = null
    }

    val uiState = combine(
        transactionRepository.observeRecentTransactions(MAX_ENTRIES),
        giftCardRepository.observeCards(GiftCardQuery(scope = CardScope.ALL)),
    ) { transactions, cards ->
        val merchantById = cards.associate { it.id to it.merchantName }
        HistoryUiState(
            isLoading = false,
            entries = transactions.map { transaction ->
                TransactionWithCard(
                    transaction = transaction,
                    merchantName = merchantById[transaction.giftCardId].orEmpty(),
                )
            },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiState(),
    )

    private companion object {
        const val MAX_ENTRIES = 300
    }
}
