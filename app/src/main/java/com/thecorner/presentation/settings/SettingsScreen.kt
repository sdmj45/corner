package com.thecorner.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.BuildConfig
import com.thecorner.R
import com.thecorner.data.local.preferences.UserPreferences
import com.thecorner.presentation.ai.userMessage
import com.thecorner.presentation.common.SectionHeader
import com.thecorner.presentation.common.VerticalSpacer
import com.thecorner.presentation.theme.CornerAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenAssistant: () -> Unit = {},
    onOpenFamily: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    var nameField by remember { mutableStateOf(prefs.memberDisplayName) }

    LaunchedEffect(prefs.memberDisplayName) {
        if (nameField.isEmpty() && prefs.memberDisplayName.isNotEmpty()) {
            nameField = prefs.memberDisplayName
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.settings_title)) })

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader(title = stringResource(R.string.settings_section_notifications))

            SwitchRow(
                title = stringResource(R.string.settings_notifications_enabled),
                checked = prefs.notificationsEnabled,
                onCheckedChange = viewModel::setNotificationsEnabled,
            )

            if (prefs.notificationsEnabled) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_expiration_days),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    VerticalSpacer(8)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UserPreferences.ALLOWED_REMINDER_DAYS.forEach { days ->
                            FilterChip(
                                selected = prefs.expirationReminderDays == days,
                                onClick = { viewModel.setExpirationReminderDays(days) },
                                label = {
                                    Text(
                                        pluralStringResource(
                                            R.plurals.settings_expiration_days_value,
                                            days,
                                            days,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }

                SwitchRow(
                    title = stringResource(R.string.settings_unused_enabled),
                    subtitle = pluralStringResource(
                        R.plurals.settings_unused_days,
                        prefs.unusedCardReminderDays,
                        prefs.unusedCardReminderDays,
                    ),
                    checked = prefs.unusedCardReminderEnabled,
                    onCheckedChange = viewModel::setUnusedReminderEnabled,
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionHeader(title = stringResource(R.string.settings_section_security))

            SwitchRow(
                title = stringResource(R.string.settings_require_auth),
                subtitle = stringResource(R.string.settings_require_auth_desc),
                checked = prefs.requireAuthForSecrets,
                onCheckedChange = viewModel::setRequireAuthForSecrets,
            )
            SwitchRow(
                title = stringResource(R.string.settings_hide_recents),
                checked = prefs.hideContentInRecents,
                onCheckedChange = viewModel::setHideContentInRecents,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionHeader(title = stringResource(R.string.settings_section_family))

            OutlinedTextField(
                value = nameField,
                onValueChange = {
                    nameField = it
                    viewModel.setMemberDisplayName(it)
                },
                label = { Text(stringResource(R.string.settings_member_name)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )
            Text(
                text = stringResource(R.string.settings_family_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Button(
                onClick = onOpenFamily,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.settings_family_open))
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            AiSection(state = state, viewModel = viewModel, onOpenAssistant = onOpenAssistant)

            // Shown only when a scan has happened. The text is already
            // stripped of card numbers and PINs, so it is safe to send.
            state.lastRecognisedText?.let { text ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionHeader(title = stringResource(R.string.settings_section_scan_debug))
                Text(
                    text = stringResource(R.string.settings_scan_debug_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                val clipboard = LocalClipboardManager.current
                Button(
                    onClick = { clipboard.setText(AnnotatedString(text)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) { Text(stringResource(R.string.settings_scan_debug_copy)) }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionHeader(title = stringResource(R.string.settings_section_about))
            Text(
                text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text(
                text = stringResource(R.string.settings_offline_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            VerticalSpacer(32)
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}


/**
 * Réglages de l'assistant.
 *
 * Trois choses doivent être visibles sans avoir à chercher : que l'assistant
 * est **facultatif**, que la clé appartient à l'utilisateur et reste sur son
 * appareil, et que l'offre gratuite de Gemini n'a pas les mêmes conditions
 * d'usage des données que l'offre payante.
 */
@Composable
private fun AiSection(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onOpenAssistant: () -> Unit,
) {
    val prefs = state.preferences
    var keyInput by remember { mutableStateOf("") }
    var modelInput by remember(prefs.aiModel) {
        mutableStateOf(prefs.aiModel.ifBlank { state.defaultAiModel })
    }

    Column {
        SectionHeader(title = stringResource(R.string.settings_section_ai))

        SwitchRow(
            title = stringResource(R.string.settings_ai_enabled),
            subtitle = stringResource(R.string.settings_ai_enabled_desc),
            checked = prefs.aiEnabled,
            onCheckedChange = viewModel::setAiEnabled,
        )

        if (!prefs.aiEnabled) return@Column

        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = stringResource(R.string.settings_ai_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VerticalSpacer(8)
            Text(
                text = stringResource(R.string.settings_ai_free_tier_warning),
                style = MaterialTheme.typography.bodySmall,
                color = CornerAmber,
            )
            VerticalSpacer(16)

            state.aiKeyPreview?.let { preview ->
                Text(
                    text = stringResource(R.string.settings_ai_key_saved, preview),
                    style = MaterialTheme.typography.bodyMedium,
                )
                VerticalSpacer(8)
            }

            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text(stringResource(R.string.settings_ai_key)) },
                placeholder = { Text(stringResource(R.string.settings_ai_key_hint)) },
                // La clé est un secret : elle ne s'affiche pas en clair.
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.saveAiKey(keyInput)
                        keyInput = ""
                    },
                    enabled = keyInput.isNotBlank(),
                ) { Text(stringResource(R.string.settings_ai_key_save)) }

                if (state.aiKeyPreview != null) {
                    TextButton(onClick = viewModel::deleteAiKey) {
                        Text(stringResource(R.string.settings_ai_key_delete))
                    }
                }
            }

            VerticalSpacer(16)
            OutlinedTextField(
                value = modelInput,
                onValueChange = {
                    modelInput = it
                    viewModel.setAiModel(it)
                },
                label = { Text(stringResource(R.string.settings_ai_model)) },
                placeholder = { Text(stringResource(R.string.settings_ai_model_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            // Plutôt que de faire deviner un identifiant, on demande au service
            // lequel la clé peut réellement utiliser.
            if (state.aiKeyPreview != null) {
                VerticalSpacer(8)
                TextButton(
                    onClick = viewModel::loadAvailableModels,
                    enabled = !state.isLoadingModels,
                ) { Text(stringResource(R.string.settings_ai_list_models)) }

                // Reports where a request fails instead of leaving the user
                // with a single word. A timeout can mean a blocked method, an
                // unreachable host or a model that will not answer, and only
                // separating them says which.
                TextButton(
                    onClick = viewModel::runDiagnostics,
                    enabled = !state.probing,
                ) { Text(stringResource(R.string.settings_ai_diagnose)) }

                if (state.probing) {
                    Text(
                        text = stringResource(R.string.settings_ai_diagnose_running),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                state.probes.forEach { probe ->
                    Text(
                        text = "${probe.label}: ${probe.millis} ms — ${probe.outcome}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                when {
                    state.isLoadingModels -> Text(
                        text = stringResource(R.string.settings_ai_models_loading),
                        style = MaterialTheme.typography.bodySmall,
                    )

                    state.modelsError != null -> Text(
                        text = state.modelsError.userMessage(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )

                    state.availableModels.isNotEmpty() -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.availableModels.forEach { model ->
                                FilterChip(
                                    selected = modelInput == model,
                                    onClick = {
                                        modelInput = model
                                        viewModel.setAiModel(model)
                                    },
                                    label = { Text(model) },
                                )
                            }
                        }
                    }
                }
            }

            VerticalSpacer(12)
            Text(
                text = stringResource(
                    R.string.settings_ai_usage,
                    state.aiUsage.requestsThisMinute,
                    state.aiUsage.minuteLimit,
                    state.aiUsage.requestsToday,
                    state.aiUsage.dailyLimit,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            VerticalSpacer(12)
            Text(
                text = stringResource(R.string.settings_ai_get_key),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )

            if (state.aiKeyPreview != null) {
                VerticalSpacer(16)
                Button(onClick = onOpenAssistant, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_ai_open))
                }
            }
        }
    }
}
