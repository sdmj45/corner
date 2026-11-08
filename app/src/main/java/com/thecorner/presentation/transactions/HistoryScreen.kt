package com.thecorner.presentation.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.thecorner.domain.usecase.RemovalOutcome
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.presentation.common.EmptyState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    onCardClick: (String) -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val outcome by viewModel.lastOutcome.collectAsStateWithLifecycle()
    var pendingRemoval by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val removedMessage = stringResource(R.string.history_removed)
    val reversedMessage = stringResource(R.string.history_reversed)

    // The two outcomes look identical in the list unless they are named: one
    // entry disappears, the other gains a correction underneath it.
    LaunchedEffect(outcome) {
        when (outcome) {
            RemovalOutcome.REMOVED -> snackbarHostState.showSnackbar(removedMessage)
            RemovalOutcome.REVERSED -> snackbarHostState.showSnackbar(reversedMessage)
            null -> return@LaunchedEffect
        }
        viewModel.acknowledgeOutcome()
    }

    pendingRemoval?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(stringResource(R.string.history_remove_title)) },
            text = { Text(stringResource(R.string.history_remove_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoval = null
                        viewModel.remove(id)
                    },
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.history_title)) })

        if (!state.isLoading && state.entries.isEmpty()) {
            EmptyState(
                icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                title = stringResource(R.string.history_empty_title),
                body = stringResource(R.string.history_empty_body),
                modifier = Modifier.fillMaxSize(),
            )
            return@Column
        }

        Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            items(state.entries, key = { it.transaction.id }) { entry ->
                TransactionRow(
                    transaction = entry.transaction,
                    merchantName = entry.merchantName,
                    modifier = Modifier
                        .combinedClickable(
                            onClick = { onCardClick(entry.transaction.giftCardId) },
                            // Long press rather than a visible button: undoing
                            // an entry is rare, and a delete icon on every row
                            // invites the tap it should not get.
                            onLongClick = { pendingRemoval = entry.transaction.id },
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
                HorizontalDivider()
            }
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
        }
    }
}
