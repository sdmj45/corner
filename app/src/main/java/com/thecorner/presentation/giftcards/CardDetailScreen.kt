package com.thecorner.presentation.giftcards

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.core.security.AuthOutcome
import com.thecorner.core.security.BiometricGate
import com.thecorner.domain.balance.BalanceCheckDirectory
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.GiftCard
import com.thecorner.presentation.common.ConfirmDialog
import com.thecorner.presentation.common.FullScreenLoader
import com.thecorner.presentation.common.MoneyText
import com.thecorner.presentation.common.SectionHeader
import com.thecorner.presentation.common.VerticalSpacer
import com.thecorner.presentation.common.display
import com.thecorner.presentation.common.label
import com.thecorner.presentation.common.message
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onShowCode: (String) -> Unit,
    onCheckBalance: (String) -> Unit = {},
    onDeleted: () -> Unit,
    viewModel: CardDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var menuOpen by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showArchiveDialog by remember { mutableStateOf(false) }
    var showBalanceSheet by remember { mutableStateOf(false) }

    // Les libellés sont résolus ici, dans la composition : les lire depuis le
    // Context à l'intérieur d'une coroutine ignorerait un changement de
    // configuration (langue, thème) et pourrait renvoyer une valeur périmée.
    val authFailedMessage = stringResource(R.string.error_auth_failed)
    val authUnavailableMessage = stringResource(R.string.error_auth_unavailable)
    val biometricTitle = stringResource(R.string.biometric_title)
    val biometricSubtitle = stringResource(R.string.biometric_subtitle)

    // Les identifiants déchiffrés ne doivent pas survivre à la sortie de l'écran.
    DisposableEffect(Unit) {
        onDispose { viewModel.hideSecrets() }
    }

    HandleEvents(
        events = state.events,
        onConsumed = viewModel::consumeEvent,
        onDeleted = onDeleted,
        snackbarHostState = snackbarHostState,
        context = context,
        authUnavailableMessage = authUnavailableMessage,
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(state.card?.merchantName.orEmpty()) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    state.card?.let { card ->
                        IconButton(onClick = { onEdit(card.id) }) {
                            Icon(
                                Icons.Outlined.Edit,
                                contentDescription = stringResource(R.string.action_edit),
                            )
                        }
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            if (card.status.isArchivedLike) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_restore)) },
                                    onClick = {
                                        menuOpen = false
                                        viewModel.restore()
                                    },
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_archive)) },
                                    onClick = {
                                        menuOpen = false
                                        showArchiveDialog = true
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete)) },
                                onClick = {
                                    menuOpen = false
                                    showDeleteDialog = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        val card = state.card
        when {
            state.isLoading -> FullScreenLoader(Modifier.padding(padding))

            card == null -> Text(
                text = stringResource(R.string.detail_not_found),
                modifier = Modifier
                    .padding(padding)
                    .padding(24.dp),
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp),
            ) {
                item {
                    BalanceCard(
                        card = card,
                        onUpdateBalance = { showBalanceSheet = true },
                        onShowCode = { onShowCode(card.id) }.takeIf {
                            card.credentials.hasScannableCode
                        },
                    )
                }

                // Only offered when this merchant actually publishes a page.
                // An action that leads nowhere is worse than no action.
                if (BalanceCheckDirectory.forMerchant(card.merchantName) != null) {
                    item {
                        OutlinedButton(
                            onClick = { onCheckBalance(card.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        ) { Text(stringResource(R.string.balance_check_action)) }
                    }
                }

                item {
                    SecretsSection(
                        state = state,
                        onReveal = {
                            val activity = context as? FragmentActivity
                            if (activity == null) {
                                viewModel.revealSecrets(authenticated = false)
                            } else {
                                scope.launch {
                                    val outcome = if (state.requireAuthForSecrets) {
                                        BiometricGate.authenticate(
                                            activity = activity,
                                            title = biometricTitle,
                                            subtitle = biometricSubtitle,
                                        )
                                    } else {
                                        AuthOutcome.Success
                                    }
                                    when (outcome) {
                                        AuthOutcome.Success ->
                                            viewModel.revealSecrets(authenticated = true)

                                        AuthOutcome.Cancelled -> Unit
                                        AuthOutcome.Failed ->
                                            snackbarHostState.showSnackbar(authFailedMessage)

                                        AuthOutcome.Unavailable ->
                                            snackbarHostState.showSnackbar(authUnavailableMessage)
                                    }
                                }
                            }
                        },
                        onHide = viewModel::hideSecrets,
                        onCopy = { label, value, isSensitive ->
                            copyToClipboard(context, label, value, isSensitive)
                            scope.launch { snackbarHostState.showSnackbar(label) }
                        },
                    )
                }

                item { InfoSection(card, state.today) }

                item { SectionHeader(title = stringResource(R.string.detail_history)) }

                if (state.transactions.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.detail_no_history),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                } else {
                    items(state.transactions, key = { it.id }) { transaction ->
                        com.thecorner.presentation.transactions.TransactionRow(
                            transaction = transaction,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }

    if (showBalanceSheet) {
        state.card?.let { card ->
            UpdateBalanceSheet(
                card = card,
                onDismiss = { showBalanceSheet = false },
                onSubmit = { newBalance, description ->
                    viewModel.submitNewBalance(newBalance, description)
                    showBalanceSheet = false
                },
            )
        }
    }

    if (showArchiveDialog) {
        ConfirmDialog(
            title = stringResource(R.string.confirm_archive_title),
            body = stringResource(R.string.confirm_archive_body),
            confirmLabel = stringResource(R.string.action_archive),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                showArchiveDialog = false
                viewModel.archive()
            },
            onDismiss = { showArchiveDialog = false },
        )
    }

    if (showDeleteDialog) {
        ConfirmDialog(
            title = stringResource(R.string.confirm_delete_title),
            body = stringResource(R.string.confirm_delete_body),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            destructive = true,
            onConfirm = {
                showDeleteDialog = false
                viewModel.delete()
            },
            onDismiss = { showDeleteDialog = false },
        )
    }
}

@Composable
private fun HandleEvents(
    events: List<CardDetailEvent>,
    onConsumed: (CardDetailEvent) -> Unit,
    onDeleted: () -> Unit,
    snackbarHostState: SnackbarHostState,
    context: Context,
    authUnavailableMessage: String,
) {
    LaunchedEffect(events) {
        events.forEach { event ->
            when (event) {
                is CardDetailEvent.Error ->
                    snackbarHostState.showSnackbar(event.error.message(context))

                CardDetailEvent.CardDeleted -> onDeleted()
                CardDetailEvent.AuthUnavailable ->
                    snackbarHostState.showSnackbar(authUnavailableMessage)

                else -> Unit
            }
            onConsumed(event)
        }
    }
}

@Composable
private fun BalanceCard(
    card: GiftCard,
    onUpdateBalance: () -> Unit,
    onShowCode: (() -> Unit)?,
) {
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
                text = stringResource(R.string.detail_balance),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = card.remainingBalance.display(),
                style = MaterialTheme.typography.headlineLarge,
            )
            VerticalSpacer(12)
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column {
                    Text(
                        stringResource(R.string.detail_original),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        card.originalAmount.display(),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Column {
                    Text(
                        stringResource(R.string.detail_used),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        card.consumedAmount.display(),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            VerticalSpacer(16)
            // Présenter le code est l'action la plus fréquente en magasin :
            // elle passe donc devant la mise à jour du solde quand elle existe.
            onShowCode?.let { showCode ->
                Button(onClick = showCode, modifier = Modifier.fillMaxWidth()) {
                    Icon(
                        Icons.Outlined.QrCode2,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(stringResource(R.string.action_show_code))
                }
                VerticalSpacer(8)
            }
            OutlinedButton(
                onClick = onUpdateBalance,
                modifier = Modifier.fillMaxWidth(),
                enabled = card.status == CardStatus.ACTIVE || card.status == CardStatus.INACTIVE,
            ) { Text(stringResource(R.string.action_update_balance)) }
        }
    }
}

/**
 * Zone des identifiants confidentiels.
 *
 * Par défaut rien n'est affiché : l'utilisateur doit demander explicitement, et
 * s'authentifier. Les valeurs ne sont chargées en mémoire qu'à ce moment-là.
 */
@Composable
private fun SecretsSection(
    state: CardDetailUiState,
    onReveal: () -> Unit,
    onHide: () -> Unit,
    onCopy: (label: String, value: String, isSensitive: Boolean) -> Unit,
) {
    val card = state.card ?: return
    if (!card.credentials.hasAny) {
        Text(
            text = stringResource(R.string.detail_no_credentials),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        return
    }

    val secrets = state.revealedSecrets
    val copiedNumber = stringResource(R.string.detail_copied_number)
    val copiedPin = stringResource(R.string.detail_copied_pin)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, contentDescription = null)
                Text(
                    text = stringResource(R.string.detail_secrets_protected),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            VerticalSpacer(8)

            if (secrets == null) {
                Text(
                    text = stringResource(R.string.detail_secrets_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VerticalSpacer(12)
                OutlinedButton(onClick = onReveal, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_reveal))
                }
            } else {
                secrets.cardNumber?.let { number ->
                    SecretRow(
                        label = stringResource(R.string.detail_card_number),
                        value = number,
                        onCopy = { onCopy(copiedNumber, number, true) },
                    )
                }
                secrets.pin?.let { pin ->
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    SecretRow(
                        label = stringResource(R.string.detail_pin),
                        value = pin,
                        onCopy = { onCopy(copiedPin, pin, true) },
                    )
                }
                VerticalSpacer(12)
                OutlinedButton(onClick = onHide, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_hide))
                }
            }
        }
    }
}

@Composable
private fun SecretRow(label: String, value: String, onCopy: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
        IconButton(onClick = onCopy) {
            Icon(
                Icons.Outlined.ContentCopy,
                contentDescription = stringResource(R.string.action_copy),
            )
        }
    }
}

@Composable
private fun InfoSection(card: GiftCard, today: java.time.LocalDate) {
    Column(Modifier.padding(16.dp)) {
        InfoRow(stringResource(R.string.detail_validity), card.expirationStatus(today).label())
        InfoRow(stringResource(R.string.detail_category), card.merchantCategory.label())
        card.activationDate?.let {
            InfoRow(stringResource(R.string.detail_activation_date), it.display())
        }
        card.purchaseDate?.let {
            InfoRow(stringResource(R.string.detail_purchase_date), it.display())
        }
        card.validityDescription?.let { InfoRow(stringResource(R.string.detail_validity), it) }
        card.notes?.let { InfoRow(stringResource(R.string.detail_notes), it) }
        if (card.status != CardStatus.ACTIVE) {
            InfoRow(stringResource(R.string.detail_source), card.status.label())
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

/**
 * Copie dans le presse-papiers.
 *
 * Les valeurs sensibles sont marquées comme telles (Android 13+) : le système
 * n'affiche alors pas d'aperçu du contenu et le retire automatiquement du
 * presse-papiers après un court délai.
 */
private fun copyToClipboard(
    context: Context,
    label: String,
    value: String,
    isSensitive: Boolean,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return
    val clip = ClipData.newPlainText(label, value).apply {
        if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
    }
    clipboard.setPrimaryClip(clip)
}
