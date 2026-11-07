package com.thecorner.presentation.family

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.domain.family.FamilyMember
import com.thecorner.domain.family.InviteCode

/**
 * Family sharing, in a single screen.
 *
 * Three successive states — no account, no family, in a family — rather than
 * three screens: the user is walking one path, and a wizard spread over
 * several destinations would make it harder to see where they stand.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FamilyScreen(
    onBack: () -> Unit,
    viewModel: FamilyViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.family_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(0.dp))

            state.error?.let { error ->
                ErrorCard(message = error.userMessage(), onDismiss = viewModel::dismissError)
            }

            when {
                !state.signedIn -> AccountSection(state, viewModel)
                !state.inFamily -> NoFamilySection(state, viewModel)
                else -> FamilySection(state, viewModel)
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    state.invite?.let { invite ->
        InviteDialog(code = invite.code, onDismiss = viewModel::dismissInvite)
    }
}

// --------------------------------------------------------------- no account

@Composable
private fun AccountSection(state: FamilyUiState, viewModel: FamilyViewModel) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }

    SectionCard(
        title = stringResource(R.string.family_account_title),
        body = stringResource(R.string.family_account_body),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !creating,
                onClick = { creating = false },
                label = { Text(stringResource(R.string.family_sign_in)) },
            )
            FilterChip(
                selected = creating,
                onClick = { creating = true },
                label = { Text(stringResource(R.string.family_sign_up)) },
            )
        }

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text(stringResource(R.string.family_email)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.family_password)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            supportingText = { Text(stringResource(R.string.family_password_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )

        BusyButton(
            busy = state.busy,
            enabled = email.isNotBlank() && password.isNotBlank(),
            label = if (creating) {
                stringResource(R.string.family_sign_up)
            } else {
                stringResource(R.string.family_sign_in)
            },
            onClick = {
                if (creating) viewModel.signUp(email, password)
                else viewModel.signIn(email, password)
            },
        )
    }
}

// ---------------------------------------------------------------- no family

@Composable
private fun NoFamilySection(state: FamilyUiState, viewModel: FamilyViewModel) {
    var name by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var joinPassphrase by remember { mutableStateOf("") }

    SignedInHeader(state, viewModel)

    SectionCard(
        title = stringResource(R.string.family_create_title),
        body = stringResource(R.string.family_create_body),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.family_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        PassphraseField(
            value = passphrase,
            onValueChange = { passphrase = it },
            supporting = stringResource(R.string.family_passphrase_warning),
        )
        BusyButton(
            busy = state.busy,
            enabled = name.isNotBlank() && passphrase.length >= MIN_PASSPHRASE,
            label = stringResource(R.string.family_create_action),
            onClick = { viewModel.createFamily(name, passphrase) },
        )
    }

    SectionCard(
        title = stringResource(R.string.family_join_title),
        body = stringResource(R.string.family_join_body),
    ) {
        OutlinedTextField(
            value = code,
            onValueChange = { code = it },
            label = { Text(stringResource(R.string.family_invite_code)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        PassphraseField(
            value = joinPassphrase,
            onValueChange = { joinPassphrase = it },
            supporting = stringResource(R.string.family_join_passphrase_hint),
        )
        BusyButton(
            busy = state.busy,
            // Normalising here rather than on the server: a code refused for a
            // typed O instead of a 0 would be impossible for the user to
            // diagnose, and there is no point spending a request on it.
            enabled = InviteCode.normalize(code) != null &&
                joinPassphrase.length >= MIN_PASSPHRASE,
            label = stringResource(R.string.family_join_action),
            onClick = {
                viewModel.joinFamily(code, joinPassphrase, state.account?.email.orEmpty())
            },
        )
    }
}

// --------------------------------------------------------------- in a family

@Composable
private fun FamilySection(state: FamilyUiState, viewModel: FamilyViewModel) {
    SignedInHeader(state, viewModel)

    SectionCard(
        title = state.family?.name.orEmpty(),
        body = syncStatusText(state.syncStatus),
    ) {
        state.members.forEach { member ->
            MemberRow(
                member = member,
                canRemove = state.isOwner && !member.isOwner && member.uid != state.account?.uid,
                onRemove = { viewModel.removeMember(member.uid) },
            )
        }

        HorizontalDivider()

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = viewModel::createInvite, enabled = !state.busy) {
                Text(stringResource(R.string.family_invite_action))
            }
            OutlinedButton(onClick = viewModel::syncNow, enabled = !state.busy) {
                Text(stringResource(R.string.family_sync_now))
            }
        }

        if (!state.isOwner) {
            TextButton(onClick = viewModel::leaveFamily, enabled = !state.busy) {
                Text(stringResource(R.string.family_leave))
            }
        }
    }
}

@Composable
private fun MemberRow(member: FamilyMember, canRemove: Boolean, onRemove: () -> Unit) {
    ListItem(
        headlineContent = { Text(member.displayName) },
        supportingContent = {
            Text(
                if (member.isOwner) {
                    stringResource(R.string.family_role_owner)
                } else {
                    stringResource(R.string.family_role_member)
                },
            )
        },
        trailingContent = {
            if (canRemove) {
                TextButton(onClick = onRemove) { Text(stringResource(R.string.family_remove)) }
            }
        },
    )
}

@Composable
private fun SignedInHeader(state: FamilyUiState, viewModel: FamilyViewModel) {
    SectionCard(
        title = state.account?.email.orEmpty(),
        body = stringResource(R.string.family_signed_in_body),
    ) {
        TextButton(onClick = viewModel::signOut) {
            Text(stringResource(R.string.family_sign_out))
        }
    }
}

// ------------------------------------------------------------------ invite

@Composable
private fun InviteDialog(code: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val formatted = InviteCode.format(code)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.family_invite_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = formatted,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = stringResource(R.string.family_invite_explain),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(formatted)) }) {
                Icon(Icons.Default.ContentCopy, null)
                Spacer(Modifier.height(0.dp))
                Text(stringResource(R.string.action_copy))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}

// ------------------------------------------------------------------ pieces

@Composable
private fun SectionCard(title: String, body: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (body.isNotBlank()) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
            content()
        }
    }
}

@Composable
private fun PassphraseField(value: String, onValueChange: (String) -> Unit, supporting: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(R.string.family_passphrase)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        supportingText = { Text(supporting) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun BusyButton(busy: Boolean, enabled: Boolean, label: String, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth()) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
        } else {
            Text(label)
        }
    }
}

@Composable
private fun ErrorCard(message: String, onDismiss: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    }
}

private const val MIN_PASSPHRASE = 8
