package com.thecorner.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.BuildConfig
import com.thecorner.R
import com.thecorner.data.local.preferences.UserPreferences
import com.thecorner.presentation.common.SectionHeader
import com.thecorner.presentation.common.VerticalSpacer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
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
                text = stringResource(R.string.settings_family_local),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )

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
