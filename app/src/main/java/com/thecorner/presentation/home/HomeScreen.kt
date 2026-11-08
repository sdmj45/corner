package com.thecorner.presentation.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.domain.model.CardFilterPreset
import com.thecorner.domain.model.DashboardSummary
import com.thecorner.domain.model.GiftCard
import com.thecorner.presentation.common.EmptyState
import com.thecorner.presentation.common.SectionHeader
import com.thecorner.presentation.common.VerticalSpacer
import com.thecorner.presentation.common.display
import com.thecorner.presentation.giftcards.GiftCardRow
import com.thecorner.presentation.theme.CornerAmber
import com.thecorner.presentation.theme.CornerRed
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onCardClick: (String) -> Unit,
    onAddCard: () -> Unit,
    onOpenCards: (CardFilterPreset) -> Unit,
    onScan: () -> Unit,
    onAskAssistant: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.home_title)) })

        if (!state.isLoading && !state.summary.hasAnyCard) {
            EmptyState(
                icon = Icons.Outlined.CreditCard,
                title = stringResource(R.string.home_empty_title),
                body = stringResource(R.string.home_empty_body),
                modifier = Modifier.fillMaxSize(),
                action = {
                    TextButton(onClick = onAddCard) {
                        Text(stringResource(R.string.action_add_card))
                    }
                },
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
        ) {
            item { BalanceHeadline(state.summary) }

            item {
                QuickActions(
                    onAddCard = onAddCard,
                    onScan = onScan,
                    onOpenCards = onOpenCards,
                    onAskAssistant = onAskAssistant,
                )
            }

            item { StatGrid(summary = state.summary, onOpenCards = onOpenCards) }

            // One list, ordered by what matters: use it before it expires.
            // Two overlapping lists showed the same card twice and answered
            // no question the user was actually asking.
            if (state.summary.cardsByExpiration.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = stringResource(R.string.home_by_expiration),
                        action = {
                            TextButton(onClick = { onOpenCards(CardFilterPreset.ALL) }) {
                                Text(stringResource(R.string.cards_scope_all))
                            }
                        },
                    )
                }
                recentCards(
                    "expiry",
                    state.summary.cardsByExpiration,
                    state.today,
                    onCardClick,
                )
            }
        }
    }
}

/**
 * Une rangée de cartes dans une section de l'accueil.
 *
 * La clé est préfixée par la section. Une même carte peut légitimement figurer à
 * la fois dans « ajoutées récemment » et dans « utilisées récemment » : sans ce
 * préfixe, la LazyColumn verrait deux fois la même clé et lèverait une exception
 * au moment où les deux sections sont composées.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.recentCards(
    sectionKey: String,
    cards: List<GiftCard>,
    today: LocalDate,
    onCardClick: (String) -> Unit,
) {
    items(cards, key = { "$sectionKey-${it.id}" }) { card ->
        GiftCardRow(
            card = card,
            today = today,
            onClick = { onCardClick(card.id) },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
}

/**
 * Bandeau principal : le solde disponible est l'information la plus consultée,
 * il occupe donc la position la plus visible.
 */
@Composable
private fun BalanceHeadline(summary: DashboardSummary) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.home_total_remaining),
                style = MaterialTheme.typography.labelLarge,
            )
            VerticalSpacer(4)
            Text(
                text = summary.totalRemainingBalance.display(),
                style = MaterialTheme.typography.headlineLarge,
            )
            VerticalSpacer(12)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                SmallFigure(
                    label = stringResource(R.string.home_total_original),
                    value = summary.totalOriginalValue.display(),
                )
                SmallFigure(
                    label = stringResource(R.string.home_total_consumed),
                    value = summary.totalConsumed.display(),
                )
            }
        }
    }
}

@Composable
private fun SmallFigure(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.bodySmall)
        Text(text = value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun QuickActions(
    onAddCard: () -> Unit,
    onScan: () -> Unit,
    onOpenCards: (CardFilterPreset) -> Unit,
    onAskAssistant: () -> Unit,
) {
    Column {
        SectionHeader(title = stringResource(R.string.home_quick_actions))
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                QuickChip(stringResource(R.string.home_quick_add), Icons.Outlined.Add, onAddCard)
            }
            item {
                QuickChip(
                    stringResource(R.string.home_quick_scan),
                    Icons.Outlined.QrCodeScanner,
                    onScan,
                )
            }
            item {
                QuickChip(
                    stringResource(R.string.home_quick_import),
                    Icons.Outlined.PhotoLibrary,
                    onScan,
                )
            }
            item {
                QuickChip(
                    stringResource(R.string.home_quick_expiring),
                    Icons.Outlined.Schedule,
                    { onOpenCards(CardFilterPreset.EXPIRING_SOON) },
                )
            }
            item {
                QuickChip(
                    stringResource(R.string.nav_assistant),
                    Icons.Outlined.AutoAwesome,
                    onAskAssistant,
                )
            }
        }
    }
}

@Composable
private fun QuickChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = {
            Icon(icon, contentDescription = null, Modifier.size(AssistChipDefaults.IconSize))
        },
    )
}

@Composable
private fun StatGrid(summary: DashboardSummary, onOpenCards: (CardFilterPreset) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.thecorner.presentation.common.StatTile(
                label = stringResource(R.string.home_active_cards),
                value = summary.activeCardCount.toString(),
                modifier = Modifier.weight(1f),
                onClick = { onOpenCards(CardFilterPreset.ACTIVE) },
            )
            com.thecorner.presentation.common.StatTile(
                label = stringResource(R.string.home_expiring_soon),
                value = summary.expiringSoonCount.toString(),
                modifier = Modifier.weight(1f),
                emphasisColor = if (summary.expiringSoonCount > 0) CornerAmber else null,
                onClick = { onOpenCards(CardFilterPreset.EXPIRING_SOON) },
            )
            com.thecorner.presentation.common.StatTile(
                label = stringResource(R.string.home_expired),
                value = summary.expiredCount.toString(),
                modifier = Modifier.weight(1f),
                emphasisColor = if (summary.expiredCount > 0) CornerRed else null,
                onClick = { onOpenCards(CardFilterPreset.EXPIRED) },
            )
        }
        VerticalSpacer(8)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.thecorner.presentation.common.StatTile(
                label = stringResource(R.string.home_empty_cards),
                value = summary.emptyCount.toString(),
                modifier = Modifier.weight(1f),
                onClick = { onOpenCards(CardFilterPreset.EMPTY) },
            )
            com.thecorner.presentation.common.StatTile(
                label = stringResource(R.string.home_archived),
                value = summary.archivedCount.toString(),
                modifier = Modifier.weight(1f),
                onClick = { onOpenCards(CardFilterPreset.ARCHIVED) },
            )
            com.thecorner.presentation.common.StatTile(
                label = stringResource(R.string.home_incomplete),
                value = summary.indeterminateExpirationCount.toString(),
                modifier = Modifier.weight(1f),
                emphasisColor = if (summary.indeterminateExpirationCount > 0) CornerAmber else null,
                onClick = { onOpenCards(CardFilterPreset.ALL) },
            )
        }
    }
}
