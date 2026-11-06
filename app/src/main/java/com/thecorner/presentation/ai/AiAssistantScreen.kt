package com.thecorner.presentation.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.domain.ai.AiAvailability
import com.thecorner.domain.ai.AiQueryIntent
import com.thecorner.presentation.common.EmptyState
import com.thecorner.presentation.common.VerticalSpacer
import com.thecorner.presentation.common.display
import com.thecorner.presentation.giftcards.GiftCardRow

/**
 * Questions en langage naturel sur le portefeuille.
 *
 * Deux éléments d'interface sont là pour l'honnêteté, pas pour la décoration :
 *
 * - la **reformulation** de la question par le modèle, affichée avant les
 *   résultats, pour que l'utilisateur repère un malentendu ;
 * - la mention que **cartes et montants sont calculés localement**, parce que
 *   la confiance qu'on accorde à un chiffre dépend de qui l'a produit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onCardClick: (String) -> Unit,
    viewModel: AiAssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ai_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (state.availability != AiAvailability.READY) {
            val (titleRes, bodyRes) = when (state.availability) {
                AiAvailability.DISABLED ->
                    R.string.ai_state_disabled_title to R.string.ai_state_disabled_body

                AiAvailability.MISSING_KEY ->
                    R.string.ai_state_missing_key_title to R.string.ai_state_missing_key_body

                else ->
                    R.string.ai_state_quota_title to R.string.ai_state_quota_body
            }
            EmptyState(
                icon = Icons.Outlined.AutoAwesome,
                title = stringResource(titleRes),
                body = stringResource(bodyRes),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                action = {
                    Button(onClick = onOpenSettings) {
                        Text(stringResource(R.string.ai_open_settings))
                    }
                },
            )
            return@Scaffold
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.question,
                    onValueChange = viewModel::onQuestionChange,
                    placeholder = { Text(stringResource(R.string.ai_question_hint)) },
                    modifier = Modifier.weight(1f),
                    minLines = 1,
                )
                IconButton(onClick = viewModel::ask, enabled = state.canAsk) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Send,
                        contentDescription = stringResource(R.string.ai_ask),
                    )
                }
            }

            if (state.answer == null && !state.isAsking) {
                VerticalSpacer(12)
                Column(Modifier.padding(horizontal = 16.dp)) {
                    listOf(
                        R.string.ai_suggestion_1,
                        R.string.ai_suggestion_2,
                        R.string.ai_suggestion_3,
                        R.string.ai_suggestion_4,
                    ).forEach { suggestionRes ->
                        val suggestion = stringResource(suggestionRes)
                        AssistChip(
                            onClick = { viewModel.useSuggestion(suggestion) },
                            label = { Text(suggestion) },
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }

            state.error?.let { error ->
                VerticalSpacer(12)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(
                        text = error.userMessage(),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            if (state.isAsking) {
                VerticalSpacer(24)
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    VerticalSpacer(12)
                    Text(
                        text = stringResource(R.string.ai_thinking),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            state.answer?.let { answer ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                if (answer.interpretation.isNotBlank()) {
                                    Text(
                                        text = stringResource(
                                            R.string.ai_interpretation,
                                            answer.interpretation,
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    VerticalSpacer(8)
                                }
                                Text(
                                    text = stringResource(
                                        R.string.ai_result_count,
                                        answer.count,
                                        answer.totalBalance.display(),
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                if (answer.intent == AiQueryIntent.COMBINE_FOR_AMOUNT) {
                                    VerticalSpacer(6)
                                    val target = answer.targetAmount
                                    Text(
                                        text = if (answer.targetReached && target != null) {
                                            stringResource(
                                                R.string.ai_target_reached,
                                                target.display(),
                                            )
                                        } else {
                                            stringResource(
                                                R.string.ai_target_missing,
                                                answer.shortfall?.display().orEmpty(),
                                                target?.display().orEmpty(),
                                            )
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                VerticalSpacer(8)
                                Text(
                                    text = stringResource(R.string.ai_computed_locally),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (answer.isEmpty) {
                        item {
                            Text(
                                text = stringResource(R.string.ai_no_result),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        items(answer.cards, key = { it.id }) { card ->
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
}
