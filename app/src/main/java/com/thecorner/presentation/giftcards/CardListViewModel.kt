package com.thecorner.presentation.giftcards

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.core.utils.AppClock
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.model.GiftCardSort
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.repository.GiftCardRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import javax.inject.Inject

data class CardListUiState(
    val isLoading: Boolean = true,
    val cards: List<GiftCard> = emptyList(),
    val query: GiftCardQuery = GiftCardQuery(),
    val availableCategories: List<MerchantCategory> = emptyList(),
    val today: LocalDate = LocalDate.now(),
) {
    val isEmpty: Boolean get() = !isLoading && cards.isEmpty()
}

/**
 * Liste des cartes, pilotée par une unique [GiftCardQuery].
 *
 * Centraliser recherche, filtres, portée et tri dans un seul objet évite la
 * multiplication d'états incohérents, et permet de pousser tout le travail en SQL
 * plutôt que de charger la table entière en mémoire.
 */
@HiltViewModel
class CardListViewModel @Inject constructor(
    private val repository: GiftCardRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val _query = MutableStateFlow(GiftCardQuery())
    val query = _query.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val uiState = _query
        // Un léger délai évite de relancer une requête à chaque frappe.
        .debounce { if (it.searchText.isNullOrEmpty()) 0L else 200L }
        .distinctUntilChanged()
        .flatMapLatest { query ->
            combine(
                repository.observeCards(query),
                repository.observeCards(GiftCardQuery(scope = CardScope.ALL)),
            ) { filtered, all ->
                CardListUiState(
                    isLoading = false,
                    cards = filtered,
                    query = query,
                    availableCategories = all.map { it.merchantCategory }.distinct().sortedBy { it.ordinal },
                    today = clock.today(),
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = CardListUiState(),
        )

    fun setScope(scope: CardScope) = _query.update { it.copy(scope = scope) }

    fun setSearchText(text: String) = _query.update {
        it.copy(searchText = text.takeIf { t -> t.isNotBlank() })
    }

    fun setSort(sort: GiftCardSort) = _query.update { it.copy(sort = sort) }

    fun toggleCategory(category: MerchantCategory) = _query.update { current ->
        val next = if (category in current.categories) {
            current.categories - category
        } else {
            current.categories + category
        }
        current.copy(categories = next)
    }

    fun setOnlyWithBalance(enabled: Boolean) = _query.update { it.copy(onlyWithBalance = enabled) }

    fun setExpiringWithin(days: Long?) = _query.update {
        it.copy(expiringBefore = days?.let { d -> clock.today().plusDays(d) })
    }

    fun clearFilters() = _query.update { GiftCardQuery(scope = it.scope, sort = it.sort) }

    fun applyInitialScope(scope: CardScope) {
        if (_query.value.scope != scope) _query.update { it.copy(scope = scope) }
    }
}
