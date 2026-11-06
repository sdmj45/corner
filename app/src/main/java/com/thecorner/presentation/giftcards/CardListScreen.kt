package com.thecorner.presentation.giftcards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.FilterListOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.GiftCardSort
import com.thecorner.presentation.common.EmptyState
import com.thecorner.presentation.common.VerticalSpacer
import com.thecorner.presentation.common.label

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardListScreen(
    initialScope: CardScope,
    onCardClick: (String) -> Unit,
    onAddCard: () -> Unit,
    viewModel: CardListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var searchText by remember { mutableStateOf("") }
    var sortMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(initialScope) { viewModel.applyInitialScope(initialScope) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cards_title)) },
                actions = {
                    if (state.query.isFiltered) {
                        IconButton(onClick = {
                            searchText = ""
                            viewModel.clearFilters()
                        }) {
                            Icon(
                                Icons.Outlined.FilterListOff,
                                contentDescription = stringResource(R.string.action_clear_filters),
                            )
                        }
                    }
                    IconButton(onClick = { sortMenuOpen = true }) {
                        Icon(
                            Icons.Outlined.Sort,
                            contentDescription = stringResource(R.string.action_sort),
                        )
                    }
                    SortMenu(
                        expanded = sortMenuOpen,
                        current = state.query.sort,
                        onDismiss = { sortMenuOpen = false },
                        onSelect = {
                            viewModel.setSort(it)
                            sortMenuOpen = false
                        },
                    )
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddCard) {
                Icon(
                    Icons.Outlined.Add,
                    contentDescription = stringResource(R.string.action_add_card),
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            OutlinedTextField(
                value = searchText,
                onValueChange = {
                    searchText = it
                    viewModel.setSearchText(it)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                placeholder = { Text(stringResource(R.string.cards_search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
            )

            VerticalSpacer(10)

            SingleChoiceSegmentedButtonRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                val scopes = listOf(
                    CardScope.LIVE to R.string.cards_scope_live,
                    CardScope.ARCHIVED to R.string.cards_scope_archived,
                    CardScope.ALL to R.string.cards_scope_all,
                )
                scopes.forEachIndexed { index, (scope, labelRes) ->
                    SegmentedButton(
                        selected = state.query.scope == scope,
                        onClick = { viewModel.setScope(scope) },
                        shape = SegmentedButtonDefaults.itemShape(index, scopes.size),
                    ) { Text(stringResource(labelRes)) }
                }
            }

            if (state.availableCategories.size > 1) {
                VerticalSpacer(8)
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.availableCategories) { category ->
                        FilterChip(
                            selected = category in state.query.categories,
                            onClick = { viewModel.toggleCategory(category) },
                            label = { Text(category.label()) },
                        )
                    }
                }
            }

            VerticalSpacer(8)

            when {
                state.isEmpty && state.query.isFiltered -> EmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = stringResource(R.string.cards_empty_filtered_title),
                    body = stringResource(R.string.cards_empty_filtered_body),
                    modifier = Modifier.fillMaxSize(),
                    action = {
                        TextButton(onClick = {
                            searchText = ""
                            viewModel.clearFilters()
                        }) { Text(stringResource(R.string.action_clear_filters)) }
                    },
                )

                state.isEmpty -> EmptyState(
                    icon = Icons.Outlined.CreditCard,
                    title = stringResource(R.string.cards_empty_title),
                    body = stringResource(R.string.cards_empty_body),
                    modifier = Modifier.fillMaxSize(),
                    action = {
                        TextButton(onClick = onAddCard) {
                            Text(stringResource(R.string.action_add_card))
                        }
                    },
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Text(
                            text = pluralStringResource(
                                R.plurals.cards_count,
                                state.cards.size,
                                state.cards.size,
                            ),
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = androidx.compose.material3.MaterialTheme.colorScheme
                                .onSurfaceVariant,
                        )
                    }
                    items(state.cards, key = { it.id }) { card ->
                        GiftCardRow(
                            card = card,
                            today = state.today,
                            onClick = { onCardClick(card.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SortMenu(
    expanded: Boolean,
    current: GiftCardSort,
    onDismiss: () -> Unit,
    onSelect: (GiftCardSort) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        val options = listOf(
            GiftCardSort.EXPIRATION_SOONEST to R.string.sort_expiration,
            GiftCardSort.BALANCE_DESC to R.string.sort_balance_desc,
            GiftCardSort.BALANCE_ASC to R.string.sort_balance_asc,
            GiftCardSort.CREATED_DESC to R.string.sort_created_desc,
            GiftCardSort.CREATED_ASC to R.string.sort_created_asc,
            GiftCardSort.MERCHANT_ASC to R.string.sort_merchant,
            GiftCardSort.LAST_USED_DESC to R.string.sort_last_used,
        )
        options.forEach { (sort, labelRes) ->
            DropdownMenuItem(
                text = { Text(stringResource(labelRes)) },
                onClick = { onSelect(sort) },
                trailingIcon = {
                    if (sort == current) {
                        Icon(
                            Icons.Outlined.Check,
                            contentDescription = null,
                        )
                    }
                },
            )
        }
    }
}
