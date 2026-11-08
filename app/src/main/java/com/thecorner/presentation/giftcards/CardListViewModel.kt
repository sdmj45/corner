package com.thecorner.presentation.giftcards

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.core.utils.AppClock
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.model.GiftCardSort
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.CardFilterPreset
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.usecase.DeleteGiftCardUseCase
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
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class CardListUiState(
    val isLoading: Boolean = true,
    val cards: List<GiftCard> = emptyList(),
    val query: GiftCardQuery = GiftCardQuery(),
    val availableCategories: List<MerchantCategory> = emptyList(),
    val today: LocalDate = LocalDate.now(),
    /** Cards ticked for a bulk action. Empty means normal browsing. */
    /** The filter the home screen asked for, shown so it can be seen and removed. */
    val activePreset: CardFilterPreset? = null,
    val selection: Set<String> = emptySet(),
    val deleting: Boolean = false,
) {
    val isEmpty: Boolean get() = !isLoading && cards.isEmpty()

    val selectionMode: Boolean get() = selection.isNotEmpty()

    /** Only the visible cards count: a filter must not hide what is about to go. */
    val allVisibleSelected: Boolean
        get() = cards.isNotEmpty() && selection.size == cards.size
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
    private val deleteGiftCard: DeleteGiftCardUseCase,
    private val clock: AppClock,
) : ViewModel() {

    private val _query = MutableStateFlow(GiftCardQuery())
    val query = _query.asStateFlow()

    private val selection = MutableStateFlow(SelectionState())

    private data class SelectionState(
        val ids: Set<String> = emptySet(),
        val deleting: Boolean = false,
    )

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val uiState = _query
        // Un léger délai évite de relancer une requête à chaque frappe.
        .debounce { if (it.searchText.isNullOrEmpty()) 0L else 200L }
        .distinctUntilChanged()
        .flatMapLatest { query ->
            combine(
                repository.observeCards(query),
                repository.observeCards(GiftCardQuery(scope = CardScope.ALL)),
                selection,
                activePreset,
            ) { filtered, all, selected, preset ->
                val visible = filtered.map { it.id }.toSet()
                CardListUiState(
                    isLoading = false,
                    cards = filtered,
                    query = query,
                    availableCategories = all.map { it.merchantCategory }.distinct().sortedBy { it.ordinal },
                    today = clock.today(),
                    activePreset = preset,
                    // Narrowed to what is on screen. A card ticked and then
                    // filtered out would otherwise be deleted without the
                    // user ever seeing it in the list they confirmed.
                    selection = selected.ids intersect visible,
                    deleting = selected.deleting,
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

    /**
     * Applies the filter the home screen's counter stands for.
     *
     * Applied once per preset so the user can then loosen the filters without
     * them snapping back on every recomposition.
     */
    fun applyPreset(preset: CardFilterPreset) {
        if (appliedPreset == preset) return
        appliedPreset = preset
        activePreset.value = preset.takeIf { it != CardFilterPreset.ALL }
        _query.value = preset.toQuery(clock.today())
    }

    fun clearPreset() {
        appliedPreset = CardFilterPreset.ALL
        activePreset.value = null
        _query.value = GiftCardQuery()
    }

    private var appliedPreset: CardFilterPreset? = null
    private val activePreset = MutableStateFlow<CardFilterPreset?>(null)

    // --- Selection and bulk deletion ---

    fun toggleSelection(cardId: String) = selection.update { current ->
        current.copy(
            ids = if (cardId in current.ids) current.ids - cardId else current.ids + cardId,
        )
    }

    fun selectAllVisible(ids: List<String>) = selection.update { it.copy(ids = ids.toSet()) }

    fun clearSelection() = selection.update { SelectionState() }

    /**
     * Deletes everything ticked.
     *
     * Each card is deleted on its own rather than in one statement: deletion
     * also removes the encrypted credentials, the source image and the
     * ledger, and records a tombstone so the removal reaches the rest of the
     * family. One card failing must not abandon the others half-done.
     */
    fun deleteSelected() = viewModelScope.launch {
        val ids = selection.value.ids
        if (ids.isEmpty()) return@launch
        selection.update { it.copy(deleting = true) }
        ids.forEach { deleteGiftCard(it) }
        selection.update { SelectionState() }
    }
}
